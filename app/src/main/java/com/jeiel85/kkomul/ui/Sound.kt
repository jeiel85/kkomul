package com.jeiel85.kkomul.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the garden asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** A leaf is eaten. */
    fun eat()
    /** A fruit is eaten. */
    fun treat()
    /** A fruit lies in the bed. */
    fun comes()
    /** A stone has appeared. */
    fun stone()
    /** It ran into something. */
    fun bump()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var crunch: Int? = null
    @Volatile private var sweet: Int? = null
    @Volatile private var blip: Int? = null
    @Volatile private var tok: Int? = null
    @Volatile private var thud: Int? = null

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-9 * d) * (d / .004).coerceAtMost(1.0) }
            // A leaf: one short crunch.
            crunch = load("crunch-v1", .14) { t -> hiss(t) * exp(-48 * t) * .4 + sin(2 * PI * 700 * t) * exp(-34 * t) * .2 }
            // A fruit: two notes going up.
            sweet = load("sweet-v1", .5) { t -> (note(t, 0.0, 659.3) + note(t, .09, 987.8)) * .3 }
            // A fruit lies there: one small high note.
            blip = load("blip-v1", .3) { t -> note(t, 0.0, 1318.5) * .22 }
            // A stone: a short knock.
            tok = load("tok-v1", .12) { t -> (sin(2 * PI * (320 - 900 * t) * t) * exp(-40 * t) + hiss(t) * exp(-90 * t) * .3) * .45 }
            // Into the fence: a low thump.
            thud = load("thud-v1", .4) { t -> (sin(2 * PI * (120 - 110 * t) * t) * exp(-11 * t) + hiss(t) * exp(-60 * t) * .25) * (t / .003).coerceAtMost(1.0) * .6 }
        }
    }

    override fun eat() = play(crunch, .5f)
    override fun treat() = play(sweet, .6f)
    override fun comes() = play(blip, .45f)
    override fun stone() = play(tok, .5f)
    override fun bump() = play(thud, .7f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Kkomul", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
