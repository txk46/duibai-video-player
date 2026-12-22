package app.duibai.player

import android.app.Activity
import android.os.Bundle
import app.duibai.core.Match
import app.duibai.core.Names
import app.duibai.core.Script
import app.duibai.core.Subs
import app.duibai.player.subs.Finder
import app.duibai.player.subs.Web
import java.io.File

/**
 * 只在测试包里：读 files/names.txt，逐个认片、找字幕，并像正式流程那样从前四条里挑第一条和片长对得上的。
 * 每行：片长（分钟）、指纹、文件大小、帧率乘以 1000、相对路径，用制表符隔开。结果写到 files/found.txt，选中的字幕存进 files/found/。
 */
class SelfTest : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val out = File(filesDir, "found.txt"); out.writeText(""); val dir = File(filesDir, "found").apply { deleteRecursively(); mkdirs() }
        Thread {
            for ((i, x) in File(filesDir, "names.txt").readLines().filter { it.isNotBlank() }.withIndex()) {
                val f = x.split("\t"); val dur = (f[0].toDouble() * 60000).toLong(); val p = f[4].split("/"); val t0 = System.currentTimeMillis()
                val r = try {
                    val g = Names.parse(p.last(), p.dropLast(1).reversed()); val fs = Finder.films(g); var film = fs.firstOrNull() ?: throw Exception("没有认出"); val t1 = System.currentTimeMillis(); var l = emptyList<Web>()
                    for (y in fs.take(3)) { film = y; l = Finder.search(y, g, f[1].ifEmpty { null }, f[2].toLong(), f[3].toInt()); if (l.isNotEmpty()) break }
                    val t2 = System.currentTimeMillis(); if (l.isEmpty()) throw Exception("${fs[0].tt} ${fs[0].title} 没有英文字幕")
                    val u = l.distinctBy { it.name.lowercase().removeSuffix(".srt") }; var pick: Pair<Int, Script>? = null; var fit = false
                    for ((k, w) in (u + (l - u.toSet())).take(4).withIndex()) { val raw = Finder.download(w); val s = Subs.parse(raw); if (s.lang != "en" && s.lang != "both") continue; val ok = Match.fits(s, dur); if (pick == null || ok) { pick = k to s; fit = ok; File(dir, "%02d.srt".format(i)).writeBytes(raw) }; if (ok) break }
                    val (k, s) = pick ?: throw Exception("前四条都不是英文"); val w = u[k]
                    "${film.tt} ${film.title} (${film.year})\t${l.size} 条\t第 ${k + 1} 条 ${w.names.joinToString(" / ").take(110)}\t${s.lines.size} 句 ${if (fit) "长度对得上" else "长度对不上"}${if (s.hearing) " 带音效" else ""}\t认 ${t1 - t0} 找 ${t2 - t1} 共 ${System.currentTimeMillis() - t0}"
                } catch (e: Throwable) { "失败 ${e.javaClass.simpleName} ${e.message}" }
                out.appendText("$i\t${p.last().take(44)}\t$r\n"); Thread.sleep(600)
            }
            out.appendText("完\n")
        }.start()
    }
}
