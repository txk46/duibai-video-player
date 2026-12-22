package app.duibai.player

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 自带的运行日志。有些投影仪系统会裁剪 logcat,所以错误和崩溃都写到应用自己的文件里，
 * 可以在网页上下载。只记录运行情况，不含文件名和片名。
 */
object Logs {
    private lateinit var dir: File
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private const val MAX = 400_000L

    val file get() = File(dir, "log.txt")
    private val old get() = File(dir, "log-old.txt")

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "log").apply { mkdirs() }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { write("崩溃 线程=${t.name}\n" + Log.getStackTraceString(e)) } catch (_: Throwable) {}
            if (prev != null) prev.uncaughtException(t, e) else Process.killProcess(Process.myPid())
        }
        i("启动 ${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) 安卓 ${Build.VERSION.RELEASE}(API ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL} 内存上限 ${Runtime.getRuntime().maxMemory() shr 20}MB 核心 ${Runtime.getRuntime().availableProcessors()}")
    }

    fun i(s: String) { Log.i("duibai", s); try { write(s) } catch (_: Throwable) {} }
    fun e(s: String, e: Throwable? = null) { Log.e("duibai", s, e); try { write("错误 $s" + if (e != null) "\n" + Log.getStackTraceString(e) else "") } catch (_: Throwable) {} }

    /** 出错信息里常带着文件的完整路径，写进日志前去掉，只留后缀；认出来的片名也不留。 */
    private val PATH = Regex("(?:content|file)://[^\\s,]+|/(?:storage|mnt|sdcard)/[^\\n]*?(\\.[A-Za-z0-9]{2,4})?(?=: |\\n|$)"); private val TITLE = Regex("《[^》]*》")
    private fun clean(s: String) = s.replace(PATH) { "[文件${it.groupValues[1]}]" }.replace(TITLE, "《…》")

    @Synchronized private fun write(s: String) {
        if (file.length() > MAX) { old.delete(); file.renameTo(old) }
        file.appendText(fmt.format(Date()) + " " + clean(s) + "\n")
    }

    @Synchronized fun text(): String = (if (old.exists()) old.readText() else "") + (if (file.exists()) file.readText() else "")
}
