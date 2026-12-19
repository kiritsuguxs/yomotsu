package eu.kanade.enhance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.Keep
import java.io.File
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Keep
internal object EnhanceNative {
    init { System.loadLibrary("yomotsu_dbnet") }
    external fun open(dir: String, gpu: Boolean): Long
    external fun close(handle: Long)
    external fun tile(handle: Long, src: IntArray, w: Int, h: Int, x: Int, y: Int,
                      tw: Int, th: Int, scale: Int, dst: IntArray): Boolean
}

internal val Context.imagePrefs get() = getSharedPreferences("image-enhancement", Context.MODE_PRIVATE)
internal val supported get() = Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && android.os.Process.is64Bit()
internal val engineLock = Mutex()

internal class Pack(context: Context, val scale: Int, val noise: Int) {
    val dir = File(context.noBackupFilesDir, "enhance/$scale-$noise")
    val name = if (scale == 1) "Waifu2x CUNet 1×" else "Real-CUGAN SE 2×"
    private val prefix = if (scale == 1) {
        "nihui/waifu2x-ncnn-vulkan/64914665c45893135c9e50c1c296170a121b9f77/models/models-cunet/noise${noise}_model"
    } else {
        "nihui/realcugan-ncnn-vulkan/395302c5c70f1bff604c974e92e0a87e45c9f9ee/models/models-se/up2x-denoise${noise}x"
    }
    private val params = if (scale == 1) "86534c19ce74bf699d3732e61b136a44c6922d1a" else "f28c67aa6e450035831020f60f2202e669e27af7"
    private val weights = if (scale == 1) listOf("ac9dc8aecab87e3ae5fba8b806bcdf4a74bfdf70", "07bf0d8b6f1f8d17af1d412ea3d596c1efe1e498", "b112695dbfd5c83f89141daaaecd7ca502a6469a") else listOf("c8ccf485f9a3c4c71c8d3995d7a62739ba0d7640", "7d6b03b60b90a8561a29d35beeed641a6b51224d", "39916823fbb735e77e6da10f0d6592b486d17177")
    fun installed() = File(dir, "net.param").isFile && File(dir, "net.bin").isFile

    // Match the Git object IDs of the files in the pinned upstream commits.
    suspend fun install() = withContext(Dispatchers.IO) {
        engineLock.withLock {
            dir.mkdirs()
            for ((ext, expected) in listOf("bin" to weights[noise-1], "param" to params)) {
                val file = File(dir, "net.$ext")
                val request = URL("https://raw.githubusercontent.com/$prefix.$ext").openConnection()
                request.connectTimeout = 15000
                request.readTimeout = 30000
                val bytes = request.getInputStream().use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(32768)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        check(out.size() + read <= 5000000)
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
                val hash = MessageDigest.getInstance("SHA-1")
                hash.update("blob ${bytes.size}\u0000".toByteArray())
                check(hash.digest(bytes).joinToString("") { "%02x".format(it) } == expected) {
                    "Arquivo de modelo incompleto ou inválido"
                }
                val tmp = File(dir, "$ext.part")
                tmp.writeBytes(bytes)
                check(tmp.renameTo(file))
            }
        }
    }
}

internal fun fitsImageBudget(width: Int, height: Int, scale: Int, limit: Long): Boolean {
    if (scale !in 1..2 || width !in 1..(65500 / scale) || height !in 1..(65500 / scale)) return false
    return width.toLong() * height * 4 * (1 + scale * scale) <= limit
}

internal class ImageEngine(private val pack: Pack, private val device: Int) : java.io.Closeable {
    private var handle = 0L
    var gpu = device != 2
        private set
    private val scale = pack.scale
    private val block = 192
    private val src = IntArray(256 * 256)
    private val dst = IntArray(block * block * scale * scale)

    override fun close() {
        if (handle != 0L) EnhanceNative.close(handle)
        handle = 0L
    }

    suspend fun render(input: Bitmap, checkpoint: suspend () -> Unit): Bitmap {
        val width = input.width
        val height = input.height
        val output = Bitmap.createBitmap(width * scale, height * scale, Bitmap.Config.ARGB_8888)
        try {
            // Include adjacent pixels at internal boundaries. Native code replicates outer edges.
            val pad = if (scale == 1) 28 else 18
            for (y in 0 until height step block) for (x in 0 until width step block) {
                checkpoint()
                val tw = minOf(block, width-x)
                val th = minOf(block, height-y)
                val left = maxOf(0, x-pad)
                val top = maxOf(0, y-pad)
                val w = minOf(width, x+tw+pad)-left
                val h = minOf(height, y+th+pad)-top
                input.getPixels(src, 0, w, left, top, w, h)
                fun runTile(): Boolean {
                    if (handle == 0L) handle = EnhanceNative.open(pack.dir.path, gpu)
                    return handle != 0L && EnhanceNative.tile(handle, src, w, h, x-left, y-top, tw, th, scale, dst)
                }
                if (!runTile()) {
                    check(gpu && device == 0) { "Processador ou modelo incompatível" }
                    close()
                    gpu = false
                    check(runTile()) { "Falha ao processar na CPU" }
                }
                output.setPixels(dst, 0, tw*scale, x*scale, y*scale, tw*scale, th*scale)
            }
            return output
        } catch (e: Throwable) {
            output.recycle()
            throw e
        }
    }

    suspend fun convert(file: File, skipWide: Boolean, checkpoint: suspend () -> Unit): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        val w = opts.outWidth
        val h = opts.outHeight
        if (w <= 0 || h <= 0 || (skipWide && w >= 1080)) return false
        val format = when (opts.outMimeType) {
            "image/jpeg" -> Bitmap.CompressFormat.JPEG
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP
            else -> return false
        }
        if (format == Bitmap.CompressFormat.WEBP && maxOf(w,h)*scale > 16383) return false
        val budget = minOf(192L shl 20, Runtime.getRuntime().maxMemory()/2)
        if (!fitsImageBudget(w,h,scale,budget)) return false
        if (opts.outMimeType == "image/webp") {
            val header = ByteArray(21)
            file.inputStream().use { if (it.read(header) == 21 && (header[20].toInt() and 2) != 0 &&
                String(header,12,4,Charsets.US_ASCII) == "VP8X") return false }
        }
        val input = BitmapFactory.decodeFile(file.path) ?: return false
        try {
            val out = render(input, checkpoint)
            try {
                file.outputStream().buffered().use { check(out.compress(format, 95, it)) }
            } finally { out.recycle() }
        } finally { input.recycle() }
        return true
    }
}
