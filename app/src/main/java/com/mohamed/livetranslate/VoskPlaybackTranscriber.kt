package com.mohamed.livetranslate

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

class VoskPlaybackTranscriber(
    private val projection: MediaProjection,
    private val model: Model,
    private val listener: Listener
) {
    interface Listener {
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onFatal(message: String)
    }

    companion object {
        private const val SAMPLE_RATE = 16000
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    private var recognizer: Recognizer? = null

    fun start() {
        stop()
        running = true

        thread = Thread {
            val playConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)

            val ar = try {
                AudioRecord.Builder()
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(playConfig)
                    .build()
            } catch (e: Throwable) {
                running = false
                mainHandler.post { listener.onFatal("تعذّر تهيئة التقاط صوت الفيديو الداخلي.") }
                return@Thread
            }

            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                try { ar.release() } catch (_: Throwable) {}
                running = false
                mainHandler.post { listener.onFatal("التقاط الصوت الداخلي غير مدعوم هنا — جرب وضع ميكروفون الهاتف.") }
                return@Thread
            }

            val rec = try {
                Recognizer(model, SAMPLE_RATE.toFloat())
            } catch (e: Throwable) {
                try { ar.release() } catch (_: Throwable) {}
                running = false
                mainHandler.post { listener.onFatal("تعذّر تشغيل محرك التعرف الصوتي على الجهاز.") }
                return@Thread
            }

            audioRecordRefSet(ar)
            recognizerRefSet(rec)

            try {
                ar.startRecording()
            } catch (e: Throwable) {
                running = false
                try { ar.release() } catch (_: Throwable) {}
                try { rec.close() } catch (_: Throwable) {}
                mainHandler.post { listener.onFatal("النظام رفض بدء التقاط الصوت — أعد منح إذن تسجيل الشاشة.") }
                return@Thread
            }

            val buf = ByteArray(4096)
            var lastPartialAt = 0L
            while (running) {
                val n = try {
                    ar.read(buf, 0, buf.size)
                } catch (_: Throwable) {
                    -1
                }
                if (!running) break
                if (n <= 0) {
                    Thread.sleep(10)
                    continue
                }
                try {
                    val ended = rec.acceptWaveForm(buf, n)
                    if (ended) {
                        val text = extractJsonField(rec.getResult(), "text")
                        if (text.isNotBlank()) {
                            mainHandler.post { if (running) listener.onFinal(text) }
                        }
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastPartialAt >= 380L) {
                            lastPartialAt = now
                            val p = extractJsonField(rec.getPartialResult(), "partial")
                            if (p.isNotBlank()) {
                                mainHandler.post { if (running) listener.onPartial(p) }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    if (running) {
                        Thread.sleep(50)
                    }
                }
            }

            try { ar.stop() } catch (_: Throwable) {}
            try { ar.release() } catch (_: Throwable) {}
            try { rec.close() } catch (_: Throwable) {}
        }.apply {
            name = "VoskPlaybackThread"
            start()
        }
    }

    private fun extractJsonField(json: String, key: String): String {
        return try {
            JSONObject(json).optString(key, "").trim()
        } catch (_: Throwable) {
            ""
        }
    }

    @Synchronized
    private fun audioRecordRefSet(ar: AudioRecord) {
        record = ar
    }

    @Synchronized
    private fun recognizerRefSet(r: Recognizer) {
        recognizer = r
    }

    fun stop() {
        running = false
        try { thread?.interrupt() } catch (_: Throwable) {}
        thread = null
        val r = record
        record = null
        if (r != null) {
            try { r.stop() } catch (_: Throwable) {}
            try { r.release() } catch (_: Throwable) {}
        }
        val rec = recognizer
        recognizer = null
        if (rec != null) {
            try { rec.close() } catch (_: Throwable) {}
        }
    }
}
