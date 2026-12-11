package org.nookling.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cozy, Nintendo/Animal-Crossing-inspired procedural micro sound-effects engine (0 KB APK bloat!).
 * - Synthesizes 10 warm acoustic/foley 16-bit PCM WAV clips once into cacheDir and plays via SoundPool
 *   with zero audio-focus stealing (never pauses the owner's music!).
 * - Strictly respects Prefs.sfxEnabled, Prefs.sfxVolume (0.25..1.0), and optional silent-ringer auto-mute.
 */
object SoundFx {
    private const val TAG = Pages.TAG
    private const val SAMPLE_RATE = 22050
    private const val CACHE_VERSION = "v1"

    private const val ID_KNOCK = "knock"
    private const val ID_STEP = "step"
    private const val ID_WHOOSH_DOWN = "whoosh_down"
    private const val ID_WHOOSH_UP = "whoosh_up"
    private const val ID_POP = "pop"
    private const val ID_POKE = "poke"
    private const val ID_LAND = "land"
    private const val ID_WIN = "win"
    private const val ID_NOTIFY = "notify"
    private const val ID_SKATE = "skate"
    private const val ID_SHY = "shy"
    private const val ID_EQUIP = "equip"

    @Volatile
    private var initialized = false

    @Volatile
    private var initializing = false

    private var pool: SoundPool? = null
    private val soundIds = HashMap<String, Int>()
    private val readyIds = HashSet<Int>()

    fun warmUp(context: Context) {
        if (initialized || initializing) return
        initializing = true
        val appCtx = context.applicationContext
        Thread {
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val sp = SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attrs)
                    .build()
                sp.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) synchronized(readyIds) { readyIds.add(sampleId) }
                }

                val dir = File(appCtx.cacheDir, "nookling_sfx_$CACHE_VERSION")
                if (!dir.exists()) dir.mkdirs()

                val specs: List<Pair<String, () -> ShortArray>> = listOf(
                    ID_KNOCK to ::synthKnock,
                    ID_STEP to ::synthStep,
                    ID_WHOOSH_DOWN to { synthWhoosh(rising = false) },
                    ID_WHOOSH_UP to { synthWhoosh(rising = true) },
                    ID_POP to ::synthPop,
                    ID_POKE to ::synthPoke,
                    ID_LAND to ::synthLand,
                    ID_WIN to ::synthWin,
                    ID_NOTIFY to ::synthNotify,
                    ID_SKATE to ::synthSkate,
                    ID_SHY to ::synthShy,
                    ID_EQUIP to ::synthEquip,
                )

                for ((name, gen) in specs) {
                    val f = File(dir, "$name.wav")
                    if (!f.exists() || f.length() < 64L) {
                        writeWav(f, gen())
                    }
                    val sid = sp.load(f.absolutePath, 1)
                    if (sid > 0) soundIds[name] = sid
                }
                pool = sp
                initialized = true
            } catch (e: Exception) {
                Log.w(TAG, "SoundFx warmUp failed", e)
            } finally {
                initializing = false
            }
        }.start()
    }

    private fun canPlay(context: Context, force: Boolean): Float {
        val prefs = Prefs(context)
        if (!force && !prefs.sfxEnabled) return 0f
        if (!force && prefs.sfxRespectSilent) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return 0f
        }
        return prefs.sfxVolume.coerceIn(0.15f, 1.0f)
    }

    private fun play(context: Context, id: String, gain: Float = 1.0f, rate: Float = 1.0f, force: Boolean = false) {
        val baseVol = canPlay(context, force)
        if (baseVol <= 0.001f) return
        if (!initialized) {
            warmUp(context)
            return
        }
        val sp = pool ?: return
        val sid = soundIds[id] ?: return
        val isReady = synchronized(readyIds) { sid in readyIds }
        if (!isReady) return
        val vol = (baseVol * gain).coerceIn(0.02f, 1.0f)
        val safeRate = rate.coerceIn(0.7f, 1.45f)
        runCatching { sp.play(sid, vol, vol, 1, 0, safeRate) }
    }

    fun knock(context: Context) = play(context, ID_KNOCK, gain = 0.85f, rate = 0.96f + Random.nextFloat() * 0.08f)

    fun step(context: Context, scale: Float = 1.0f) {
        val g = (0.14f + 0.42f * scale.coerceIn(0.1f, 1.0f))
        play(context, ID_STEP, gain = g, rate = 0.92f + Random.nextFloat() * 0.18f)
    }

    fun whoosh(context: Context, rising: Boolean = false) =
        play(context, if (rising) ID_WHOOSH_UP else ID_WHOOSH_DOWN, gain = 0.52f)

    fun pop(context: Context) = play(context, ID_POP, gain = 0.62f, rate = 0.90f + Random.nextFloat() * 0.24f)

    fun poke(context: Context) = play(context, ID_POKE, gain = 0.58f, rate = 0.94f + Random.nextFloat() * 0.14f)

    fun land(context: Context, impact: Float = 0.5f) {
        val k = impact.coerceIn(0.12f, 1.0f)
        play(context, ID_LAND, gain = 0.28f + 0.52f * k, rate = 0.94f + (1f - k) * 0.12f)
    }

    fun win(context: Context) = play(context, ID_WIN, gain = 0.72f)

    fun notifyChime(context: Context) = play(context, ID_NOTIFY, gain = 0.78f)

    fun skate(context: Context) = play(context, ID_SKATE, gain = 0.48f, rate = 0.95f + Random.nextFloat() * 0.10f)

    fun shy(context: Context) = play(context, ID_SHY, gain = 0.68f)

    fun equip(context: Context) = play(context, ID_EQUIP, gain = 0.68f)

    fun preview(context: Context) {
        if (!initialized) warmUp(context)
        play(context, ID_WIN, gain = 0.80f, force = true)
    }

    // ---- Cozy Procedural DSP Synthesizers (warm wood / glass / marimba / soft air) ----

    private fun samplesFor(ms: Int): Int = (SAMPLE_RATE * ms / 1000.0).toInt().coerceAtLeast(64)

    private fun toShort(v: Double): Short = (v.coerceIn(-0.98, 0.98) * 32000.0).toInt().toShort()

    /** Crisp glassy-wooden knuckle knock on phone screen. */
    private fun synthKnock(): ShortArray {
        val n = samplesFor(78)
        val out = ShortArray(n)
        var ph1 = 0.0
        var ph2 = 0.0
        var ph3 = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val envBody = exp(-t * 54.0)
            val envTap = exp(-t * 170.0)
            val f1 = 195.0 + 145.0 * exp(-t * 95.0)
            val f2 = 540.0 + 220.0 * exp(-t * 120.0)
            val f3 = 1850.0
            ph1 += 2.0 * PI * f1 / SAMPLE_RATE
            ph2 += 2.0 * PI * f2 / SAMPLE_RATE
            ph3 += 2.0 * PI * f3 / SAMPLE_RATE
            val atk = (i / 18.0).coerceAtMost(1.0)
            val sig = (sin(ph1) * 0.56 + sin(ph2) * 0.30) * envBody + sin(ph3) * 0.16 * envTap
            out[i] = toShort(sig * atk * 0.88)
        }
        return out
    }

    /** Feather-light chibi running footstep pat. */
    private fun synthStep(): ShortArray {
        val n = samplesFor(42)
        val out = ShortArray(n)
        var ph = 0.0
        var lp = 0.0
        val rng = Random(42)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 96.0)
            val f = 175.0 + 95.0 * exp(-t * 140.0)
            ph += 2.0 * PI * f / SAMPLE_RATE
            val white = rng.nextDouble(-1.0, 1.0)
            lp = lp * 0.72 + white * 0.28
            val atk = (i / 14.0).coerceAtMost(1.0)
            out[i] = toShort((sin(ph) * 0.58 + lp * 0.26) * env * atk * 0.72)
        }
        return out
    }

    /** Soft airy swoosh for scurrying away or hopping out. */
    private fun synthWhoosh(rising: Boolean): ShortArray {
        val n = samplesFor(175)
        val out = ShortArray(n)
        val rng = Random(if (rising) 11 else 22)
        var lp1 = 0.0
        var lp2 = 0.0
        var ph = 0.0
        for (i in 0 until n) {
            val u = i.toDouble() / n
            val env = sin(u * PI) * (1.0 - 0.35 * u)
            val white = rng.nextDouble(-1.0, 1.0)
            val alpha = if (rising) (0.06 + 0.20 * u) else (0.24 - 0.18 * u)
            lp1 += (white - lp1) * alpha
            lp2 += (lp1 - lp2) * (alpha * 0.85)
            val freq = if (rising) (250.0 + 440.0 * u * u) else (560.0 - 340.0 * u)
            ph += 2.0 * PI * freq / SAMPLE_RATE
            out[i] = toShort(((lp1 - lp2) * 1.45 + sin(ph) * 0.18) * env * 0.68)
        }
        return out
    }

    /** Adorable upward-chirping soap bubble pop. */
    private fun synthPop(): ShortArray {
        val n = samplesFor(62)
        val out = ShortArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val u = i.toDouble() / n
            val t = i.toDouble() / SAMPLE_RATE
            val f = 370.0 + 780.0 * u * u
            ph += 2.0 * PI * f / SAMPLE_RATE
            val env = sin((u * 0.92).coerceAtMost(1.0) * PI) * exp(-t * 28.0)
            out[i] = toShort(sin(ph) * env * 0.78)
        }
        return out
    }

    /** Warm wooden marimba poke tick. */
    private fun synthPoke(): ShortArray {
        val n = samplesFor(88)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val atk = (i / 22.0).coerceAtMost(1.0)
            val e1 = exp(-t * 38.0)
            val e2 = exp(-t * 74.0)
            val sig = sin(2.0 * PI * 540.0 * t) * 0.62 * e1 +
                sin(2.0 * PI * 1080.0 * t) * 0.24 * e2 +
                sin(2.0 * PI * 1620.0 * t) * 0.08 * e2
            out[i] = toShort(sig * atk * 0.78)
        }
        return out
    }

    /** Soft cushioned boot landing thud. */
    private fun synthLand(): ShortArray {
        val n = samplesFor(84)
        val out = ShortArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val f = 148.0 * exp(-t * 16.0) + 58.0
            ph += 2.0 * PI * f / SAMPLE_RATE
            val atk = (i / 24.0).coerceAtMost(1.0)
            val env = exp(-t * 42.0)
            out[i] = toShort(sin(ph) * env * atk * 0.82)
        }
        return out
    }

    /** Cozy sparkling C-major-9th music-box win chime! */
    private fun synthWin(): ShortArray {
        val n = samplesFor(460)
        val out = ShortArray(n)
        val notes = listOf(
            0.00 to 587.33, // D5
            0.07 to 739.99, // F#5
            0.14 to 880.00, // A5
            0.22 to 1174.66, // D6
        )
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            var sig = 0.0
            for ((start, freq) in notes) {
                val dt = t - start
                if (dt < 0.0) continue
                val atk = (dt / 0.008).coerceAtMost(1.0)
                val env = exp(-dt * 11.5)
                sig += (sin(2.0 * PI * freq * dt) * 0.72 + sin(2.0 * PI * freq * 2.0 * dt) * 0.22) * env * atk
            }
            out[i] = toShort(sig * 0.44)
        }
        return out
    }

    /** Warm gentle double-bell notification chime (F5 -> A5). */
    private fun synthNotify(): ShortArray {
        val n = samplesFor(360)
        val out = ShortArray(n)
        val notes = listOf(0.00 to 698.46, 0.11 to 880.00)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            var sig = 0.0
            for ((start, freq) in notes) {
                val dt = t - start
                if (dt < 0.0) continue
                val atk = (dt / 0.009).coerceAtMost(1.0)
                val env = exp(-dt * 12.5)
                sig += (sin(2.0 * PI * freq * dt) * 0.75 + sin(2.0 * PI * freq * 2.0 * dt) * 0.18) * env * atk
            }
            out[i] = toShort(sig * 0.56)
        }
        return out
    }

    /** Delicate crystalline ice-skating shimmer. */
    private fun synthSkate(): ShortArray {
        val n = samplesFor(180)
        val out = ShortArray(n)
        val rng = Random(99)
        var lp = 0.0
        var hp = 0.0
        var ph = 0.0
        for (i in 0 until n) {
            val u = i.toDouble() / n
            val env = sin(u * PI) * exp(-u * 1.4)
            val white = rng.nextDouble(-1.0, 1.0)
            lp = lp * 0.5 + white * 0.5
            hp = white - lp
            val freq = 1280.0 + 620.0 * u
            ph += 2.0 * PI * freq / SAMPLE_RATE
            out[i] = toShort((hp * 0.26 + sin(ph) * 0.24) * env * 0.65)
        }
        return out
    }

    /** Adorable descending double woodblock pip for shy privacy hide ("哎呀~"). */
    private fun synthShy(): ShortArray {
        val n = samplesFor(220)
        val out = ShortArray(n)
        val notes = listOf(0.00 to 660.0, 0.085 to 520.0)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            var sig = 0.0
            for ((start, freq) in notes) {
                val dt = t - start
                if (dt < 0.0) continue
                val atk = (dt / 0.006).coerceAtMost(1.0)
                val env = exp(-dt * 28.0)
                val bend = freq * (1.0 - 0.08 * (dt * 10.0).coerceAtMost(1.0))
                sig += (sin(2.0 * PI * bend * dt) * 0.72 + sin(2.0 * PI * bend * 2.0 * dt) * 0.16) * env * atk
            }
            out[i] = toShort(sig * 0.62)
        }
        return out
    }

    /** Crisp cheerful sparkle pop when equipping a 3D accessory! */
    private fun synthEquip(): ShortArray {
        val n = samplesFor(250)
        val out = ShortArray(n)
        val notes = listOf(0.00 to 659.25, 0.065 to 987.77, 0.12 to 1318.51)
        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            var sig = 0.0
            for ((start, freq) in notes) {
                val dt = t - start
                if (dt < 0.0) continue
                val atk = (dt / 0.006).coerceAtMost(1.0)
                val env = exp(-dt * 18.0)
                sig += (sin(2.0 * PI * freq * dt) * 0.72 + sin(2.0 * PI * freq * 2.0 * dt) * 0.20) * env * atk
            }
            out[i] = toShort(sig * 0.50)
        }
        return out
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2) // byte rate
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) body.putShort(s)
        FileOutputStream(file).use { fos ->
            fos.write(header.array())
            fos.write(body.array())
        }
    }
}
