package com.mohamed.livetranslate

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vosk.Model
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object VoskModelManager {
    data class Spec(val folder: String, val url: String)

    private val specs = mapOf(
        "en" to Spec("vosk-model-small-en-us-0.15", "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"),
        "es" to Spec("vosk-model-small-es-0.42", "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"),
        "fr" to Spec("vosk-model-small-fr-0.22", "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip"),
        "de" to Spec("vosk-model-small-de-0.15", "https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip"),
        "it" to Spec("vosk-model-small-it-0.22", "https://alphacephei.com/vosk/models/vosk-model-small-it-0.22.zip"),
        "pt" to Spec("vosk-model-small-pt-0.3", "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip"),
        "tr" to Spec("vosk-model-small-tr-0.3", "https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip")
    )

    private val mutex = Mutex()
    private var cachedModel: Model? = null
    private var cachedFolder: String? = null

    suspend fun ensureModel(
        context: Context,
        sourceCode: String,
        onProgress: (String) -> Unit
    ): Model = mutex.withLock {
        withContext(Dispatchers.IO) {
            val spec = specs[sourceCode.lowercase()] ?: specs["en"]!!
            val root = File(context.filesDir, "vosk_models").apply { mkdirs() }
            val targetDir = File(root, spec.folder)
            val marker = File(targetDir, ".ready")

            if (cachedModel != null && cachedFolder == spec.folder && marker.exists()) {
                return@withContext cachedModel!!
            }

            if (!marker.exists()) {
                onProgress("جاري تحميل حزمة الصوت لأول مرة (مرة واحدة فقط ~40MB)…")
                val zipTmp = File(root, spec.folder + ".downloading")
                downloadWithProgress(spec.url, zipTmp) { pct ->
                    onProgress("تحميل حزمة الصوت للغة ($sourceCode): $pct% — بعدها تشتغل بلا إنترنت للصوت")
                }

                onProgress("جاري فك ضغط حزمة الصوت على الهاتف…")
                val extractTmp = File(root, spec.folder + "_extracting")
                extractTmp.deleteRecursively()
                extractTmp.mkdirs()
                extractZip(zipTmp, spec.folder, extractTmp)
                targetDir.deleteRecursively()
                val finalReady = File(extractTmp, ".ready")
                finalReady.createNewFile()
                if (!extractTmp.renameTo(targetDir)) {
                    throw java.io.IOException("Failed to finalize model folder")
                }
                zipTmp.delete()
            }

            onProgress("تم تجهيز حزمة الصوت، جاري التحميل في الذاكرة…")
            try {
                cachedModel?.close()
            } catch (_: Throwable) {
            }
            val model = Model(targetDir.absolutePath)
            cachedModel = model
            cachedFolder = spec.folder
            model
        }
    }

    private fun downloadWithProgress(urlStr: String, dest: File, onProgress: (Int) -> Unit) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20000
                readTimeout = 60000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LiveTranslate-App/1.1")
            }
            conn.connect()
            if (conn.responseCode !in 200..299) {
                throw java.io.IOException("HTTP ${conn.responseCode}")
            }
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct && pct % 4 == 0) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                    out.fd.sync()
                }
            }
            onProgress(100)
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun extractZip(zipFile: File, folderName: String, outDir: File) {
        val prefix = "$folderName/"
        ZipInputStream(zipFile.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                var name = entry.name
                if (name.startsWith(prefix)) {
                    name = name.removePrefix(prefix)
                }
                if (name.isBlank()) {
                    zin.closeEntry()
                    continue
                }
                val outFile = File(outDir, name)
                val baseCanon = outDir.canonicalPath + File.separator
                if (!outFile.canonicalPath.startsWith(baseCanon)) {
                    zin.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        zin.copyTo(out, 32 * 1024)
                    }
                }
                zin.closeEntry()
            }
        }
    }
}
