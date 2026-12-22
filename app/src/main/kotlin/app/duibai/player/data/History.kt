package app.duibai.player.data

import app.duibai.player.App
import app.duibai.player.Logs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一部片子的记录。[key] 是文件名加大小，U 盘换个插口路径变了也认得。 */
class Seen(val key: String) {
    var path = ""; var name = ""; var pos = 0L; var dur = 0L; var time = 0L
    /** 选过的字幕（Choice.id，空着表示没定过）、时间偏移、音轨。 */
    var sub = ""; var offset = 0L; var audio = ""
    /** 手动输入过的片名。 */
    var title = ""
    /** 从「继续看」里移除了。 */
    var hidden = false
    val done get() = dur > 0 && pos >= dur - maxOf(60_000L, minOf(dur / 20, 480_000L))
    val part get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    fun json(): JSONObject = JSONObject().put("key", key).put("path", path).put("name", name).put("pos", pos).put("dur", dur).put("time", time).put("sub", sub).put("offset", offset).put("audio", audio).put("title", title).put("hidden", hidden)
}

/** 看到哪里、选了哪条字幕。只在界面线程改，写盘在后台。 */
object History {
    private lateinit var file: File
    private val all = LinkedHashMap<String, Seen>()

    fun init(dir: File) {
        file = File(dir, "history.json")
        for (f in listOf(file, File(dir, "history.bak"))) try {
            if (!f.exists()) continue
            val a = JSONArray(f.readText()); all.clear()
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); all[o.getString("key")] = Seen(o.getString("key")).apply { path = o.optString("path"); name = o.optString("name"); pos = o.optLong("pos"); dur = o.optLong("dur"); time = o.optLong("time"); sub = o.optString("sub"); offset = o.optLong("offset"); audio = o.optString("audio"); title = o.optString("title"); hidden = o.optBoolean("hidden") } }
            return
        } catch (e: Exception) { Logs.e("观看记录读不出来 ${f.name}", e) }
    }

    fun get(key: String): Seen? = all[key]
    fun of(key: String): Seen = all.getOrPut(key) { Seen(key) }
    /** 最近看过、还没看完的，新的在前。 */
    fun recent(n: Int): List<Seen> = all.values.filter { !it.hidden && !it.done && it.pos > 30_000 && it.time > 0 }.sortedByDescending { it.time }.take(n)

    fun save() {
        if (all.size > 600) for (s in all.values.sortedBy { it.time }.take(all.size - 500)) all.remove(s.key)
        val a = JSONArray(); for (s in all.values) a.put(s.json()); val t = a.toString()
        // 先写新文件再替换，中途断电也不会丢掉旧记录
        App.write { val n = File(file.path + ".new"); n.writeText(t); val b = File(file.parentFile, "history.bak"); if (file.exists()) { b.delete(); file.renameTo(b) }; if (!n.renameTo(file)) throw java.io.IOException("观看记录写不进去") }
    }
}
