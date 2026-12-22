package app.duibai.player.subs

import app.duibai.core.Guess
import app.duibai.core.Match
import app.duibai.core.Names
import app.duibai.core.Subs
import app.duibai.player.Logs
import app.duibai.player.Oops
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** IMDb 上的一部片子。 */
class Film(val tt: String, val title: String, val year: Int, val series: Boolean)
/** 网上的一条字幕。 */
class Web(val id: String, val url: String, val names: List<String>, val fps: Int, val score: Int) { val name get() = names.firstOrNull { it.isNotBlank() } ?: "未命名" }

/** 上网找英文字幕：片名 → IMDb 编号 → 字幕列表 → 按版本排序。都在后台线程调用。 */
object Finder {
    private const val IMDB = "https://v3.sg.media-imdb.com/suggestion/x/"
    private const val META = "https://v3-cinemeta.strem.io/catalog/"
    private const val SUBS = "https://opensubtitles-v3.strem.io/subtitles/"

    /** 文件指纹，和 OpenSubtitles 用的算法一样。太小的文件算不了。 */
    fun hash(f: File): String? = try {
        val n = f.length(); if (n < 1 shl 17) null else RandomAccessFile(f, "r").use { r -> val a = ByteArray(1 shl 16); val b = ByteArray(1 shl 16); r.readFully(a); r.seek(n - b.size); r.readFully(b); Subs.hash(n, a, b) }
    } catch (e: Exception) { Logs.i("算不出文件指纹：${e.message}"); null }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun suggest(q: String): List<Film> {
        val o = JSONObject(String(Net.get(IMDB + enc(q.lowercase()) + ".json"))); val a = o.optJSONArray("d") ?: return emptyList(); val out = ArrayList<Film>()
        for (i in 0 until a.length()) { val x = a.getJSONObject(i); val k = x.optString("qid"); val id = x.optString("id"); if (id.startsWith("tt") && k in KINDS) out.add(Film(id, x.optString("l"), x.optInt("y"), k.startsWith("tv") && k != "tvMovie" && k != "tvSpecial" && k != "tvShort")) }
        return out
    }
    private val KINDS = setOf("movie", "tvSeries", "tvMiniSeries", "tvMovie", "tvSpecial", "video", "tvShort", "short")
    /** 备用的片名查询。 */
    private fun meta(q: String, series: Boolean): List<Film> {
        val k = if (series) "series" else "movie"; val a = JSONObject(String(Net.get("$META$k/top/search=${enc(q)}.json"))).optJSONArray("metas") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("id").startsWith("tt") }.map { Film(it.optString("id"), it.optString("name"), it.optString("releaseInfo").take(4).toIntOrNull() ?: 0, series) }
    }

    /** 认片：先用英文名，认不准再用中文名；还不行就从后往前去掉几个词。返回最像的几部。 */
    fun films(g: Guess): List<Film> {
        val names = listOfNotNull(g.title.ifEmpty { null }, g.alt).distinct(); if (names.isEmpty()) throw Oops("认不出片名")
        var err: Exception? = null; var answered = false
        fun ask(q: String): List<Film> { for (f in listOf<() -> List<Film>>({ suggest(q) }, { meta(q, g.series) })) try { val l = f(); answered = true; if (l.isNotEmpty()) return l } catch (e: Exception) { if (err == null) err = e; if (Net.offline(e)) throw e }; return emptyList() }
        val got = LinkedHashMap<String, Pair<Film, Double>>()
        fun add(q: String, l: List<Film>, cn: Boolean) { for ((i, f) in l.withIndex()) { val s = rate(g, q, f, i, cn); if (s > (got[f.tt]?.second ?: -9.0)) got[f.tt] = f to s } }
        for (n in names) { val cn = n.any { it.code > 0x2E80 }; add(n, ask(n), cn); if ((got.values.maxOfOrNull { it.second } ?: 0.0) >= GOOD) break }
        if ((got.values.maxOfOrNull { it.second } ?: 0.0) < OK) {
            // 「Fight Club 10th Anniversary Edition」这类带尾巴的
            val w = g.title.split(' '); var n = w.size - 1; var left = 4
            while (n >= 1 && left-- > 0 && (got.values.maxOfOrNull { it.second } ?: 0.0) < OK) { val q = w.take(n).joinToString(" "); if (q.length >= 3) add(q, ask(q), false); n-- }
        }
        if (got.isEmpty() && !answered) throw err ?: Oops("没有认出这部片子")
        return got.values.sortedByDescending { it.second }.filter { it.second >= .25 }.map { it.first }.take(4)
    }
    private const val GOOD = 1.2; private const val OK = .75
    private fun rate(g: Guess, q: String, f: Film, i: Int, cn: Boolean): Double {
        // 用中文名查，网站返回的是英文名，没法比较，只能相信它的排序
        var s = if (cn) .85 - i * .1 else Match.similar(q, f.title)
        // 网站认识别名：查 Se7en，排第一的是 Seven。它排第一、年份又对得上，就信它
        val y = g.year; if (i == 0 && y != null && y == f.year) s = maxOf(s, .85)
        if (y != null && f.year > 0 && !g.series) { val d = Math.abs(y - f.year); s += if (d == 0) .35 else if (d == 1) .2 else -.45 }
        if (y == null || g.series) s += .1 - i * .03
        s += if (g.series == f.series) .15 else -.7
        return s
    }

    private fun fetch(path: String): List<JSONObject> { val a = JSONObject(String(Net.get("$SUBS$path.json", 6000, 14000))).optJSONArray("subtitles") ?: return emptyList(); return (0 until a.length()).map { a.getJSONObject(it) } }

    /** 找某部片子的英文字幕，最合适的在前。[video] 是视频帧率乘以 1000。 */
    fun search(f: Film, g: Guess, hash: String?, size: Long, video: Int): List<Web> {
        val base = if (f.series) "series/${f.tt}:${g.season ?: 1}:${g.episode ?: throw Oops("这是剧集，但认不出是第几集，请把集数一起输入，比如 ${f.title} S01E02")}" else "movie/${f.tt}"
        val pool = Executors.newFixedThreadPool(2)
        try {
            val jobs = ArrayList<Pair<Boolean, java.util.concurrent.Future<List<JSONObject>>>>()
            // 带着指纹查，网站给的候选要多好几倍；算不出指纹时用全零代替
            jobs.add((hash != null) to pool.submit(Callable { fetch("$base/videoHash=${hash ?: "0000000000000000"}&videoSize=${maxOf(size, 1)}") })); jobs.add(false to pool.submit(Callable { fetch(base) }))
            val seen = LinkedHashMap<String, Web>(); var err: Throwable? = null; var ok = false
            for ((exact, j) in jobs) {
                val l = try { j.get(21, TimeUnit.SECONDS).also { ok = true } } catch (e: java.util.concurrent.ExecutionException) { err = e.cause; emptyList() } catch (e: java.util.concurrent.TimeoutException) { err = java.net.SocketTimeoutException(); emptyList() }
                var n = 0
                for (x in l) {
                    if (x.optString("lang") != "eng") continue; val id = x.optString("id"); val u = x.optString("url"); if (id.isEmpty() || id in seen || !u.startsWith("https://")) continue
                    val names = listOf(x.optString("subtitleFileName"), x.optString("movieReleaseName")).filter { it.isNotBlank() && it != "null" }
                    seen[id] = Web(id, u, names, x.optInt("fpsMilli"), Match.score(g, names, x.optInt("fpsMilli"), video, n++) + if (exact) 6 else 0)
                }
            }
            if (!ok) throw err ?: Oops("字幕网站没有回应")
            return seen.values.sortedByDescending { it.score }
        } finally { pool.shutdownNow() }
    }
    fun download(w: Web): ByteArray = Net.get(w.url, 6000, 14000)
}
