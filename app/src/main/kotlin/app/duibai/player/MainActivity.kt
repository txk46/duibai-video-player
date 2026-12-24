package app.duibai.player

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.media3.common.util.UnstableApi
import app.duibai.player.play.Media
import app.duibai.player.play.PlayLayer
import app.duibai.player.shelf.BrowseLayer
import app.duibai.player.ui.*
import java.io.File

/** 唯一的活动：下面一层放视频画面，上面一层是自绘界面；翻译遥控器按键。 */
@UnstableApi
class MainActivity : Activity() {
    lateinit var stage: Stage private set
    /** 视频画面。单独一个图层，由投影仪的硬件直接显示，4K 和 HDR 不经过界面。 */
    lateinit var video: SurfaceView private set
    private lateinit var home: BrowseLayer
    private var ratio = 0f

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        stage = Stage(this); video = SurfaceView(this).apply { visibility = View.GONE; isFocusable = false }
        val box = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }; box.addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)); box.addView(stage, FrameLayout.LayoutParams(-1, -1))
        box.addOnLayoutChangeListener { _, l, t, r, bt, ol, ot, or, ob -> if (r - l != or - ol || bt - t != ob - ot) box.post { fit(ratio) } }
        setContentView(box); stage.requestFocus(); immersive(); stage.onEmpty = { finish() }; Diag.dump(this)
        stage.whenReady { home = BrowseLayer(stage); stage.push(home, false); handle(intent) }
        val f = IntentFilter().apply { addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED); addAction(Intent.ACTION_MEDIA_EJECT); addAction(Intent.ACTION_MEDIA_REMOVED); addAction(Intent.ACTION_MEDIA_BAD_REMOVAL); addDataScheme("file") }
        registerReceiver(disk, f)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); stage.whenReady { handle(i) } }

    /** U 盘插上或拔掉。正在放那个盘里的片子时，要马上关掉文件，否则系统会把应用一起结束。 */
    private val disk = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val path = i.data?.path ?: return; val on = i.action == Intent.ACTION_MEDIA_MOUNTED; Logs.i("U 盘${if (on) "插上" else "拔掉"} ${i.action?.substringAfterLast('_')}")
            if (!on) (stage.find { it is PlayLayer } as PlayLayer?)?.unplugged(path); App.main.removeCallbacks(reload); App.main.postDelayed(reload, 700)
        }
    }
    private val reload = Runnable { if (::home.isInitialized) stage.eachLayer { if (it is BrowseLayer) it.load(true) } }

    // ---------- 画面 ----------

    fun video(on: Boolean) { video.visibility = if (on) View.VISIBLE else View.GONE; if (!on) ratio = 0f }
    /** 按画面比例居中放到最大，多出来的地方留黑边。 */
    fun fit(r: Float) {
        ratio = r; val box = video.parent as View; val w = box.width; val h = box.height; if (w <= 0 || h <= 0) return
        val p = video.layoutParams as FrameLayout.LayoutParams; var nw = w; var nh = h; if (r > 0) { if (w > h * r) nw = Math.round(h * r) else nh = Math.round(w / r) }
        // 只差几个像素就铺满，免得边上露一条细缝
        if (w - nw < 6) nw = w; if (h - nh < 6) nh = h; if (p.width != nw || p.height != nh) { p.width = nw; p.height = nh; video.layoutParams = p }
    }

    // ---------- 从别的应用打开、交给别的应用 ----------

    private fun handle(i: Intent?) {
        val u = i?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return; i.action = null
        // 有的文件管理器只给文件路径，要先有存储权限才读得到
        if (!canRead()) askRead { play(u) } else play(u)
    }
    private fun play(u: Uri) = App.bg {
        val f = real(u); val m = if (f != null) Media(f) else { val (n, s) = about(u); Media(u, null, n, s) }
        App.ui { stage.popTo(home); stage.push(PlayLayer(stage, m), false) }
    }
    /** 尽量找到真实的文件路径，这样才能找同文件夹的字幕和下一集。 */
    private fun real(u: Uri): File? {
        if (u.scheme == "file") return File(u.path ?: return null).takeIf { it.canRead() }
        try { contentResolver.query(u, arrayOf("_data"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { p -> File(p) }?.takeIf { f -> f.canRead() }?.let { f -> return f } } } catch (_: Exception) {}
        val p = u.path ?: return null; for (k in listOf("/storage/", "/mnt/")) { val a = p.indexOf(k); if (a >= 0) File(p.substring(a)).takeIf { it.isFile && it.canRead() }?.let { return it } }
        return null
    }
    private fun about(u: Uri): Pair<String, Long> { var n = u.lastPathSegment?.substringAfterLast('/') ?: "视频"; var s = 0L; try { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { n = it.getString(0) ?: n; s = it.getLong(1) } } } catch (_: Exception) {}; return n to s }

    /** 放不了的，交给投影仪上别的播放器。 */
    fun handOver(m: Media) {
        // 按路径交出去，别的播放器最容易认；系统默认不许这么传，这里单独放行
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val l = packageManager.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY).filter { it.activityInfo.packageName != packageName }
        if (l.isEmpty()) { stage.toast("没有找到别的播放器"); return }
        try { if (l.size == 1) startActivity(i.setClassName(l[0].activityInfo.packageName, l[0].activityInfo.name)) else stage.push(PanelLayer(stage, "用哪个打开", "返回键 取消") { l.map { a -> Row.choice(a.loadLabel(packageManager).toString(), false, id = a.activityInfo.name) { stage.top?.close(); try { startActivity(Intent(i).setClassName(a.activityInfo.packageName, a.activityInfo.name)) } catch (e: Exception) { Logs.e("交给别的播放器失败", e); stage.toast("打不开") } } } }) }
        catch (e: ActivityNotFoundException) { stage.toast("没有找到别的播放器") }
    }

    // ---------- 系统状态 ----------

    /** 打开应用的同时按了键，主窗口也可能以为自己没有焦点。开头几秒看几次，没有就重新要。 */
    private var front = false; private var tries = 0
    private val focus = object : Runnable { override fun run() { if (!front || tries++ >= 3 || TextInput.shown || window.decorView.hasWindowFocus()) return; Logs.i("窗口没接到焦点，重新要一次"); Focus.again(window); App.main.postDelayed(this, 1500) } }
    @Suppress("DEPRECATION")
    private fun immersive() { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) { immersive(); downs.clear(); cancelLong() } }
    override fun onPause() { super.onPause(); front = false; stage.eachLayer { it.onPause() } }
    override fun onResume() { super.onResume(); front = true; tries = 0; App.main.removeCallbacks(focus); App.main.postDelayed(focus, 500); stage.eachLayer { it.onResume() } }
    override fun onStop() { super.onStop(); Logs.i("进入后台"); (stage.find { it is PlayLayer } as PlayLayer?)?.background() }
    override fun onDestroy() { TextInput.close(); unregisterReceiver(disk); stage.eachLayer { it.onHide() }; super.onDestroy() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c) }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level in TRIM_MEMORY_RUNNING_LOW until TRIM_MEMORY_UI_HIDDEN || level >= TRIM_MEMORY_BACKGROUND) Logs.i("系统提示内存紧张 $level") }

    fun canRead() = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    private var onPermission: ((Boolean) -> Unit)? = null
    fun askRead(f: (Boolean) -> Unit) { val old = onPermission; onPermission = { old?.invoke(it); f(it) }; if (old == null) requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 7) }
    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) { val f = onPermission; onPermission = null; f?.invoke(r.isNotEmpty() && r[0] == 0) }

    // ---------- 按键 ----------

    /** 已经按下、等待抬起的键。没有按下记录的抬起一律忽略（比如关掉系统弹窗时漏过来的）。 */
    private val downs = HashSet<Int>()
    private val seen = HashSet<Int>()
    private var longFired = false
    private val longRun = Runnable { longFired = true; stage.key(Key(K.OK_LONG)) }
    private fun cancelLong() { App.main.removeCallbacks(longRun) }

    private fun map(code: Int, typing: Boolean): K? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_UP -> K.UP
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_DOWN -> K.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> K.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> K.RIGHT
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_SELECT -> K.OK
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_MEDIA_STOP -> K.BACK
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_TV_CONTENTS_MENU, KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START -> K.MENU
        KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_BUTTON_R1 -> K.NEXT
        KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_BUTTON_L1 -> K.PREV
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> K.FF
        KeyEvent.KEYCODE_MEDIA_REWIND -> K.RW
        KeyEvent.KEYCODE_CAPTIONS -> K.DOWN
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> K.PLAY
        KeyEvent.KEYCODE_DEL -> K.DEL
        KeyEvent.KEYCODE_SPACE -> if (typing) null else K.PLAY
        else -> null
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (TextInput.shown) { downs.clear(); cancelLong(); return true }
        val top = stage.top ?: return super.dispatchKeyEvent(ev)
        val code = ev.keyCode; stage.keyAt = ev.eventTime
        // 每个键第一次按下时记一笔，用来确认遥控器上哪些键能传到应用；正在打字时不记
        if (ev.action == KeyEvent.ACTION_DOWN && !top.typing && seen.add(code)) Logs.i("首次按键 ${KeyEvent.keyCodeToString(code)} 扫描码 ${ev.scanCode}")
        val k = map(code, top.typing)
        if (k == null) {
            val ch = ev.unicodeChar.toChar()
            if (top.typing && ev.action == KeyEvent.ACTION_DOWN && (ch.code in 32..126 || ch.isLetterOrDigit() || ch.code > 0x3400)) { stage.key(Key(K.CHAR, 0, ch)); return true }
            return super.dispatchKeyEvent(ev)
        }
        if (ev.action == KeyEvent.ACTION_DOWN) {
            if (ev.repeatCount == 0) downs.add(code) else if (code !in downs) return true
            if (k == K.OK) {
                if (ev.repeatCount > 0) { if (ev.isLongPress && top.longOk && !longFired) { cancelLong(); longRun.run() }; return true }
                longFired = false
                // 需要区分长短按的界面，短按在抬手时才算数
                if (top.longOk) { App.main.postDelayed(longRun, 520); return true }
                longFired = true; stage.key(Key(K.OK)); return true
            }
            stage.key(Key(k, ev.repeatCount)); return true
        }
        if (ev.action == KeyEvent.ACTION_UP) {
            if (!downs.remove(code)) return true
            if (k == K.OK) { cancelLong(); if (!longFired && !ev.isCanceled) { longFired = true; stage.key(Key(K.OK)) } }
            else stage.keyUp(k)
            return true
        }
        return super.dispatchKeyEvent(ev)
    }
}
