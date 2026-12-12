package com.opencut.editor.media

import android.content.Context
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.TextItem
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Offline auto-captions with Vosk speech recognition. Models are downloaded once per language. */
object Captions {

    data class Lang(val code: String, val name: String, val model: String, val sizeMb: Int)

    val languages = listOf(
        Lang("en-us", "English (US)", "vosk-model-small-en-us-0.15", 40),
        Lang("en-in", "English (India)", "vosk-model-small-en-in-0.4", 36),
        Lang("hi", "Hindi", "vosk-model-small-hi-0.22", 42),
        Lang("te", "Telugu", "vosk-model-small-te-0.42", 58),
        Lang("gu", "Gujarati", "vosk-model-small-gu-0.42", 100),
        Lang("es", "Spanish", "vosk-model-small-es-0.42", 39),
        Lang("fr", "French", "vosk-model-small-fr-0.22", 41),
        Lang("de", "German", "vosk-model-small-de-0.15", 45),
        Lang("pt", "Portuguese", "vosk-model-small-pt-0.3", 31),
        Lang("ru", "Russian", "vosk-model-small-ru-0.22", 45),
    )

    private fun root(context: Context) = File(context.filesDir, "vosk").apply { mkdirs() }

    fun modelDir(context: Context, lang: Lang) = File(root(context), lang.model)

    fun isInstalled(context: Context, lang: Lang): Boolean = File(modelDir(context, lang), "conf").exists() ||
        File(modelDir(context, lang), "am").exists()

    /** Downloads and unzips a model. Blocking. */
    fun download(context: Context, lang: Lang, onProgress: (Int) -> Unit) {
        val zip = File(context.cacheDir, "${lang.model}.zip")
        val conn = URL("https://alphacephei.com/vosk/models/${lang.model}.zip").openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("Download failed (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: (lang.sizeMb * 1_000_000L)
            conn.inputStream.use { input ->
                FileOutputStream(zip).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = (done * 90 / total).toInt().coerceIn(0, 90)
                        if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val dest = root(context)
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val f = File(dest, e.name)
                if (!f.canonicalPath.startsWith(dest.canonicalPath)) continue
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs()
                    FileOutputStream(f).use { zin.copyTo(it) }
                }
            }
        }
        zip.delete()
        onProgress(100)
        if (!isInstalled(context, lang)) throw IllegalStateException("The speech model could not be installed")
    }

    private data class Word(val word: String, val start: Double, val end: Double)

    private fun parseWords(json: String, into: MutableList<Word>) {
        val o = JSONObject(json)
        val arr = o.optJSONArray("result") ?: return
        for (i in 0 until arr.length()) {
            val w = arr.getJSONObject(i)
            into.add(Word(w.optString("word"), w.optDouble("start"), w.optDouble("end")))
        }
    }

    /**
     * Transcribes one clip and returns caption text layers timed to the clip's timeline. Blocking.
     */
    fun transcribe(context: Context, lang: Lang, clip: Clip, style: TextItem, onProgress: (Int) -> Unit): List<TextItem> {
        if (clip.type != ClipType.VIDEO) return emptyList()
        val model = Model(modelDir(context, lang).absolutePath)
        val rec = Recognizer(model, 16000f)
        rec.setWords(true)
        val words = ArrayList<Word>()
        val total = clip.mediaDurationMs.coerceAtLeast(1)
        var fed = 0L
        try {
            AudioDecoder.decode(context, clip.uri, clip.trimStartMs, clip.trimEndMs, 16000, { chunk, _ ->
                val bytes = ByteArray(chunk.size * 2)
                for (i in chunk.indices) {
                    val v = chunk[i].toInt()
                    bytes[i * 2] = (v and 0xFF).toByte()
                    bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
                }
                if (rec.acceptWaveForm(bytes, bytes.size)) parseWords(rec.result, words)
                fed += chunk.size * 1000L / 16000
                onProgress((fed * 100 / total).toInt().coerceIn(0, 99))
            })
            parseWords(rec.finalResult, words)
        } finally {
            rec.close()
            model.close()
        }
        // Group words into short caption lines.
        val out = ArrayList<TextItem>()
        var i = 0
        while (i < words.size) {
            val first = words[i]
            val line = StringBuilder(first.word)
            var end = first.end
            var j = i + 1
            while (j < words.size) {
                val w = words[j]
                if (j - i >= 5 || w.start - end > 0.7 || w.end - first.start > 2.8) break
                line.append(' ').append(w.word)
                end = w.end
                j++
            }
            val startMs = clip.timelineAt((first.start * 1000).toLong())
            val endMs = clip.timelineAt((end * 1000).toLong() + 150)
            out.add(style.copy(id = com.opencut.editor.model.newId(), text = line.toString(), startMs = startMs, endMs = endMs.coerceAtLeast(startMs + 300)))
            i = j
        }
        return out
    }
}
