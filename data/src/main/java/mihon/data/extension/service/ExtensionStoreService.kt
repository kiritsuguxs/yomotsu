package mihon.data.extension.service

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import mihon.data.extension.model.BaseNetworkExtensionStore
import mihon.data.extension.model.NetworkAniyomiExtensionStore
import mihon.data.extension.model.NetworkExtensionStore
import mihon.data.extension.model.NetworkLegacyExtension
import mihon.data.extension.model.NetworkLegacyExtensionRepo
import mihon.data.extension.model.toAvailableExtensions
import mihon.domain.extension.model.ExtensionStore
import okio.BufferedSource
import okio.buffer
import okio.gzip
import tachiyomi.core.common.util.system.logcat
import kotlin.coroutines.cancellation.CancellationException

class ExtensionStoreService(
    private val network: NetworkHelper,
    private val json: Json,
    private val protoBuf: ProtoBuf,
) {
    private val novelCatalogParser = NovelCatalogParser(json, protoBuf)

    suspend fun fetch(indexUrl: String): Result<ExtensionStore> {
        val candidates = buildList {
            add(indexUrl)
            val trimmed = indexUrl.trim().trimEnd('/')
            val pathPart = trimmed.substringBefore('?').substringBefore('#')
            if (!pathPart.endsWith(".json", ignoreCase = true) && !pathPart.endsWith(".pb", ignoreCase = true)) {
                add("$trimmed/plugins.min.json")
                add("$trimmed/index.min.json")
                add("$trimmed/anime_index.min.json")
                add("$trimmed/index.pb")
                add("$trimmed/repo.json")
            }
        }
        for ((i, candidate) in candidates.withIndex()) {
            val result = fetchSingle(candidate)
            if (result.isSuccess || i == candidates.lastIndex) {
                return result
            }
        }
        return Result.failure(Exception("Not found"))
    }

    private suspend fun fetchSingle(indexUrl: String): Result<ExtensionStore> {
        var updatedIndexUrl: String = indexUrl
        return try {
            val response = network.client.newCall(GET(updatedIndexUrl)).awaitSuccess()
            val store = response.body.source().decompressIfGzipped().use { source ->
                val networkStore = when (source.peek().readByte()) {
                    // "[..."
                    0x5B.toByte() -> run {
                        val peekedSource = source.peek()
                        peekedSource.request(1024L)
                        val sample = peekedSource.readUtf8(minOf(peekedSource.buffer.size, 1024L))
                        if (updatedIndexUrl.contains("plugins", ignoreCase = true) || sample.contains("\"site\"") || sample.contains(".js\"")) {
                            novelCatalogParser.parse(source.peek())
                            return@run NetworkExtensionStore(
                                name = "LNReader Plugins",
                                badgeLabel = "Novel",
                                signingKey = "NOVEL_REPO",
                                contact = NetworkExtensionStore.Contact(website = "https://github.com/lnreader/lnreader-plugins", discord = null),
                                extensionList = null,
                                extensionListUrl = updatedIndexUrl,
                            )
                        }
                        if (!indexUrl.endsWith("/index.min.json") && !indexUrl.endsWith("/anime_index.min.json")) {
                            throw IllegalArgumentException("Provided legacy store url is not valid")
                        }
                        updatedIndexUrl = indexUrl
                            .replace("/anime_index.min.json", "/repo.json")
                            .replace("/index.min.json", "/repo.json")
                        runCatching {
                            network.client.newCall(GET(updatedIndexUrl)).awaitSuccess().body.source().use {
                                json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(it)
                            }
                        }.getOrElse {
                            updatedIndexUrl = indexUrl
                            NetworkExtensionStore(
                                name = if (indexUrl.endsWith("/anime_index.min.json")) "Anime Extensions" else "Manga Extensions",
                                badgeLabel = if (indexUrl.endsWith("/anime_index.min.json")) "Anime" else "Manga",
                                signingKey = "LEGACY_REPO_${indexUrl.hashCode()}",
                                contact = NetworkExtensionStore.Contact(website = indexUrl.substringBeforeLast("/"), discord = null),
                                extensionList = null,
                                extensionListUrl = indexUrl,
                            )
                        }
                    }
                    // "{..."
                    0x7B.toByte() -> try {
                        json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(source.peek())
                    } catch (_: IllegalArgumentException) {
                        json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                    }
                    else -> decodeProtoStore(readBounded(source, NovelCatalogParser.MAX_UNCOMPRESSED_BYTES))
                }

                if (networkStore is NetworkLegacyExtensionRepo && networkStore.indexV2 != null) {
                    return fetchSingle(networkStore.indexV2)
                }

                networkStore.toExtensionStore(updatedIndexUrl)
            }
            Result.success(store)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) {
                "Failed to add extension store '$updatedIndexUrl'"
            }
            Result.failure(e)
        }
    }

    suspend fun getExtensions(store: ExtensionStore): Result<List<Extension.Available>> {
        if (NovelCatalogParser.isNovelExtensionStore(store)) {
            return Result.success(emptyList())
        }
        return try {
            val extensions = if (store.extensionListUrl != null) {
                val listUrl = store.extensionListUrl!!
                val response = network.client.newCall(GET(listUrl)).awaitSuccess()
                response.body.source().decompressIfGzipped().use { source ->
                    when (source.peek().readByte()) {
                        // "[..."
                        0x5B.toByte() -> {
                            val storeBaseUrl = listUrl.substringBeforeLast("/")
                            json.decodeFromBufferedSource<List<NetworkLegacyExtension>>(source)
                                .map { it.toAvailableExtension(store, storeBaseUrl) }
                        }
                        // "{..."
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore.ExtensionList>(source)
                            .toAvailableExtensions(store)
                        else -> decodeProtoExtensionList(readBounded(source, NovelCatalogParser.MAX_UNCOMPRESSED_BYTES))
                            .toAvailableExtensions(store)
                    }
                }
            } else if (!store.isLegacy) {
                val response = network.client.newCall(GET(store.indexUrl)).awaitSuccess()
                response.body.source().decompressIfGzipped().use { source ->
                    val decoded = when (source.peek().readByte()) {
                        // "{..."
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                        else -> decodeProtoStore(readBounded(source, NovelCatalogParser.MAX_UNCOMPRESSED_BYTES))
                    }
                    (decoded as? NetworkExtensionStore)
                        ?.extensionList
                        ?.toAvailableExtensions(store)
                        .orEmpty()
                }
            } else {
                val storeBaseUrl = store.indexUrl.removeSuffix("/repo.json")
                val response = network.client.newCall(GET("$storeBaseUrl/index.min.json")).awaitSuccess()
                response.body.source().use { source ->
                    json.decodeFromBufferedSource<List<NetworkLegacyExtension>>(source)
                        .map { it.toAvailableExtension(store, storeBaseUrl) }
                }
            }
            Result.success(extensions)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readBounded(source: BufferedSource, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = source.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw java.io.IOException("Catalog payload exceeds limit of $maxBytes bytes")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeProtoStore(bytes: ByteArray): BaseNetworkExtensionStore {
        val novelResult = novelCatalogParser.tryParseNovelProtobufStore(bytes)
        if (novelResult != null) {
            return novelResult.getOrThrow()
        }

        val mihonResult = runCatching {
            protoBuf.decodeFromByteArray<NetworkExtensionStore>(bytes)
        }
        val mihonStore = mihonResult.getOrNull()
        if (mihonStore?.extensionList?.extensions?.any { it.sources.isNotEmpty() } == true) {
            return mihonStore
        }

        val aniyomiStore = runCatching {
            protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore>(bytes).toNetworkExtensionStore()
        }.getOrNull()
        val aniyomiHasSources = aniyomiStore?.extensionList?.extensions?.any { it.sources.isNotEmpty() } == true
        if (aniyomiStore != null && (aniyomiHasSources || mihonStore == null)) {
            return aniyomiStore
        }

        return mihonResult.getOrThrow()
    }

    private fun decodeProtoExtensionList(bytes: ByteArray): NetworkExtensionStore.ExtensionList {
        val mihonResult = runCatching {
            protoBuf.decodeFromByteArray<NetworkExtensionStore.ExtensionList>(bytes)
        }
        val mihonList = mihonResult.getOrNull()
        if (mihonList?.extensions?.any { it.sources.isNotEmpty() } == true) {
            return mihonList
        }

        val aniyomiList = runCatching {
            protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore.ExtensionList>(bytes).toNetworkExtensionList()
        }.getOrNull()
        val aniyomiHasSources = aniyomiList?.extensions?.any { it.sources.isNotEmpty() } == true
        if (aniyomiList != null && (aniyomiHasSources || mihonList == null)) {
            return aniyomiList
        }

        return mihonResult.getOrThrow()
    }

    private fun BufferedSource.decompressIfGzipped(): BufferedSource {
        val isGzip = peek().use { peeked ->
            try {
                peeked.readShort().toInt() == 0x1f8b
            } catch (_: Exception) {
                false
            }
        }

        return if (isGzip) gzip().buffer() else this
    }
}
