package eu.kanade.enhance

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import eu.kanade.translation.TranslationManager
import eu.kanade.translation.TranslationRequestOrigin
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

object ImageQueue {
    private const val QUEUE = "offline-enhancement"
    fun afterDownload(context: Context, chapter: Chapter): Boolean {
        val p = context.imagePrefs
        if (!supported || !p.getBoolean("automatic", false) || p.getBoolean("paused", false)) return false
        if (!Pack(context, p.getInt("scale",1), p.getInt("noise",1)).installed()) return false
        enqueue(context, listOf(chapter), automatic = true)
        return true
    }

    @Synchronized
    fun enqueue(context: Context, chapters: List<Chapter>, restore: Boolean = false, automatic: Boolean = false) {
        val p = context.imagePrefs
        val jobs = p.getString("queue", "").orEmpty().split(';').filter { it.isNotBlank() }.toMutableList()
        val ids = jobs.map { it.substringBefore(',') }.toMutableSet()
        val scale = if (restore) 0 else p.getInt("scale",1)
        for (chapter in chapters) {
            if (ids.add(chapter.id.toString())) {
                jobs.add(listOf(chapter.id, chapter.mangaId, scale, p.getInt("noise",1), automatic).joinToString(","))
            }
        }
        p.edit().putString("queue", jobs.joinToString(";")).apply()
        schedule(context)
    }

    fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<EnhancementWorker>()
            .setConstraints(Constraints.Builder()
                .setRequiresCharging(context.imagePrefs.getBoolean("charging", false))
                .setRequiresStorageNotLow(true).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(QUEUE, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    @Synchronized
    fun control(context: Context, action: String) {
        val p = context.imagePrefs
        val editor = p.edit().putBoolean("paused", action == "pause")
        if (action == "cancel") {
            editor.remove("queue").putInt("generation", p.getInt("generation",0)+1)
                .putString("progress", "Fila cancelada")
        }
        editor.apply()
        if (action == "resume") schedule(context)
    }

    @Synchronized
    fun done(context: Context, job: String, generation: Int, status: String) {
        val p = context.imagePrefs
        if (generation != p.getInt("generation",0)) return
        val jobs = p.getString("queue","").orEmpty().split(';').filter { it != job }
        p.edit().putString("queue", jobs.joinToString(";")).putString("progress", status).apply()
    }
}

class EnhancementControl : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.action?.let { ImageQueue.control(context,it) }
    }
}

@Keep
class EnhancementWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val ctx = applicationContext
    private val prefs = ctx.imagePrefs
    private val power = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var generation = 0
    private var nextThermalCheck = 0L
    private class Paused : Exception()

    private suspend fun checkpoint() {
        currentCoroutineContext().ensureActive()
        if (generation != prefs.getInt("generation",0)) throw Paused()
        // Retain the staged pages during a short pause. Release the worker on long pauses.
        if (prefs.getBoolean("paused",false)) {
            val until = android.os.SystemClock.elapsedRealtime() + 120000L
            while (prefs.getBoolean("paused",false)) {
                if (android.os.SystemClock.elapsedRealtime() >= until) throw Paused()
                kotlinx.coroutines.delay(350)
            }
            if (generation != prefs.getInt("generation",0)) throw Paused()
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < nextThermalCheck) return
        nextThermalCheck = now + 2000
        if (Build.VERSION.SDK_INT >= 29 && prefs.getBoolean("thermal",true) &&
            power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            prefs.edit().putString("progress","Aguardando o celular esfriar").apply()
            throw Paused()
        }
    }

    private suspend fun progress(message: String, page: Int = 0, total: Int = 0) {
        prefs.edit().putString("progress",message).apply()
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = "offline_enhancement"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(channel,"Melhoria de imagem",NotificationManager.IMPORTANCE_LOW))
        }
        fun action(name: String) = PendingIntent.getBroadcast(ctx, 0,
            Intent(ctx, EnhancementControl::class.java).setAction(name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val count = prefs.getString("queue","").orEmpty().count { it == ';' }
        val notification = NotificationCompat.Builder(ctx,channel)
            .setSmallIcon(android.R.drawable.ic_menu_gallery).setOnlyAlertOnce(true)
            .setContentTitle("Melhorando qualidade · $count na fila").setContentText(message)
            .setOngoing(true).setProgress(total,page,total == 0)
            .addAction(0,"Pausar",action("pause")).addAction(0,"Cancelar",action("cancel")).build()
        setForeground(ForegroundInfo(38219,notification,if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0))
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        generation = prefs.getInt("generation",0)
        while (generation == prefs.getInt("generation",0) && !prefs.getBoolean("paused",false)) {
            val job = prefs.getString("queue","").orEmpty().substringBefore(';')
            if (job.isEmpty()) break
            val parts = job.split(',')
            try {
                checkpoint()
                progress("Preparando capítulo")
                val status = process(parts)
                ImageQueue.done(ctx,job,generation,status)
            } catch (e: Paused) {
                if (generation == prefs.getInt("generation",0) && !prefs.getBoolean("paused",false)) {
                    return@withContext Result.retry()
                }
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                ImageQueue.done(ctx,job,generation,"Memória insuficiente. Original mantido.")
            } catch (e: LinkageError) {
                ImageQueue.done(ctx,job,generation,"Motor ARM64 indisponível")
            } catch (e: Exception) {
                val reason = "Cap. #${parts.first()} · ${e.message ?: "Falha no processamento"}"
                prefs.edit().putString("error",reason).apply()
                ImageQueue.done(ctx,job,generation,reason)
            }
        }
        Result.success()
    }

    private suspend fun process(parts: List<String>): String {
        val id = parts[0].toLong()
        val manga = requireNotNull(Injekt.get<GetManga>().await(parts[1].toLong()))
        val chapter = requireNotNull(Injekt.get<GetChapter>().await(id))
        check(chapter.mangaId == manga.id)
        val source = requireNotNull(Injekt.get<SourceManager>().get(manga.source))
        val provider = Injekt.get<DownloadProvider>()
        val parent = requireNotNull(provider.findMangaDir(manga.title,source)) { "Pasta indisponível" }
        fun current() = provider.findChapterDir(chapter.name,chapter.scanlator,chapter.url,manga.title,source)
        val backup = ".yomotsu-original-$id"
        val temp = ".yomotsu-work-$id"
        val original = parent.findFile(backup)
        val savedName = prefs.getString("original-$id",null)
        var live = current()
        if (live == null && original != null && savedName != null) {
            check(original.renameTo(savedName)) { "Restaure o original em $backup" }
            live = current()
        }
        val active = requireNotNull(live) { "Baixe o capítulo primeiro" }
        val name = requireNotNull(active.name)
        val scale = parts[2].toInt()
        val title = "${manga.title} · ${chapter.name}"
        if (scale == 0) {
            val old = parent.findFile(backup) ?: return "$title · Sem original salvo"
            check(savedName == name)
            val retired = ".yomotsu-retired-$id"
            check(parent.findFile(retired) == null && active.renameTo(retired))
            try {
                check(old.renameTo(name))
            } finally {
                if (current() == null) parent.findFile(retired)?.renameTo(name)
            }
            if (current() != null) parent.findFile(retired)?.delete()
            prefs.edit().remove("original-$id").apply()
            return "$title · Original restaurado"
        }
        var changed = 0
        var interrupted = false
        val work = File(ctx.cacheDir,"enhance-$id")
        try {
            if (parent.findFile(backup) != null) return "$title · Restaure antes de aplicar outro modelo"
            val pack = Pack(ctx,scale,parts[3].toInt())
            check(pack.installed()) { "Baixe ${pack.name} nas configurações" }
            check(work.isDirectory || work.mkdirs())
            if (prefs.getBoolean("staged-$id",false)) parent.findFile(temp)?.delete()
            check(parent.findFile(temp) == null)
            prefs.edit().putBoolean("staged-$id",true).commit()
            val stage = requireNotNull(if (active.isDirectory) parent.createDirectory(temp) else parent.createFile(temp))
            engineLock.withLock {
                ImageEngine(pack,prefs.getInt("device",0)).use { engine ->
                    val page = File(work,"page")
                    suspend fun improve(index: Int, total: Int) {
                        checkpoint()
                        progress("$title · Página $index de $total",index,total)
                        if (engine.convert(page,prefs.getBoolean("wide",false),::checkpoint)) changed++
                    }
                    if (active.isDirectory) {
                        val files = active.listFiles().orEmpty().sortedBy { it.name }
                        files.forEachIndexed { index,file ->
                            check(file.isFile) { "Subpastas não suportadas" }
                            file.openInputStream().use { input -> page.outputStream().use { input.copyTo(it) } }
                            improve(index+1,files.size)
                            val target = requireNotNull(stage.createFile(requireNotNull(file.name)))
                            page.inputStream().use { input -> target.openOutputStream().use { input.copyTo(it) } }
                            check(target.length() == page.length())
                        }
                    } else {
                        check(name.endsWith(".cbz",true))
                        val archive = File(work,"input.cbz")
                        active.openInputStream().use { input -> archive.outputStream().use { input.copyTo(it) } }
                        ZipFile(archive).use { zip ->
                            ZipOutputStream(stage.openOutputStream().buffered()).use { out ->
                                out.setLevel(0)
                                val entries = zip.entries().asSequence().toList()
                                entries.forEachIndexed { index,entry ->
                                    checkpoint()
                                    out.putNextEntry(ZipEntry(entry.name))
                                    if (!entry.isDirectory) {
                                        check(entry.size in 0L..134217728L) { "Entrada muito grande" }
                                        zip.getInputStream(entry).use { input -> page.outputStream().use { input.copyTo(it) } }
                                        check(page.length() == entry.size)
                                        improve(index+1,entries.size)
                                        page.inputStream().use { it.copyTo(out) }
                                    }
                                    out.closeEntry()
                                }
                            }
                        }
                        stage.openInputStream().use { input -> archive.outputStream().use { input.copyTo(it) } }
                        ZipFile(archive).use { check(it.size() > 0) }
                    }
                }
            }
            checkpoint()
            if (changed == 0) return "$title · Nenhuma página elegível"
            check(current()?.uri == active.uri && parent.findFile(backup) == null)
            check(parent.findFile(temp)?.uri == stage.uri) { "O armazenamento alterou o nome temporário" }
            check(prefs.edit().putString("original-$id",name).commit())
            check(active.renameTo(backup)) { "Não foi possível preservar o original" }
            try {
                check(stage.renameTo(name)) { "Falha ao publicar o capítulo" }
            } finally {
                if (current() == null) parent.findFile(backup)?.renameTo(name)
            }
            check(current() != null)
            return "$title · $changed páginas melhoradas"
        } catch (e: Paused) {
            interrupted = true
            throw e
        } catch (e: CancellationException) {
            interrupted = true
            throw e
        } finally {
            work.deleteRecursively()
            if (prefs.getBoolean("staged-$id",false)) {
                parent.findFile(temp)?.delete()
                prefs.edit().remove("staged-$id").apply()
            }
            if (!interrupted && parts[4].toBoolean() && !prefs.getBoolean("paused",false) && generation == prefs.getInt("generation",0)) {
                current()?.let { file ->
                    try {
                        Injekt.get<TelegramCloudManager>().uploadChapter(manga,chapter,file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        prefs.edit().putString("error","$title · Falha no envio ao Telegram").apply()
                    }
                    Injekt.get<TranslationManager>().translateChapter(
                        manga = manga, chapter = chapter, origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
                    )
                }
            }
        }
    }
}
