package app.duibai.player.shelf

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import app.duibai.core.Names
import app.duibai.player.App
import java.io.File

/** 找 U 盘、列文件夹。读 U 盘可能要等，都放在后台线程调用。 */
object Disk {
    private val VIDEO = setOf("mkv", "mp4", "m4v", "mov", "ts", "m2ts", "mts", "avi", "flv", "webm", "3gp", "mpg", "mpeg", "vob", "wmv", "rmvb", "rm", "asf", "f4v")
    private val SKIP = setOf("Android", "\$RECYCLE.BIN", "System Volume Information", "LOST.DIR", "lost+found")
    private val INNER = setOf("emulated", "self", "sdcard0", "enterprise")

    fun ext(n: String) = n.substringAfterLast('.', "").lowercase()
    /** Mac 会在 U 盘上留下「._片名.mkv」这样的小文件，不是视频。ts 也可能是程序代码，要看大小。 */
    fun isVideo(f: File): Boolean { val n = f.name; return !n.startsWith(".") && ext(n) in VIDEO && (f.length() > if (ext(n) == "ts") 4L shl 20 else 100_000L) }

    fun roots(): List<File> {
        val l = ArrayList<File>()
        fun add(f: File) { if (f.isDirectory && f.canRead() && l.none { same(it, f) } && f.list()?.isNotEmpty() == true) l.add(f) }
        // 直接问系统有哪些盘。别用 getExternalFilesDirs：这么一问，系统会在每个盘上建一个空的 Android/data/…
        try { (App.ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager).storageVolumes.forEach { v -> v.uuid?.let { add(File("/storage/$it")) } } } catch (_: Exception) {}
        for (base in listOf("/storage", "/mnt/media_rw", "/mnt/usb_storage", "/mnt/usb", "/mnt/usbhost")) File(base).listFiles()?.forEach { if (it.name !in INNER) add(it) }
        try { File("/proc/mounts").forEachLine { x -> val p = x.split(' ').getOrNull(1) ?: return@forEachLine; if ((p.startsWith("/storage/") || p.startsWith("/mnt/usb")) && "emulated" !in p && "self" !in p) add(File(p)) } } catch (_: Exception) {}
        return l
    }
    val inner: File get() = Environment.getExternalStorageDirectory()
    /** 同一个盘会同时出现在 /storage 和 /mnt/media_rw 下面，名字相同的只算一次。 */
    private fun same(a: File, b: File) = a.path == b.path || a.name == b.name && a.totalSpace == b.totalSpace

    /** 列出一个文件夹里的子文件夹和视频，各自按人的习惯排序。 */
    fun list(d: File): Pair<List<File>, List<File>> {
        val fs = d.listFiles() ?: throw java.io.IOException("读不到 ${d.path}")
        val by = Comparator<File> { a, b -> Names.natural.compare(a.name, b.name) }
        return fs.filter { it.isDirectory && !it.name.startsWith(".") && it.name !in SKIP }.sortedWith(by) to fs.filter { it.isFile && isVideo(it) }.sortedWith(by)
    }

    private val EXTRA = Regex("(?i)(^|[ ._-])(sample|trailer|预告|花絮|片花)([ ._-]|$)")
    /** 文件夹里（往下四层）有哪些视频，最多数到 [max] 个。蓝光原盘只算最大的那一个。 */
    fun videos(d: File, max: Int = 400, depth: Int = 0): List<File> {
        File(d, "BDMV/STREAM").listFiles()?.filter { ext(it.name) == "m2ts" }?.maxByOrNull { it.length() }?.let { return listOf(it) }
        val (ds, vs) = try { list(d) } catch (_: Exception) { return emptyList() }; val out = ArrayList(vs)
        if (depth < 4) for (x in ds) { if (out.size >= max) break; out.addAll(videos(x, max - out.size, depth + 1)) }
        return out.take(max)
    }
    /** 只装了一部片子的文件夹，返回那部片子。样片和预告不算。 */
    fun only(l: List<File>): File? { val big = l.maxByOrNull { it.length() } ?: return null; return if (l.all { it === big || EXTRA.containsMatchIn(it.name) && it.length() < big.length() / 4 }) big else null }
}
