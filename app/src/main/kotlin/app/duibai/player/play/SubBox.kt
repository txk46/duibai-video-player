package app.duibai.player.play

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import app.duibai.core.Guess
import app.duibai.core.Line
import app.duibai.core.Match
import app.duibai.core.Names
import app.duibai.core.Script
import app.duibai.core.Subs
import app.duibai.player.App
import app.duibai.player.Logs
import app.duibai.player.Oops
import app.duibai.player.data.History
import app.duibai.player.data.Prefs
import app.duibai.player.subs.Finder
import app.duibai.player.subs.Net
import app.duibai.player.subs.Web
import java.io.File
import java.security.MessageDigest

/** 一条可选的字幕：片子自带的 [track]、一个字幕文件 [file]，或者网上还没下载的 [web]。 */
class Choice(val id: String, val title: String, val note: String, val lang: String, val track: Track? = null, val file: File? = null, val web: Web? = null)

/** 一部片子的字幕：有哪些可选、现在用哪条、时间偏移多少、上网去找。只在界面线程使用，费时的活放后台。 */
@UnstableApi
class SubBox(private val media: Media, private val player: Player, private val changed: () -> Unit, private val say: (String) -> Unit) {
    private val seen = History.of(media.key)
    /** 下载的和手机传来的字幕，每部片子一个文件夹。 */
    private val dir = File(App.ctx.filesDir, "subs/" + MessageDigest.getInstance("SHA-1").digest(media.key.toByteArray()).take(10).joinToString("") { "%02x".format(it) })
    private var inside: List<Choice> = emptyList(); private var beside: List<Choice> = emptyList(); private var saved: List<Choice> = emptyList(); private var online: List<Choice> = emptyList()
    val choices get() = inside + beside + saved + online.filter { w -> saved.none { it.id == w.id } }

    var now: Choice? = null; private set
    var script: Script? = null; private set
    /** 字幕比原来晚多少毫秒，负数是提前。 */
    var offset = seen.offset; private set
    /** 找字幕的进展或结果，给面板显示。 */
    var status = ""; private set
    var busy = false; private set
    /** 用来找字幕的片名。 */
    var guess: Guess = if (seen.title.isEmpty()) media.guess else typed(seen.title); private set
    private var gen = 0; private var dead = false; private var begun = false

    /** 内嵌字幕当前的内容，以及放过的每一句从哪里开始。 */
    var cues: List<Cue> = emptyList(); private set
    private val heard = ArrayList<Long>()
    /** 最近放过的几句内嵌字幕。往回跳到一句话中间时，引擎要等下一句才给字幕，这时用记下来的补上。 */
    private class Said(val start: Long, val end: Long, val cues: List<Cue>)
    private val said = ArrayDeque<Said>(); private var from = 0L
    /** 这一刻该显示的内嵌字幕。 */
    fun cues(pos: Long): List<Cue> = cues.ifEmpty { if (script != null || now?.track == null) cues else said.lastOrNull { pos >= it.start && pos < it.end }?.cues ?: cues }
    /** 要跳转了：正在显示的那一句不知道哪里结束，不记。 */
    fun jump() { cues = emptyList() }

    fun close() { dead = true; gen++ }
    private fun ui(f: () -> Unit) = App.ui { if (!dead) f() }

    // ---------- 打开片子时自动挑一条 ----------

    /** 音轨和字幕轨都知道以后调用一次。 */
    fun begin() {
        inside = player.texts.filter { it.ok }.map { t -> val f = t.format; val n = Player.language(t.lang).ifEmpty { if (Regex("(?i)eng|英").containsMatchIn(t.label)) "英语" else if (Regex("(?i)chi|chs|cht|中|简|繁").containsMatchIn(t.label)) "中文" else "未标语言" }
            Choice("in:${t.id}", "自带 · $n" + tag(t), listOf(t.label, kind(f.sampleMimeType, f.codecs)).filter { it.isNotEmpty() }.joinToString(" · "), if (n == "英语") "en" else if (n == "中文") "zh" else t.lang, track = t) }
        if (begun) return; begun = true; val dur = player.dur
        App.bg {
            val b = near(dur); val s = kept()
            ui {
                beside = b; saved = s; val was = choices.firstOrNull { it.id == seen.sub }
                when {
                    seen.sub == "off" -> { status = "字幕已关掉"; changed() }
                    was != null -> pick(was, false)
                    else -> { val best = best(inside) ?: beside.firstOrNull { (it.lang == "en" || it.lang == "both") && PART !in it.title } ?: saved.firstOrNull(); if (best != null) pick(best, false) else auto() }
                }
            }
        }
    }
    private fun tag(t: Track): String { val l = t.label.lowercase(); return when { forced(t) -> PART; Regex("(?<![a-z])(sdh|cc|hearing)").containsMatchIn(l) || t.format.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND != 0 -> "（带音效说明）"; else -> "" } }
    private fun forced(t: Track) = t.format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 || Regex("(?i)forced|foreign|signs|特效").containsMatchIn(t.label)
    private fun kind(m: String?, c: String?): String { val x = (c ?: "") + " " + (m ?: ""); return when { "pgs" in x -> "图形字幕"; "vobsub" in x -> "图形字幕"; "dvb" in x -> "图形字幕"; "ssa" in x || "ass" in x -> "ASS"; else -> "" } }
    /** 自带的英文字幕里挑一条：完整的优先于只有外语片段的，文字的优先于图形的，普通的优先于带音效说明的。 */
    private fun best(l: List<Choice>): Choice? = l.filter { it.lang == "en" && !forced(it.track!!) }.minByOrNull { c -> (if (c.note.contains("图形")) 10 else 0) + (if (c.title.contains("音效")) 3 else 0) + (if (Regex("(?i)comment|导评").containsMatchIn(c.note)) 50 else 0) }

    private val PART = "（只有外语片段）"
    private val EXT = setOf("srt", "ass", "ssa", "vtt")
    /** 同一个文件夹（和里面的 subs 文件夹）里，名字对得上的字幕文件。 */
    private fun near(dur: Long): List<Choice> {
        val f = media.file ?: return emptyList(); val d = f.parentFile ?: return emptyList(); val stem = Names.strip(f.name); val vids = d.listFiles()?.filter { app.duibai.player.shelf.Disk.isVideo(it) } ?: return emptyList(); val g = media.guess
        val dirs = listOf(d) + (d.listFiles()?.filter { it.isDirectory && Regex("(?i)subs?|subtitles?|字幕").matches(it.name) } ?: emptyList()) + listOf(File(d, "Subs/$stem"), File(d, "subs/$stem")).filter { it.isDirectory }.distinctBy { it.path.lowercase() }
        val fs = dirs.flatMap { x -> x.listFiles()?.filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in EXT && it.length() in 20..(8L shl 20) } ?: emptyList() }.distinctBy { it.path }
        val own = fs.filter { s -> s.name.startsWith(stem, true) || s.parentFile?.name.equals(stem, true) || g.episode != null && Names.parse(s.name).let { it.episode == g.episode && (it.season == null || g.season == null || it.season == g.season) } || g.episode == null && app.duibai.player.shelf.Disk.only(vids) != null }
        return own.take(24).mapNotNull { s -> try { val x = Subs.parse(s.readBytes()); val few = dur > 600_000 && x.lines.size < dur / 30_000 || Regex("(?i)(?<![a-z])forced(?![a-z])").containsMatchIn(s.name)
            Choice("file:${s.name}", "文件夹里 · " + lang(x.lang) + (if (few) PART else if (x.hearing) "（带音效说明）" else ""), s.name, x.lang, file = s) } catch (e: Exception) { Logs.i("字幕文件读不了 ${e.message}"); null } }
            .sortedBy { c -> (when (c.lang) { "en" -> 0; "both" -> 1; "zh" -> 2; else -> 3 }) * 10 + (if (PART in c.title) 25 else 0) + (if (c.title.contains("音效")) 2 else 0) + (if (c.note.startsWith(stem, true)) 0 else 1) }
    }
    private fun lang(l: String) = when (l) { "en" -> "英文"; "zh" -> "中文"; "both" -> "中英双语"; else -> "其他语言" }
    /** 以前下载过、传过的。文件名是「编号.srt」，旁边的「编号.name」记着它原来叫什么。 */
    private fun kept(): List<Choice> = (dir.listFiles()?.filter { it.extension == "srt" } ?: emptyList()).sortedByDescending { it.lastModified() }.map { f -> val n = File(dir, f.nameWithoutExtension + ".name").let { if (it.exists()) it.readText() else f.name }; val up = f.name.startsWith("up"); Choice((if (up) "up:" else "web:") + f.nameWithoutExtension, if (up) "手机传来的" else "网上 · " + brief(n), n, "en", file = f) }
    /** 从字幕的名字里提炼版本信息。 */
    private fun brief(raw: String): String { val hi = Regex("(?i)(?<![a-z])(sdh|hi|cc|hearing)(?![a-z])").containsMatchIn(raw); val n = raw.replace(Regex("(?i)[-. _\\[(]+(sdh|hi|cc|en|eng|english)[\\])]?(?=[-. _]|$)"), ""); val r = Names.release(n); return listOf(when (r.source) { "bluray" -> "蓝光版"; "web" -> "网络版"; "hdtv" -> "电视版"; "dvd" -> "DVD 版"; "cam" -> "枪版"; else -> "" }, if ("extended" in r.editions) "加长版" else if ("director" in r.editions) "导演剪辑版" else "", r.res?.let { "${it}p" } ?: "", r.group?.uppercase() ?: "").filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "没写版本" } + if (hi) "（带音效说明）" else "" }

    // ---------- 换字幕 ----------

    /** 用某一条；null 表示不显示。[user] 表示是人选的。 */
    fun pick(c: Choice?, user: Boolean = true) {
        val g = ++gen; if (user && c != null && c.id != now?.id && now != null) move(0)
        if (c == null) { now = null; script = null; cues = emptyList(); player.textOff(); status = "字幕已关掉"; seen.sub = "off"; History.save(); changed(); return }
        if (c.web != null) { fetch(listOf(c), g, false); return }
        if (c.track != null) { player.choose(c.track); player.delay = offset; script = null; cues = emptyList(); forget(); done(c, user); return }
        App.bg {
            val s = try { Subs.parse(c.file!!.readBytes()) } catch (e: Exception) { Logs.e("字幕打不开 ${c.id.substringBefore(':')}", e); null }
            ui { if (g != gen) return@ui; if (s == null) say("这条字幕打不开，换一条试试") else use(c, s, user) }
        }
    }
    private fun use(c: Choice, s: Script, user: Boolean) { player.textOff(); cues = emptyList(); script = if (s.lang == "both") s.englishOnly() else s; done(c, user) }
    private fun done(c: Choice, user: Boolean) { now = c; seen.sub = c.id; busy = false; status = ""; Logs.i("字幕 ${c.id.substringBefore(':')} ${c.lang} ${script?.lines?.size ?: 0} 句${if (user) "，手动选的" else ""}"); History.save(); changed() }
    private fun move(ms: Long) { offset = ms.coerceIn(-600_000, 600_000); seen.offset = offset }
    fun shift(ms: Long) { move(ms); if (now?.track != null) { player.delay = offset; forget() }; changed() }
    private fun forget() { heard.clear(); said.clear() }
    fun keep() = History.save()

    // ---------- 上网找 ----------

    private fun typed(t: String): Guess { val g = Names.parse("$t.mkv"); val m = media.guess; return Guess(g.title, g.alt, g.year, g.season ?: m.season, g.episode ?: m.episode, m.release) }
    /**
     * 自动去找：只找名字里有年份、集数、片源或清晰度的影视片。
     * 其他视频不自动联网，名字不会发出去；想找的话，在字幕面板里自己选。
     */
    private fun auto() {
        val g = media.guess; val known = g.year != null || g.series || g.release.source != null || g.release.res != null; val min = player.dur / 60000
        if (!Prefs.auto) { status = "没有英文字幕，按 ↓ 可以上网找"; changed(); return }
        if (media.personal || seen.title.isEmpty() && (!known || min < 8)) { status = if (min < 40 || media.personal) "没有字幕" else "没有英文字幕，按 ↓ 可以上网找"; changed(); return }
        search(null)
    }
    /** 上网找英文字幕。[title] 是手动输入的片名，空着就用认出来的。 */
    fun search(title: String?) {
        if (title != null) { seen.title = title.trim(); guess = if (seen.title.isEmpty()) media.guess else typed(seen.title); History.save() }
        val g = ++gen; val q = guess; val fps = player.info?.frameRate?.takeIf { it > 0 }?.let { (it * 1000).toInt() } ?: 0; val t0 = System.currentTimeMillis()
        busy = true; status = "正在找英文字幕…"; online = emptyList(); changed()
        App.bg {
            try {
                val films = Finder.films(q); if (films.isEmpty()) throw Oops("没有认出这部片子，可以改一下片名再找")
                Logs.i("认片用时 ${System.currentTimeMillis() - t0} 毫秒，候选 ${films.size} 部"); val h = media.file?.let { Finder.hash(it) }; var l: List<Web> = emptyList(); var film = films[0]
                for (f in films.take(3)) { film = f; l = try { Finder.search(f, q, h, media.size, fps) } catch (e: Oops) { if (f === films[0] && films.none { !it.series }) throw e else emptyList() }; if (l.isNotEmpty()) break }
                if (l.isEmpty()) throw Oops("《${films[0].title}》暂时没有英文字幕"); Logs.i("找到 ${l.size} 条英文字幕，共用时 ${System.currentTimeMillis() - t0} 毫秒")
                ui { if (g != gen) return@ui; val u = l.distinctBy { w -> w.name.lowercase().removeSuffix(".srt") }; online = (u + (l - u.toSet())).take(40).map { Choice("web:${it.id}", "网上 · " + brief(it.names.joinToString(" ")), it.name, "en", web = it) }; found = "${film.title}（${film.year}）"; status = "找到 ${l.size} 条，正在下载…"; changed(); fetch(online.take(4), g, true) }
            } catch (e: Throwable) { if (e !is Oops) Logs.e("找字幕失败", e) else Logs.i("找字幕没有结果：${e.message}"); val m = Net.why(e); ui { if (g != gen) return@ui; busy = false; status = m; changed(); say("$m\u3002按 ↓ 打开字幕面板") } }
        }
    }
    /** 认出来的片名，显示在面板上，认错了一眼能看出来。 */
    var found = ""; private set

    /** 依次下载，用第一条和片长对得上的；都对不上就先用第一条能打开的。 */
    private fun fetch(l: List<Choice>, g: Int, auto: Boolean) {
        busy = true; if (!auto) status = "正在下载…"; changed(); val dur = player.dur
        App.bg {
            var plan: Pair<Choice, Script>? = null; var fit = false; var err: Throwable? = null
            for (c in l) {
                if (g != gen) return@bg
                try {
                    val b = Finder.download(c.web!!); val s = Subs.parse(b); if (s.lang != "en" && s.lang != "both") { Logs.i("${c.id} 不是英文"); if (auto) continue }
                    val ok = Match.fits(s, dur); if (plan == null || ok) { dir.mkdirs(); val f = File(dir, c.web.id.filter { it.isLetterOrDigit() } + ".srt"); f.writeBytes(b); File(dir, f.nameWithoutExtension + ".name").writeText(c.note); plan = Choice(c.id, c.title, c.note, "en", file = f) to s; fit = ok }
                    if (ok || !auto) break; Logs.i("${c.id} 和片长对不上")
                } catch (e: Exception) { err = e; Logs.e("下载字幕失败 ${c.id}", e) }
            }
            val s = kept()
            ui {
                if (g != gen) return@ui; saved = s; busy = false; val p = plan
                if (p == null) { status = err?.let { if (it is Subs.Bad) "这条字幕打不开，换一条试试" else Net.why(it) } ?: "没有合适的英文字幕"; changed(); say(status); return@ui }
                use(p.first, p.second, !auto); say(if (!auto) (if (fit) "换好了" else "换好了，不过它的长度和片子对不上") else if (fit) other(p.first.note) ?: ("已找到英文字幕" + (if (found.isNotEmpty()) "：$found" else "") + "\u3002时间对不上可以按 ↓ 调") else "找到了字幕，但长度和片子对不上，不对可以按 ↓ 换一条")
            }
        }
    }

    /** 字幕写明了是别的版本：时间多半差几秒，提醒一句。 */
    private fun other(note: String): String? { val a = media.guess.release.source ?: return null; val b = Names.release(note).source ?: return null; return if (a == b) null else "只找到${mapOf("bluray" to "蓝光版", "web" to "网络版", "hdtv" to "电视版", "dvd" to "DVD 版", "cam" to "枪版")[b]}的字幕，和片子版本不同，时间可能差几秒，按 ↓ 可以调" }

    /** 收下手机传来的字幕文件或压缩包，返回给网页的说明。在后台线程调用。 */
    fun receive(name: String, b: ByteArray): String {
        val zip = b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte(); if (!zip && Regex("(?i)\\.(rar|7z)$").containsMatchIn(name)) throw Oops("这种压缩包打不开，请先解压再传")
        val all = if (zip) unzip(b) else listOf(name to b); if (all.isEmpty()) throw Oops("压缩包里没有字幕文件"); var err = "字幕打不开"
        val g = media.guess; val ok = all.mapNotNull { (n, x) -> try { Triple(n, x, Subs.parse(x)) } catch (e: Subs.Bad) { err = e.message ?: err; null } }; if (ok.isEmpty()) throw Oops(err)
        // 压缩包里常有好几集、好几种语言，先挑集数对的，再挑英文
        val (n, x, s) = ok.maxByOrNull { (n, _, s) -> (if (g.episode != null && Names.parse(n).episode == g.episode) 100 else 0) + when (s.lang) { "en" -> 30; "both" -> 20; "zh" -> 5; else -> 0 } }!!
        dir.mkdirs(); val f = File(dir, "up${System.currentTimeMillis()}.srt"); f.writeBytes(x); File(dir, f.nameWithoutExtension + ".name").writeText(n); val k = kept()
        ui { gen++; saved = k; k.firstOrNull { it.file?.name == f.name }?.let { move(0); use(it, s, true) } }
        return "已经用上，共 ${s.lines.size} 句" + (if (zip && ok.size > 1) "（从 ${ok.size} 个里选了 $n）" else "") + (if (s.lang == "zh") "，是中文字幕" else "")
    }
    private fun unzip(b: ByteArray): List<Pair<String, ByteArray>> {
        val out = ArrayList<Pair<String, ByteArray>>(); var sum = 0
        // 中文系统打的压缩包，文件名常常不是 UTF-8
        for (cs in listOf(Charsets.UTF_8, java.nio.charset.Charset.forName("GB18030"))) try {
            out.clear(); java.util.zip.ZipInputStream(b.inputStream(), cs).use { z -> while (out.size < 200) { val e = z.nextEntry ?: break; if (e.isDirectory || e.name.substringAfterLast('.').lowercase() !in EXT || e.name.substringAfterLast('/').startsWith(".")) continue
                val o = java.io.ByteArrayOutputStream(); val t = ByteArray(8192); while (true) { val n = z.read(t); if (n < 0) break; o.write(t, 0, n); sum += n; if (o.size() > 8 shl 20 || sum > 64 shl 20) throw Oops("压缩包太大") }; out.add(e.name.substringAfterLast('/') to o.toByteArray()) } }; return out
        } catch (e: Oops) { throw e } catch (e: Exception) { if (cs != Charsets.UTF_8) throw Oops("压缩包打不开") }
        return out
    }

    // ---------- 显示和重听 ----------

    fun lines(pos: Long): List<Line> = script?.at(pos - offset) ?: emptyList()
    /** 下一次字幕要变的时刻。 */
    fun change(pos: Long): Long { val s = script ?: return Long.MAX_VALUE; val n = s.change(pos - offset); return if (n == Long.MAX_VALUE) n else n + offset }
    fun onCues(c: List<Cue>, at: Long) {
        if (cues.isNotEmpty() && at > from && at - from < 15_000 && said.none { it.start == from }) { said.addLast(Said(from, at, cues)); while (said.size > (if (cues.any { it.bitmap != null }) 6 else 40)) said.removeFirst() }
        cues = if (script == null && now != null) c else emptyList(); from = at
        if (cues.isNotEmpty()) { val i = heard.binarySearch(at); if (i < 0) heard.add(-i - 1, at) }
    }
    /** 这一刻之前（含）最近一句从哪里开始；[back] 再往前数几句。没有就是 null。 */
    fun begins(pos: Long, back: Int): Long? {
        script?.let { s -> val i = s.index(pos - offset); var k = i; var n = back; while (n > 0 && k > 0) { val t = s.lines[k].start; while (k > 0 && s.lines[k].start == t) k--; n-- }; return s.lines.getOrNull(k)?.let { it.start + offset } }
        val i = heard.binarySearch(pos).let { if (it < 0) -it - 2 else it }; return heard.getOrNull(i - back)
    }
}
