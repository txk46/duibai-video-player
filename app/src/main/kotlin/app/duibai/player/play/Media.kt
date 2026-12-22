package app.duibai.player.play

import android.net.Uri
import app.duibai.core.Guess
import app.duibai.core.Match
import app.duibai.core.Names
import java.io.File

/** 要播放的一个视频。从 U 盘打开的有 [file]，别的应用交过来的可能只有 [uri]。 */
class Media(val uri: Uri, val file: File?, val name: String, val size: Long, val title: String = "") {
    constructor(f: File) : this(Uri.fromFile(f), f, f.name, f.length())
    val key = "$name|$size"
    val guess: Guess by lazy { Names.parse(name, dirs(file)) }
    val label: String get() = label(guess, name)

    /** 同一个文件夹里排在后面的一个；[same] 要求是同一部剧的下一集。 */
    fun next(l: List<File>, step: Int = 1, same: Boolean = false): File? {
        val i = l.indexOfFirst { it.path == file?.path }; val n = if (i < 0) null else l.getOrNull(i + step); if (n == null || !same) return n
        val a = guess; val b = Names.parse(n.name, dirs(n)); if (a.episode == null || b.episode == null) return null
        return n.takeIf { Match.similar(a.title.ifEmpty { a.alt ?: "" }, b.title.ifEmpty { b.alt ?: "" }) >= .8 && (b.season ?: 0) * 1000 + b.episode!! > (a.season ?: 0) * 1000 + a.episode!! }
    }
    /** 看起来像手机、相机拍的，不拿它的名字上网去查。 */
    val personal: Boolean get() = Regex("(?i)^(img|vid|mvi|dsc|dscn|gopr|gh0|gx0|dji|pxl|wp|screen|录屏|屏幕|微信|mmexport|wx_camera|video[-_ ]?\\d)[-_ ]?.*|^\\d{8}[-_ ]?\\d{4,}.*|^[0-9a-f]{24,}.*").matches(name)

    companion object {
        /** 上级文件夹的名字，从里到外，不含 U 盘自己的名字。 */
        fun dirs(f: File?): List<String> { val out = ArrayList<String>(); var d = f?.parentFile; while (d != null && out.size < 4) { val up = d.parentFile ?: break; if (up.path in ROOTS || up.path == "/") break; out.add(d.name); d = up }; return out }
        private val ROOTS = setOf("/storage", "/storage/emulated", "/mnt/media_rw", "/mnt/usb_storage", "/mnt/usb", "/mnt/usbhost", "/mnt")
        /** 认得准才显示整理过的片名，否则原样显示文件名。 */
        fun label(g: Guess, name: String): String = if (g.episode != null || g.year != null || g.release.source != null) g.label() else Names.strip(name)
    }
}
