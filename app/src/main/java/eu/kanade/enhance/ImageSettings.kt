package eu.kanade.enhance

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.model.Chapter

@Composable
private fun observePrefs(): Pair<SharedPreferences, Int> {
    val p = LocalContext.current.imagePrefs
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(p) {
        val observer = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        p.registerOnSharedPreferenceChangeListener(observer)
        onDispose { p.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    return p to version
}

@Composable
private fun QueuePanel(p: SharedPreferences) {
    val context = LocalContext.current
    val count = p.getString("queue","").orEmpty().split(';').count { it.isNotEmpty() }
    val paused = p.getBoolean("paused",false)
    Text(p.getString("progress","").orEmpty(),style = MaterialTheme.typography.bodySmall)
    if (count > 0 || paused) {
        Text("Fila · $count capítulos" + if (paused) " · Pausada" else "")
        Row {
            TextButton(onClick = { ImageQueue.control(context,if (paused) "resume" else "pause") }) {
                Text(if (paused) "Continuar" else "Pausar")
            }
            TextButton(onClick = { ImageQueue.control(context,"cancel") }) { Text("Cancelar fila") }
        }
    }
    p.getString("error",null)?.let {
        Text(it,color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { p.edit().remove("error").apply() }) { Text("Dispensar") }
    }
}

@Composable
fun ImageActions(selected: List<Chapter>, all: List<Chapter>, dismiss: () -> Unit) {
    val context = LocalContext.current
    val nav = LocalNavigator.currentOrThrow
    val (p, revision) = observePrefs()
    val pack = Pack(context,p.getInt("scale",1),p.getInt("noise",1))
    fun enqueue(list: List<Chapter>, restore: Boolean = false) {
        ImageQueue.enqueue(context,list,restore)
        android.widget.Toast.makeText(context,"Fila de melhoria atualizada",android.widget.Toast.LENGTH_SHORT).show()
        dismiss()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Melhorar qualidade") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                key(revision) { QueuePanel(p) }
                if (supported && pack.installed()) {
                    Text(pack.name + " · Nível " + pack.noise)
                    Text("O original será guardado. A tradução já salva não será alterada.")
                    Button(onClick = { enqueue(selected) }) { Text("Melhorar seleção (${selected.size})") }
                    if (all.size > selected.size) {
                        TextButton(onClick = { enqueue(all) }) { Text("Melhorar todos os baixados (${all.size})") }
                    }
                } else {
                    Text(if (supported) "Instale o modelo nas configurações." else "Requer Android ARM64.")
                }
                val originals = selected.filter { p.contains("original-${it.id}") }
                if (originals.isNotEmpty()) {
                    TextButton(onClick = { enqueue(originals,true) }) { Text("Restaurar originais (${originals.size})") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { dismiss(); nav.push(ImageSettings) }) { Text("Configurações") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Fechar") } },
    )
}

object ImageSettings : Screen {
    private fun readResolve(): Any = ImageSettings

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val nav = LocalNavigator.currentOrThrow
        val (p, revision) = observePrefs()
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var comparison by remember { mutableStateOf<Pair<Bitmap,Bitmap>?>(null) }
        val scale = p.getInt("scale",1)
        val noise = p.getInt("noise",1)
        val pack = Pack(context,scale,noise)
        fun task(action: suspend () -> String) {
            comparison = null
            busy = true
            message = "Aguarde…"
            scope.launch {
                try {
                    message = action()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = e.message ?: "Falha na operação"
                } catch (e: LinkageError) {
                    message = "Biblioteca nativa indisponível"
                } finally { busy = false }
            }
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) task {
                val result = withContext(Dispatchers.IO) {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
                    while (maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize > 1024) opts.inSampleSize *= 2
                    opts.inJustDecodeBounds = false
                    val src = requireNotNull(context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it,null,opts)
                    })
                    engineLock.withLock {
                        ImageEngine(pack,p.getInt("device",0)).use { engine ->
                            val start = SystemClock.elapsedRealtime()
                            val out = engine.render(src) { kotlinx.coroutines.yield() }
                            val ms = SystemClock.elapsedRealtime()-start
                            Triple(src,out,(if (engine.gpu) "GPU" else "CPU") + " · ${src.width} × ${src.height} · $ms ms")
                        }
                    }
                }
                comparison = result.first to result.second
                result.third
            }
        }
        Scaffold(topBar = {
            TopAppBar(title = { Text("Melhoria de imagem") },navigationIcon = {
                IconButton(onClick = { nav.pop() }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Voltar")
                }
            })
        }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Experimental · Processamento offline",style = MaterialTheme.typography.titleMedium)
                key(revision) { QueuePanel(p) }
                if (!supported) {
                    Text("O motor de imagem requer Android ARM64.")
                    return@Column
                }
                Text("Selecione capítulos baixados na obra e toque no ícone de imagem. Os originais ocupam espaço adicional até a restauração.")
                HorizontalDivider()
                Choice("Modelo",listOf("CUNet 1×","Real-CUGAN 2×"),scale-1,!busy) {
                    p.edit().putInt("scale",it+1).apply()
                }
                Text(if (scale == 1) "Reduz ruídos na resolução original." else "Dobra a largura e a altura da página.")
                Choice("Redução de ruído",listOf("Leve","Média","Forte"),noise-1,!busy) {
                    p.edit().putInt("noise",it+1).apply()
                }
                if (pack.installed()) {
                    OutlinedButton(enabled = !busy && p.getString("queue","").isNullOrEmpty(), onClick = {
                        task { withContext(Dispatchers.IO) { engineLock.withLock { check(pack.dir.deleteRecursively()) } }; "Modelo removido" }
                    }) { Text("Remover modelo deste nível") }
                } else {
                    Button(enabled = !busy,onClick = { task { pack.install(); "Modelo instalado" } }) { Text("Baixar ${pack.name} · ~3 MB") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(message)
                key(revision) {
                Toggle(p,"automatic","Melhorar após baixar",false,pack.installed() || p.getBoolean("automatic",false))
                Toggle(p,"wide","Ignorar páginas com largura a partir de 1080 px",false)
                Toggle(p,"thermal","Pausar em aquecimento intenso (Android 10+)",true)
                Toggle(p,"charging","Somente ao carregar nas próximas filas",false)
                }
                Choice("Processador",listOf("Auto","GPU","CPU"),p.getInt("device",0),!busy) {
                    p.edit().putInt("device",it).apply()
                }
                Text(if (scale == 1) "Automático usa CPU em precisão completa para o CUNet 1×. Pode demorar mais." else "Automático tenta Vulkan primeiro e usa a CPU se houver falha.")
                OutlinedButton(enabled = !busy && pack.installed(),onClick = { picker.launch("image/*") }) {
                    Text("Testar e comparar uma imagem")
                }
                comparison?.let { (before,after) ->
                    Text("Original e prévia · teste de até 1024 px")
                    Row {
                        Image(before.asImageBitmap(),"Original",Modifier.weight(1f))
                        Image(after.asImageBitmap(),"Melhorada",Modifier.weight(1f))
                    }
                }
                OutlinedButton(
                    enabled = !busy && p.getString("queue","").isNullOrEmpty(),
                    onClick = {
                        task {
                            withContext(Dispatchers.IO) {
                                context.cacheDir.listFiles()?.filter { it.name.matches(Regex("enhance-[0-9]+")) }
                                    ?.forEach { it.deleteRecursively() }
                            }
                            comparison = null
                            "Temporários removidos. Modelos e originais mantidos."
                        }
                    },
                ) { Text("Limpar cache de melhoria") }
                Text("Waifu2x · nagadomi / Real-CUGAN · Bilibili / ncnn · nihui",style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    private fun Choice(title: String, labels: List<String>, selected: Int, enabled: Boolean, update: (Int) -> Unit) {
        Text(title,style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { index,label ->
                FilterChip(selected = selected == index, onClick = { update(index) }, enabled = enabled, label = { Text(label) })
            }
        }
    }

    @Composable
    private fun Toggle(p: SharedPreferences,key: String,label: String,default: Boolean,enabled: Boolean = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label,Modifier.weight(1f))
            Switch(checked = p.getBoolean(key,default), enabled = enabled,
                onCheckedChange = { p.edit().putBoolean(key,it).apply() })
        }
    }
}
