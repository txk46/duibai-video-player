package app.duibai.player

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Process
import app.duibai.player.data.History
import app.duibai.player.data.Prefs
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** 能直接说给人听的错误。 */
class Oops(msg: String) : Exception(msg)

class App : Application() {
    companion object {
        lateinit var ctx: App private set
        val main = Handler(Looper.getMainLooper())
        /** 读 U 盘、联网这些后台工作。 */
        val io: ExecutorService = Executors.newCachedThreadPool { r -> Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "io") }
        /** 必须按顺序执行的写入。 */
        val writer: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "writer") }

        fun ui(f: () -> Unit) { main.post(f) }
        fun write(f: () -> Unit) { writer.execute { try { f() } catch (e: Throwable) { Logs.e("后台写入失败", e) } } }
        fun bg(f: () -> Unit) { io.execute { try { f() } catch (e: Throwable) { Logs.e("后台任务失败", e) } } }
    }

    override fun onCreate() {
        super.onCreate()
        ctx = this
        Logs.init(this)
        Prefs.init(this)
        History.init(filesDir)
    }
}
