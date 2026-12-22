package app.duibai.player.play

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.tanh

/**
 * 把 5.1、7.1 合成左右两路。投影仪自己只有两个喇叭，交给系统去合的话，有的机器会直接丢掉中间声道，对白就没了。
 * 中间声道给得比标准做法多一些，对白更清楚；偶尔超出的峰值用平滑的曲线压住，不会爆音。
 */
class Downmix : BaseAudioProcessor() {
    private var left = FloatArray(0); private var right = FloatArray(0)

    override fun onConfigure(f: AudioFormat): AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(f)
        val l = matrix(f.channelCount) ?: return AudioFormat.NOT_SET
        left = l; right = FloatArray(l.size) { mirror(it, l) }
        return AudioFormat(f.sampleRate, 2, f.encoding)
    }

    override fun queueInput(b: ByteBuffer) {
        val n = left.size; val frames = b.remaining() / (2 * n); val out = replaceOutputBuffer(frames * 4)
        repeat(frames) {
            var l = 0f; var r = 0f
            for (k in 0 until n) { val x = b.getShort(); l += x * left[k]; r += x * right[k] }
            out.putShort(limit(l)); out.putShort(limit(r))
        }
        b.position(b.limit()); out.flip()
    }

    companion object {
        /** 各声道进左路的比例，声道顺序同安卓：左前 右前 中 低音 左后 右后 左侧 右侧。一两个声道的不用处理。 */
        fun matrix(n: Int): FloatArray? = when (n) {
            3 -> floatArrayOf(.7f, 0f, .75f)
            4 -> floatArrayOf(.75f, 0f, .5f, 0f)
            5 -> floatArrayOf(.65f, 0f, .85f, .45f, 0f)
            6 -> floatArrayOf(.65f, 0f, .85f, .3f, .45f, 0f)
            7 -> floatArrayOf(.65f, 0f, .85f, .3f, .3f, .3f, .3f)
            8 -> floatArrayOf(.65f, 0f, .85f, .3f, .35f, 0f, .35f, 0f)
            else -> null
        }
        /** 右路的比例：成对的声道互换，中间和低音两边一样。 */
        fun mirror(i: Int, l: FloatArray): Float = when (l.size) { 4 -> l[i xor 1]; 5 -> l[intArrayOf(1, 0, 2, 4, 3)[i]]; 6 -> l[intArrayOf(1, 0, 2, 3, 5, 4)[i]]; 8 -> l[intArrayOf(1, 0, 2, 3, 5, 4, 7, 6)[i]]; else -> l[if (i < 2) 1 - i else i] }
        private const val KNEE = 26000f; private const val ROOM = 32767f - KNEE
        fun limit(x: Float): Short { val a = abs(x); if (a <= KNEE) return x.toInt().toShort(); val y = KNEE + ROOM * tanh((a - KNEE) / ROOM); return (if (x < 0) -y else y).toInt().toShort() }
    }
}

/** 只在测试包里用：每放一秒，把最终输出的左右声道响度记进日志，确认真的有声音。 */
class Meter : BaseAudioProcessor() {
    private var n = 0; private var l = 0.0; private var r = 0.0; private var peak = 0; private var rate = 48000; private var ch = 2; private var left = 4
    override fun onConfigure(f: AudioFormat): AudioFormat { rate = f.sampleRate; ch = f.channelCount; left = 4; return f }
    override fun queueInput(b: ByteBuffer) {
        val out = replaceOutputBuffer(b.remaining())
        while (b.hasRemaining()) { var a = 0; var z = 0; for (k in 0 until ch) { val x = b.getShort(); out.putShort(x); if (k == 0) a = x.toInt(); if (k == 1 || ch == 1) z = x.toInt() }; l += a * a.toDouble(); r += z * z.toDouble(); peak = maxOf(peak, abs(a), abs(z))
            if (++n >= rate) { if (left-- > 0) app.duibai.player.Logs.i("响度 左 ${Math.sqrt(l / n).toInt()} 右 ${Math.sqrt(r / n).toInt()} 峰值 $peak 声道 $ch"); n = 0; l = 0.0; r = 0.0; peak = 0 } }
        out.flip()
    }
}
