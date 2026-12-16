package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object NexusSoundEffects {

    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastTypingPlayMs = 0L

    @Volatile
    private var activeRingtone: Ringtone? = null

    @Volatile
    private var activeVibrator: Vibrator? = null

    @Volatile
    private var ringbackThread: Thread? = null

    @Volatile
    private var ringbackActive = false

    fun playTypingClick(enabled: Boolean = true) {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (now - lastTypingPlayMs < 55L) return
        lastTypingPlayMs = now
        executor.execute {
            playSynthesizedPcm(buildTypingClickSamples(), sampleRate = 24000, volume = 0.28f)
        }
    }

    fun playSendSound(enabled: Boolean = true) {
        if (!enabled) return
        executor.execute {
            playSynthesizedPcm(buildSendPopSamples(), sampleRate = 24000, volume = 0.45f)
        }
    }

    fun playReceiveSound(enabled: Boolean = true) {
        if (!enabled) return
        executor.execute {
            playSynthesizedPcm(buildReceiveChimeSamples(), sampleRate = 24000, volume = 0.55f)
        }
    }

    fun playVoiceCue(isStart: Boolean, enabled: Boolean = true) {
        if (!enabled) return
        executor.execute {
            val freq = if (isStart) 780.0 else 560.0
            playSynthesizedPcm(buildToneSamples(freq, durationMs = 55, sampleRate = 24000), sampleRate = 24000, volume = 0.4f)
        }
    }

    fun playDtmfDigit(digit: Char, enabled: Boolean = true) {
        if (!enabled) return
        val toneType = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        executor.execute {
            try {
                val tg = ToneGenerator(AudioManager.STREAM_DTMF, 45)
                tg.startTone(toneType, 95)
                Thread.sleep(110)
                tg.release()
            } catch (_: Exception) {
            }
        }
    }

    fun startIncomingRingtone(context: Context, customUri: String = "") {
        stopAllCallAudio()
        try {
            val uri = customUri.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.isLooping = true
                }
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                ringtone.play()
                activeRingtone = ringtone
            }
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                activeVibrator = vibrator
                val pattern = longArrayOf(0, 500, 700, 500, 700)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
        }
    }

    fun startOutgoingRingback() {
        stopAllCallAudio()
        ringbackActive = true
        ringbackThread = Thread {
            while (ringbackActive) {
                try {
                    playSynthesizedPcm(
                        buildToneSamples(440.0, durationMs = 750, sampleRate = 16000, secondFreq = 480.0),
                        sampleRate = 16000,
                        volume = 0.25f,
                        usage = AudioAttributes.USAGE_VOICE_COMMUNICATION
                    )
                    for (step in 0 until 20) {
                        if (!ringbackActive) break
                        Thread.sleep(100)
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stopAllCallAudio() {
        ringbackActive = false
        try {
            ringbackThread?.interrupt()
        } catch (_: Exception) {
        }
        ringbackThread = null
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        }
        activeRingtone = null
        try {
            activeVibrator?.cancel()
        } catch (_: Exception) {
        }
        activeVibrator = null
    }

    private fun playSynthesizedPcm(
        samples: ShortArray,
        sampleRate: Int,
        volume: Float,
        usage: Int = AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
    ) {
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferBytes = maxOf(minBuf, samples.size * 2)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.setVolume(volume)
            track.write(samples, 0, samples.size)
            track.play()
            val waitMs = ((samples.size * 1000L) / sampleRate) + 15L
            Thread.sleep(waitMs)
        } catch (_: Exception) {
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildTypingClickSamples(): ShortArray {
        val sampleRate = 24000
        val count = (sampleRate * 0.018).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 240.0)
            val freq = 1150.0 - 450.0 * (i.toDouble() / count)
            val sig = sin(2.0 * PI * freq * t) * env
            out[i] = (sig * Short.MAX_VALUE * 0.7).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun buildSendPopSamples(): ShortArray {
        val sampleRate = 24000
        val count = (sampleRate * 0.095).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val freq = 520.0 + 480.0 * progress
            phase += 2.0 * PI * freq / sampleRate
            val env = sin(PI * progress) * exp(-progress * 1.4)
            val sig = sin(phase) * env
            out[i] = (sig * Short.MAX_VALUE * 0.8).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun buildReceiveChimeSamples(): ShortArray {
        val sampleRate = 24000
        val total = (sampleRate * 0.19).toInt()
        val half = total / 2
        val out = ShortArray(total)
        for (i in 0 until total) {
            val inSecond = i >= half
            val localIdx = if (inSecond) i - half else i
            val localLen = if (inSecond) total - half else half
            val t = localIdx.toDouble() / sampleRate
            val progress = localIdx.toDouble() / localLen
            val freq = if (inSecond) 987.77 else 659.25
            val env = sin(PI * minOf(1.0, progress * 3.0)) * exp(-t * 14.0)
            val sig = (sin(2.0 * PI * freq * t) + 0.3 * sin(4.0 * PI * freq * t)) * env
            out[i] = (sig * Short.MAX_VALUE * 0.65).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun buildToneSamples(
        freq: Double,
        durationMs: Int,
        sampleRate: Int,
        secondFreq: Double? = null
    ): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        val fadeSamples = minOf(count / 8, 240)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val fadeIn = if (i < fadeSamples) i.toDouble() / fadeSamples else 1.0
            val fadeOut = if (i > count - fadeSamples) (count - i).toDouble() / fadeSamples else 1.0
            val env = fadeIn * fadeOut
            val s1 = sin(2.0 * PI * freq * t)
            val s2 = if (secondFreq != null) sin(2.0 * PI * secondFreq * t) else 0.0
            val mix = if (secondFreq != null) (s1 + s2) * 0.5 else s1
            out[i] = (mix * env * Short.MAX_VALUE * 0.7).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
