package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import java.io.File

class VoiceNoteHelper(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMillis: Long = 0L
    private var player: MediaPlayer? = null

    fun startRecording(): Boolean {
        return try {
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            outputFile = file
            startTimeMillis = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0.05f, 1f)
        } catch (_: Exception) {
            0.1f
        }
    }

    fun stopRecording(): Pair<Uri, Long>? {
        return try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            val file = outputFile ?: return null
            val dur = (System.currentTimeMillis() - startTimeMillis).coerceAtLeast(500L)
            Uri.fromFile(file) to dur
        } catch (_: Exception) {
            recorder?.release()
            recorder = null
            null
        }
    }

    fun playUrl(url: String, onComplete: () -> Unit) {
        stopPlayback()
        try {
            player = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { onComplete() }
                setOnErrorListener { _, _, _ -> onComplete(); true }
                prepareAsync()
            }
        } catch (_: Exception) {
            onComplete()
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {
        } finally {
            player = null
        }
    }
}
