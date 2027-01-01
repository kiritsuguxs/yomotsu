package eu.kanade.tachiyomi.extension.novel

import android.app.Application
import eu.kanade.tachiyomi.extension.novel.model.NovelExtension
import eu.kanade.tachiyomi.extension.novel.model.NovelPlugin
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import mihon.data.extension.model.NetworkNovelCatalog
import mihon.data.extension.service.NovelCatalogParser
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.concurrent.CancellationException

class NovelExtensionManager(
    private val app: Application = Injekt.get(),
    private val network: NetworkHelper = Injekt.get(),
    private val extensionStoreRepository: ExtensionStoreRepository = Injekt.get(),
    private val json: Json = Injekt.get(),
    private val protoBuf: ProtoBuf = Injekt.get(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pluginsDir = File(app.filesDir, "novel_plugins").apply { mkdirs() }
    private val catalogParser by lazy { NovelCatalogParser(json, protoBuf) }

    private val _installedExtensions = MutableStateFlow<List<NovelExtension.Installed>>(emptyList())
    val installedExtensions: StateFlow<List<NovelExtension.Installed>> = _installedExtensions.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<NovelExtension.Available>>(emptyList())
    val availableExtensions: StateFlow<List<NovelExtension.Available>> = _availableExtensions.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    @Volatile
    private var availablePluginsMap: Map<String, NovelPlugin> = emptyMap()

    private val installedExtensionsLoadJob = scope.launch { loadInstalledExtensions() }

    fun loadInstalledExtensions() {
        val installed = mutableListOf<NovelExtension.Installed>()
        pluginsDir.listFiles { file -> file.extension == "js" }?.forEach { file ->
            val id = file.nameWithoutExtension
            val metaFile = File(pluginsDir, "$id.json")
            val plugin = if (metaFile.exists()) {
                try {
                    json.decodeFromString<NovelPlugin>(metaFile.readText())
                } catch (e: Exception) {
                    NovelPlugin(id, name = id, url = "", lang = "")
                }
            } else {
                NovelPlugin(id, name = id, url = "", lang = "")
            }
            installed.add(
                NovelExtension.Installed(
                    plugin = plugin,
                    localPath = file.absolutePath,
                    sources = listOf(NovelSourceWrapper(plugin, file.absolutePath)),
                ),
            )
        }
        _installedExtensions.value = installed
    }

    fun getSourceIconUrl(sourceId: Long, sourceName: String? = null): String? {
        val installed = _installedExtensions.value.firstOrNull { ext ->
            ext.sources.any { it.id == sourceId } || (sourceName != null && ext.plugin.name.equals(sourceName, ignoreCase = true))
        }
        val icon = installed?.plugin?.iconUrl
        if (!icon.isNullOrBlank()) return icon
        val availByPluginId = _availableExtensions.value.firstOrNull { it.plugin.id == installed?.plugin?.id }?.plugin?.iconUrl
        if (!availByPluginId.isNullOrBlank()) return availByPluginId
        if (sourceName != null) {
            val availByName = _availableExtensions.value.firstOrNull { it.plugin.name.equals(sourceName, ignoreCase = true) }?.plugin?.iconUrl
            if (!availByName.isNullOrBlank()) return availByName
        }
        return null
    }

    private fun isNewerVersion(available: String, installed: String): Boolean {
        return NovelCatalogParser.isNewerSemver(available, installed)
    }

    private fun NetworkNovelCatalog.Plugin.toNovelPlugin(): NovelPlugin {
        return NovelPlugin(
            id = id,
            name = name,
            site = site,
            lang = lang,
            version = version,
            url = scriptUrl,
            iconUrl = iconUrl.ifBlank { null },
        )
    }

    fun refreshAvailablePlugins() {
        if (!_isRefreshing.compareAndSet(false, true)) return
        scope.launch {
            try {
                installedExtensionsLoadJob.join()
                val stores = extensionStoreRepository.getAll().filter {
                    NovelCatalogParser.isNovelExtensionStore(it)
                }
                val allPlugins = mutableListOf<NovelPlugin>()
                var fetched = false
                for (store in stores) {
                    try {
                        val response = network.client.newCall(GET(store.indexUrl)).awaitSuccess()
                        val parsed = response.body.source().use { catalogParser.parse(it) }
                        fetched = true
                        allPlugins.addAll(parsed.plugins.map { it.toNovelPlugin() })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Failed to load novel plugins from ${store.indexUrl}" }
                    }
                }

                if (!fetched && stores.isNotEmpty()) return@launch
                val availableMap = LinkedHashMap<String, NovelPlugin>()
                for (plugin in allPlugins) {
                    if (plugin.id.isBlank()) continue
                    val existing = availableMap[plugin.id]
                    if (existing == null || isNewerVersion(plugin.version, existing.version)) {
                        availableMap[plugin.id] = plugin
                    }
                }
                availablePluginsMap = availableMap
                val updatedInstalled = _installedExtensions.value.map { inst ->
                    val avail = availableMap[inst.plugin.id]
                    val hasUpdate = if (avail != null && avail.version.isNotBlank() && inst.plugin.version.isNotBlank()) {
                        isNewerVersion(avail.version, inst.plugin.version)
                    } else false
                    inst.copy(hasUpdate = hasUpdate)
                }
                _installedExtensions.value = updatedInstalled

                val installedIds = updatedInstalled.map { it.plugin.id }.toSet()
                _availableExtensions.value = availableMap.values
                    .filterNot { installedIds.contains(it.id) }
                    .map { NovelExtension.Available(it) }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private fun resolveSafePluginFile(pluginId: String, ext: String): File {
        val safeId = pluginId.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        require(safeId.isNotEmpty() && safeId != "." && safeId != "..") { "Invalid plugin id: $pluginId" }
        val file = File(pluginsDir, "$safeId.$ext")
        val baseCanonical = pluginsDir.canonicalPath + File.separator
        require(file.canonicalPath.startsWith(baseCanonical)) { "Path traversal blocked for plugin id: $pluginId" }
        return file
    }

    fun installPlugin(plugin: NovelPlugin, onComplete: (Boolean) -> Unit) {
        val pluginToInstall = availablePluginsMap[plugin.id] ?: plugin
        scope.launch {
            try {
                val targetFile = resolveSafePluginFile(pluginToInstall.id, "js")
                val metaFile = resolveSafePluginFile(pluginToInstall.id, "json")
                val code = network.client.newCall(GET(pluginToInstall.url)).awaitSuccess().use { it.body.string() }
                eu.kanade.tachiyomi.util.storage.installNovelFiles(
                    targetFile, metaFile, code, json.encodeToString(pluginToInstall),
                )
                loadInstalledExtensions()
                refreshAvailablePlugins()
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to install novel plugin ${plugin.name}" }
                onComplete(false)
            }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        val targetFile = runCatching { resolveSafePluginFile(pluginId, "js") }.getOrNull() ?: return
        if (targetFile.exists()) {
            targetFile.delete()
        }
        val metaFile = runCatching { resolveSafePluginFile(pluginId, "json") }.getOrNull() ?: return
        if (metaFile.exists()) {
            metaFile.delete()
        }
        loadInstalledExtensions()
        refreshAvailablePlugins()
    }
}
