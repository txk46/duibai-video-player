package app.duibai.player.ui

/** 界面配色。看片多在暗处，只有深色一套。 */
class Palette(val bg: Int, val ink: Int, val sub: Int, val line: Int, val acc: Int, val onAcc: Int, val panel: Int)

object Theme {
    val p = Palette(0xFF0E0E0F.toInt(), 0xFFECECEA.toInt(), 0xFF8F8F8C.toInt(), 0xFF2F2F31.toInt(), 0xFFF0F0EE.toInt(), 0xFF111111.toInt(), 0xF5161617.toInt())
    fun alpha(color: Int, a: Float) = (color and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * (color ushr 24)).toInt() shl 24)
    fun mix(a: Int, b: Int, t: Float): Int {
        fun f(s: Int) = (((a ushr s) and 255) + (((b ushr s) and 255) - ((a ushr s) and 255)) * t).toInt().coerceIn(0, 255)
        return (f(24) shl 24) or (f(16) shl 16) or (f(8) shl 8) or f(0)
    }
}
