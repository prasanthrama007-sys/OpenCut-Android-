package com.opencut.editor.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class ClipType { VIDEO, IMAGE }

/** Canvas / output aspect ratio. */
enum class Aspect(val label: String, val w: Int, val h: Int) {
    R9_16("9:16", 9, 16),
    R16_9("16:9", 16, 9),
    R1_1("1:1", 1, 1),
    R4_5("4:5", 4, 5),
    R3_4("3:4", 3, 4),
    R4_3("4:3", 4, 3),
    R21_9("21:9", 21, 9);

    /** Output size in pixels for the given short side (e.g. 1080 for 1080p). Always even. */
    fun outputSize(shortSide: Int): Pair<Int, Int> {
        var width: Int
        var height: Int
        if (w <= h) {
            width = shortSide
            height = shortSide * h / w
        } else {
            height = shortSide
            width = shortSide * w / h
        }
        val longSide = maxOf(width, height)
        if (longSide > 3840) {
            val scale = 3840f / longSide
            width = (width * scale).toInt()
            height = (height * scale).toInt()
        }
        return Pair(width and 1.inv(), height and 1.inv())
    }
}

/** A text or sticker layer. Position is in normalized device coordinates: x -1..1 (left..right), y -1..1 (bottom..top). */
data class TextItem(
    val id: String = newId(),
    val text: String = "Text",
    val color: Int = 0xFFFFFFFF.toInt(),
    val size: Float = 0.06f,
    val x: Float = 0f,
    val y: Float = 0f,
    val bold: Boolean = true,
    val background: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("text", text)
        .put("color", color)
        .put("size", size.toDouble())
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("bold", bold)
        .put("background", background)

    companion object {
        fun fromJson(o: JSONObject) = TextItem(
            id = o.optString("id", newId()),
            text = o.optString("text", ""),
            color = o.optInt("color", 0xFFFFFFFF.toInt()),
            size = o.optDouble("size", 0.06).toFloat(),
            x = o.optDouble("x", 0.0).toFloat(),
            y = o.optDouble("y", 0.0).toFloat(),
            bold = o.optBoolean("bold", true),
            background = o.optBoolean("background", false),
        )
    }
}

data class Clip(
    val id: String = newId(),
    val uri: String,
    val type: ClipType,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0,
    val trimEndMs: Long,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val fill: Boolean = false,
    val filter: String = "none",
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val texts: List<TextItem> = emptyList(),
) {
    /** Length of the used part of the source media. */
    val mediaDurationMs: Long get() = trimEndMs - trimStartMs

    /** Length on the timeline (after speed). */
    val durationMs: Long
        get() = if (type == ClipType.IMAGE) mediaDurationMs else (mediaDurationMs / speed).toLong()

    val effectiveSpeed: Float get() = if (type == ClipType.VIDEO) speed else 1f

    val hasVisualEffects: Boolean
        get() = filter != "none" || brightness != 0f || contrast != 0f || saturation != 0f ||
            rotation != 0 || flipH || flipV

    val effectsKey: String
        get() = if (!hasVisualEffects) "" else "$filter|$brightness|$contrast|$saturation|$rotation|$flipH|$flipV"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("uri", uri)
        .put("type", type.name)
        .put("sourceDurationMs", sourceDurationMs)
        .put("trimStartMs", trimStartMs)
        .put("trimEndMs", trimEndMs)
        .put("speed", speed.toDouble())
        .put("volume", volume.toDouble())
        .put("muted", muted)
        .put("rotation", rotation)
        .put("flipH", flipH)
        .put("flipV", flipV)
        .put("fill", fill)
        .put("filter", filter)
        .put("brightness", brightness.toDouble())
        .put("contrast", contrast.toDouble())
        .put("saturation", saturation.toDouble())
        .put("texts", JSONArray().apply { texts.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Clip {
            val textsArr = o.optJSONArray("texts") ?: JSONArray()
            return Clip(
                id = o.optString("id", newId()),
                uri = o.getString("uri"),
                type = runCatching { ClipType.valueOf(o.optString("type")) }.getOrDefault(ClipType.VIDEO),
                sourceDurationMs = o.optLong("sourceDurationMs", 0),
                trimStartMs = o.optLong("trimStartMs", 0),
                trimEndMs = o.optLong("trimEndMs", 0),
                speed = o.optDouble("speed", 1.0).toFloat(),
                volume = o.optDouble("volume", 1.0).toFloat(),
                muted = o.optBoolean("muted", false),
                rotation = o.optInt("rotation", 0),
                flipH = o.optBoolean("flipH", false),
                flipV = o.optBoolean("flipV", false),
                fill = o.optBoolean("fill", false),
                filter = o.optString("filter", "none"),
                brightness = o.optDouble("brightness", 0.0).toFloat(),
                contrast = o.optDouble("contrast", 0.0).toFloat(),
                saturation = o.optDouble("saturation", 0.0).toFloat(),
                texts = (0 until textsArr.length()).map { TextItem.fromJson(textsArr.getJSONObject(it)) },
            )
        }
    }
}

data class MusicTrack(
    val uri: String,
    val name: String,
    val durationMs: Long,
    val volume: Float = 0.8f,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("uri", uri).put("name", name).put("durationMs", durationMs).put("volume", volume.toDouble())

    companion object {
        fun fromJson(o: JSONObject) = MusicTrack(
            uri = o.getString("uri"),
            name = o.optString("name", "Music"),
            durationMs = o.optLong("durationMs", 0),
            volume = o.optDouble("volume", 0.8).toFloat(),
        )
    }
}

data class Project(
    val id: String = newId(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val aspect: Aspect = Aspect.R9_16,
    val clips: List<Clip> = emptyList(),
    val music: MusicTrack? = null,
) {
    val durationMs: Long get() = clips.sumOf { it.durationMs }

    fun clipStartMs(index: Int): Long {
        var t = 0L
        for (i in 0 until index.coerceAtMost(clips.size)) t += clips[i].durationMs
        return t
    }

    /** Returns (clip index, media offset from trimStart in ms) for a timeline position, or null if past the end. */
    fun locate(globalMs: Long): Pair<Int, Long>? {
        var start = 0L
        clips.forEachIndexed { i, c ->
            val d = c.durationMs
            if (globalMs < start + d) {
                val local = ((globalMs - start).coerceAtLeast(0) * c.effectiveSpeed).toLong()
                return Pair(i, local)
            }
            start += d
        }
        return null
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)
        .put("aspect", aspect.name)
        .put("clips", JSONArray().apply { clips.forEach { put(it.toJson()) } })
        .apply { music?.let { put("music", it.toJson()) } }

    companion object {
        fun fromJson(o: JSONObject): Project {
            val arr = o.optJSONArray("clips") ?: JSONArray()
            return Project(
                id = o.getString("id"),
                name = o.optString("name", "Project"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                aspect = runCatching { Aspect.valueOf(o.optString("aspect")) }.getOrDefault(Aspect.R9_16),
                clips = (0 until arr.length()).map { Clip.fromJson(arr.getJSONObject(it)) },
                music = o.optJSONObject("music")?.let { MusicTrack.fromJson(it) },
            )
        }
    }
}

class ProjectRepository(context: Context) {
    private val dir = File(context.filesDir, "projects").apply { mkdirs() }

    fun list(): List<Project> {
        val files = dir.listFiles { f: File -> f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { f -> runCatching { Project.fromJson(JSONObject(f.readText())) }.getOrNull() }
            .sortedByDescending { it.updatedAt }
    }

    fun load(id: String): Project? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return runCatching { Project.fromJson(JSONObject(f.readText())) }.getOrNull()
    }

    @Synchronized
    fun save(p: Project) {
        val tmp = File(dir, "${p.id}.json.tmp")
        tmp.writeText(p.toJson().toString())
        tmp.renameTo(File(dir, "${p.id}.json"))
    }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }
}
