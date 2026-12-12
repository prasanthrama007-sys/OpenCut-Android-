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

private fun JSONObject.f(name: String, def: Float) = optDouble(name, def.toDouble()).toFloat()

/**
 * A text, caption or sticker layer. Position is in normalized device coordinates:
 * x -1..1 (left..right), y -1..1 (bottom..top). Times are relative to the start of the clip on the timeline.
 */
data class TextItem(
    val id: String = newId(),
    val text: String = "Text",
    val color: Int = 0xFFFFFFFF.toInt(),
    val size: Float = 0.06f,
    val x: Float = 0f,
    val y: Float = 0f,
    val bold: Boolean = true,
    val background: Boolean = false,
    val startMs: Long = 0,
    val endMs: Long = -1,
    val font: String = "default",
    val outline: Boolean = false,
    val shadow: Boolean = false,
    val anim: String = "none",
    val kind: String = "text",
    /** Runtime only: how much of a timeline layer has already played before / remains after this piece. */
    val leadMs: Long = 0,
    val tailMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("kind", kind)
        .put("id", id).put("text", text).put("color", color).put("size", size.toDouble())
        .put("x", x.toDouble()).put("y", y.toDouble()).put("bold", bold).put("background", background)
        .put("startMs", startMs).put("endMs", endMs).put("font", font).put("outline", outline)
        .put("shadow", shadow).put("anim", anim)

    companion object {
        fun fromJson(o: JSONObject) = TextItem(
            id = o.optString("id", newId()),
            text = o.optString("text", ""),
            color = o.optInt("color", 0xFFFFFFFF.toInt()),
            size = o.f("size", 0.06f),
            x = o.f("x", 0f),
            y = o.f("y", 0f),
            bold = o.optBoolean("bold", true),
            background = o.optBoolean("background", false),
            startMs = o.optLong("startMs", 0),
            endMs = o.optLong("endMs", -1),
            font = o.optString("font", "default"),
            outline = o.optBoolean("outline", false),
            shadow = o.optBoolean("shadow", false),
            anim = o.optString("anim", "none"),
            kind = o.optString("kind", "text"),
        )
    }
}

/** Picture-in-picture layer (photo or video) drawn over a clip. */
data class OverlayItem(
    val id: String = newId(),
    val uri: String,
    val type: ClipType,
    val srcW: Int = 0,
    val srcH: Int = 0,
    val srcDurationMs: Long = 0,
    val x: Float = 0.45f,
    val y: Float = 0.45f,
    val scale: Float = 0.4f,
    val opacity: Float = 1f,
    val chroma: Boolean = false,
    val keyColor: Int = 0xFF00FF00.toInt(),
    val keyStrength: Float = 0.35f,
    val removeBg: Boolean = false,
    val startMs: Long = 0,
    val endMs: Long = -1,
    /** Runtime only: how much of a timeline layer has already played before this piece. */
    val leadMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("type", type.name).put("srcW", srcW).put("srcH", srcH)
        .put("srcDurationMs", srcDurationMs).put("x", x.toDouble()).put("y", y.toDouble())
        .put("scale", scale.toDouble()).put("opacity", opacity.toDouble()).put("chroma", chroma)
        .put("keyColor", keyColor).put("keyStrength", keyStrength.toDouble()).put("removeBg", removeBg)
        .put("startMs", startMs).put("endMs", endMs)

    companion object {
        fun fromJson(o: JSONObject) = OverlayItem(
            id = o.optString("id", newId()),
            uri = o.getString("uri"),
            type = runCatching { ClipType.valueOf(o.optString("type")) }.getOrDefault(ClipType.IMAGE),
            srcW = o.optInt("srcW", 0),
            srcH = o.optInt("srcH", 0),
            srcDurationMs = o.optLong("srcDurationMs", 0),
            x = o.f("x", 0.45f),
            y = o.f("y", 0.45f),
            scale = o.f("scale", 0.4f),
            opacity = o.f("opacity", 1f),
            chroma = o.optBoolean("chroma", false),
            keyColor = o.optInt("keyColor", 0xFF00FF00.toInt()),
            keyStrength = o.f("keyStrength", 0.35f),
            removeBg = o.optBoolean("removeBg", false),
            startMs = o.optLong("startMs", 0),
            endMs = o.optLong("endMs", -1),
        )
    }
}

/** A part of a clip played at one constant speed (speed curves are split into several). */
data class Segment(val trimStartMs: Long, val trimEndMs: Long, val speed: Float) {
    val mediaMs: Long get() = trimEndMs - trimStartMs
    val durationMs: Long get() = (mediaMs / speed).toLong()
}

object SpeedCurves {
    val presets = listOf(
        "none" to "Normal",
        "montage" to "Montage",
        "hero" to "Hero",
        "bullet" to "Bullet",
        "jumpcut" to "Jump cut",
        "flashin" to "Flash in",
        "flashout" to "Flash out",
        "rampup" to "Ramp up",
        "rampdown" to "Ramp down",
    )

    fun factors(id: String): FloatArray? = when (id) {
        "montage" -> floatArrayOf(1f, 1.5f, 3f, 3f, 1.5f, 0.6f, 0.6f, 1f)
        "hero" -> floatArrayOf(2f, 2f, 1f, 0.3f, 0.3f, 1f, 2f, 2f)
        "bullet" -> floatArrayOf(1.5f, 1.5f, 0.4f, 0.25f, 0.25f, 0.4f, 1.5f, 1.5f)
        "jumpcut" -> floatArrayOf(3f, 3f, 0.5f, 3f, 3f, 0.5f, 3f, 3f)
        "flashin" -> floatArrayOf(3f, 2.5f, 2f, 1.5f, 1f, 1f, 1f, 1f)
        "flashout" -> floatArrayOf(1f, 1f, 1f, 1f, 1.5f, 2f, 2.5f, 3f)
        "rampup" -> floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f)
        "rampdown" -> floatArrayOf(3f, 2.5f, 2f, 1.5f, 1.25f, 1f, 0.75f, 0.5f)
        else -> null
    }
}

data class Clip(
    val id: String = newId(),
    val uri: String,
    val type: ClipType,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0,
    val trimEndMs: Long,
    val srcW: Int = 0,
    val srcH: Int = 0,
    val speed: Float = 1f,
    val speedCurve: String = "none",
    val volume: Float = 1f,
    val muted: Boolean = false,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val fill: Boolean = false,
    val filter: String = "none",
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val effect: String = "none",
    val effectAmount: Float = 0.6f,
    val transitionIn: String = "none",
    val transitionMs: Long = 500,
    val animIn: String = "none",
    val animOut: String = "none",
    val animMs: Long = 500,
    val motion: String = "none",
    val motionAmount: Float = 0.15f,
    val reversed: Boolean = false,
    val chroma: Boolean = false,
    val keyColor: Int = 0xFF00FF00.toInt(),
    val keyStrength: Float = 0.18f,
    val keySoft: Float = 0.1f,
    val keyBg: Int = 0xFF000000.toInt(),
    val texts: List<TextItem> = emptyList(),
    val overlays: List<OverlayItem> = emptyList(),
) {
    /** Length of the used part of the source media. */
    val mediaDurationMs: Long get() = trimEndMs - trimStartMs

    fun segments(): List<Segment> {
        if (type == ClipType.IMAGE) return listOf(Segment(trimStartMs, trimEndMs, 1f))
        val f = SpeedCurves.factors(speedCurve)
        if (f == null || mediaDurationMs < f.size * 150L) return listOf(Segment(trimStartMs, trimEndMs, speed))
        val n = f.size
        val step = mediaDurationMs / n
        return (0 until n).map { i ->
            val s = trimStartMs + step * i
            val e = if (i == n - 1) trimEndMs else s + step
            Segment(s, e, (speed * f[i]).coerceIn(0.2f, 6f))
        }
    }

    /** Length on the timeline (after speed / speed curve). */
    val durationMs: Long get() = segments().sumOf { it.durationMs }

    /** Media position (absolute in the source file) for a time measured from the clip start on the timeline. */
    fun mediaAt(localMs: Long): Long {
        var t = 0L
        for (s in segments()) {
            if (localMs < t + s.durationMs) return s.trimStartMs + ((localMs - t).coerceAtLeast(0) * s.speed).toLong()
            t += s.durationMs
        }
        return trimEndMs
    }

    /** Timeline time inside the clip for an offset into the trimmed media. */
    fun timelineAt(mediaOffsetMs: Long): Long {
        val media = trimStartMs + mediaOffsetMs
        var t = 0L
        for (s in segments()) {
            if (media < s.trimEndMs) return t + ((media - s.trimStartMs).coerceAtLeast(0) / s.speed).toLong()
            t += s.durationMs
        }
        return t
    }

    val hasVisualEffects: Boolean
        get() = filter != "none" || brightness != 0f || contrast != 0f || saturation != 0f ||
            rotation != 0 || flipH || flipV || effect != "none" || chroma

    /** Changes when the effects shown in the live preview change. */
    val effectsKey: String
        get() = if (!hasVisualEffects) "" else
            "$filter|$brightness|$contrast|$saturation|$rotation|$flipH|$flipV|$effect|$effectAmount|$chroma|$keyColor|$keyStrength|$keySoft|$keyBg"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("type", type.name)
        .put("sourceDurationMs", sourceDurationMs).put("trimStartMs", trimStartMs).put("trimEndMs", trimEndMs)
        .put("srcW", srcW).put("srcH", srcH)
        .put("speed", speed.toDouble()).put("speedCurve", speedCurve)
        .put("volume", volume.toDouble()).put("muted", muted)
        .put("fadeInMs", fadeInMs).put("fadeOutMs", fadeOutMs)
        .put("rotation", rotation).put("flipH", flipH).put("flipV", flipV).put("fill", fill)
        .put("filter", filter).put("brightness", brightness.toDouble()).put("contrast", contrast.toDouble())
        .put("saturation", saturation.toDouble())
        .put("effect", effect).put("effectAmount", effectAmount.toDouble())
        .put("transitionIn", transitionIn).put("transitionMs", transitionMs)
        .put("animIn", animIn).put("animOut", animOut).put("animMs", animMs)
        .put("motion", motion).put("motionAmount", motionAmount.toDouble())
        .put("reversed", reversed)
        .put("chroma", chroma).put("keyColor", keyColor).put("keyStrength", keyStrength.toDouble())
        .put("keySoft", keySoft.toDouble()).put("keyBg", keyBg)
        .put("texts", JSONArray().apply { texts.forEach { put(it.toJson()) } })
        .put("overlays", JSONArray().apply { overlays.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Clip {
            val textsArr = o.optJSONArray("texts") ?: JSONArray()
            val ovArr = o.optJSONArray("overlays") ?: JSONArray()
            return Clip(
                id = o.optString("id", newId()),
                uri = o.getString("uri"),
                type = runCatching { ClipType.valueOf(o.optString("type")) }.getOrDefault(ClipType.VIDEO),
                sourceDurationMs = o.optLong("sourceDurationMs", 0),
                trimStartMs = o.optLong("trimStartMs", 0),
                trimEndMs = o.optLong("trimEndMs", 0),
                srcW = o.optInt("srcW", 0),
                srcH = o.optInt("srcH", 0),
                speed = o.f("speed", 1f),
                speedCurve = o.optString("speedCurve", "none"),
                volume = o.f("volume", 1f),
                muted = o.optBoolean("muted", false),
                fadeInMs = o.optLong("fadeInMs", 0),
                fadeOutMs = o.optLong("fadeOutMs", 0),
                rotation = o.optInt("rotation", 0),
                flipH = o.optBoolean("flipH", false),
                flipV = o.optBoolean("flipV", false),
                fill = o.optBoolean("fill", false),
                filter = o.optString("filter", "none"),
                brightness = o.f("brightness", 0f),
                contrast = o.f("contrast", 0f),
                saturation = o.f("saturation", 0f),
                effect = o.optString("effect", "none"),
                effectAmount = o.f("effectAmount", 0.6f),
                transitionIn = o.optString("transitionIn", "none"),
                transitionMs = o.optLong("transitionMs", 500),
                animIn = o.optString("animIn", "none"),
                animOut = o.optString("animOut", "none"),
                animMs = o.optLong("animMs", 500),
                motion = o.optString("motion", "none"),
                motionAmount = o.f("motionAmount", 0.15f),
                reversed = o.optBoolean("reversed", false),
                chroma = o.optBoolean("chroma", false),
                keyColor = o.optInt("keyColor", 0xFF00FF00.toInt()),
                keyStrength = o.f("keyStrength", 0.18f),
                keySoft = o.f("keySoft", 0.1f),
                keyBg = o.optInt("keyBg", 0xFF000000.toInt()),
                texts = (0 until textsArr.length()).map { TextItem.fromJson(textsArr.getJSONObject(it)) },
                overlays = (0 until ovArr.length()).map { OverlayItem.fromJson(ovArr.getJSONObject(it)) },
            )
        }
    }
}

/** An audio layer: music, voice-over, sound effect or audio extracted from a clip. */
data class AudioTrack(
    val id: String = newId(),
    val uri: String,
    val name: String,
    val kind: String = "music",
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0,
    val trimEndMs: Long = sourceDurationMs,
    val startAtMs: Long = 0,
    val volume: Float = 0.8f,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
    val loop: Boolean = false,
    val beats: List<Long> = emptyList(),
) {
    val lengthMs: Long get() = (trimEndMs - trimStartMs).coerceAtLeast(1)

    /** Timeline end, given the project length. */
    fun endOnTimeline(projectMs: Long): Long =
        if (loop) projectMs else minOf(startAtMs + lengthMs, projectMs)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("name", name).put("kind", kind)
        .put("sourceDurationMs", sourceDurationMs).put("trimStartMs", trimStartMs).put("trimEndMs", trimEndMs)
        .put("startAtMs", startAtMs).put("volume", volume.toDouble())
        .put("fadeInMs", fadeInMs).put("fadeOutMs", fadeOutMs).put("loop", loop)
        .put("beats", JSONArray().apply { beats.forEach { put(it) } })

    companion object {
        fun fromJson(o: JSONObject): AudioTrack {
            val src = o.optLong("sourceDurationMs", o.optLong("durationMs", 0))
            val b = o.optJSONArray("beats") ?: JSONArray()
            return AudioTrack(
                id = o.optString("id", newId()),
                uri = o.getString("uri"),
                name = o.optString("name", "Audio"),
                kind = o.optString("kind", "music"),
                sourceDurationMs = src,
                trimStartMs = o.optLong("trimStartMs", 0),
                trimEndMs = o.optLong("trimEndMs", src),
                startAtMs = o.optLong("startAtMs", 0),
                volume = o.f("volume", 0.8f),
                fadeInMs = o.optLong("fadeInMs", 0),
                fadeOutMs = o.optLong("fadeOutMs", 0),
                loop = o.optBoolean("loop", false),
                beats = (0 until b.length()).map { b.getLong(it) },
            )
        }
    }
}

/** Where a timeline position falls: clip index, time inside the clip, absolute media position. */
data class ClipPos(val index: Int, val localMs: Long, val mediaMs: Long)

data class Project(
    val id: String = newId(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val aspect: Aspect = Aspect.R9_16,
    val background: String = "black",
    val blur: Float = 0.5f,
    val clips: List<Clip> = emptyList(),
    val audio: List<AudioTrack> = emptyList(),
    /** Free text / sticker / caption layers on the timeline (times are absolute). */
    val texts: List<TextItem> = emptyList(),
    /** Free picture-in-picture layers on the timeline (times are absolute). */
    val overlays: List<OverlayItem> = emptyList(),
) {
    val durationMs: Long get() = clips.sumOf { it.durationMs }

    /** Moves any layers still attached to clips onto the timeline as free layers. */
    fun liftLayers(): Project {
        if (clips.none { it.texts.isNotEmpty() || it.overlays.isNotEmpty() }) return this
        val t = ArrayList(texts)
        val o = ArrayList(overlays)
        var start = 0L
        val newClips = clips.map { c ->
            val d = c.durationMs
            c.texts.forEach { x ->
                val end = if (x.endMs < 0) d else minOf(x.endMs, d)
                t.add(x.copy(startMs = start + x.startMs.coerceAtLeast(0), endMs = start + end))
            }
            c.overlays.forEach { x ->
                val end = if (x.endMs < 0) d else minOf(x.endMs, d)
                o.add(x.copy(startMs = start + x.startMs.coerceAtLeast(0), endMs = start + end))
            }
            start += d
            c.copy(texts = emptyList(), overlays = emptyList())
        }
        return copy(clips = newClips, texts = t, overlays = o)
    }

    /** Splits free layers into per-clip pieces (clip-relative times) for rendering. */
    fun withLayersInClips(): Project {
        if (texts.isEmpty() && overlays.isEmpty()) return this
        var start = 0L
        val newClips = clips.map { c ->
            val s0 = start
            val e0 = start + c.durationMs
            start = e0
            val tp = texts.mapNotNull { x ->
                val end = if (x.endMs < 0) Long.MAX_VALUE else x.endMs
                if (end <= s0 || x.startMs >= e0) null else x.copy(
                    startMs = maxOf(x.startMs, s0) - s0,
                    endMs = minOf(end, e0) - s0,
                    leadMs = maxOf(0L, s0 - x.startMs),
                    tailMs = if (end == Long.MAX_VALUE) 0 else maxOf(0L, end - e0),
                )
            }
            val op = overlays.mapNotNull { x ->
                val end = if (x.endMs < 0) Long.MAX_VALUE else x.endMs
                if (end <= s0 || x.startMs >= e0) null else x.copy(
                    startMs = maxOf(x.startMs, s0) - s0,
                    endMs = minOf(end, e0) - s0,
                    leadMs = maxOf(0L, s0 - x.startMs),
                )
            }
            c.copy(texts = c.texts + tp, overlays = c.overlays + op)
        }
        return copy(clips = newClips, texts = emptyList(), overlays = emptyList())
    }

    fun clipStartMs(index: Int): Long {
        var t = 0L
        for (i in 0 until index.coerceAtMost(clips.size)) t += clips[i].durationMs
        return t
    }

    fun locate(globalMs: Long): ClipPos? {
        var start = 0L
        clips.forEachIndexed { i, c ->
            val d = c.durationMs
            if (globalMs < start + d) {
                val local = (globalMs - start).coerceAtLeast(0)
                return ClipPos(i, local, c.mediaAt(local))
            }
            start += d
        }
        return null
    }

    fun toJson(): JSONObject = JSONObject()
        .put("version", 3)
        .put("id", id).put("name", name).put("createdAt", createdAt).put("updatedAt", updatedAt)
        .put("aspect", aspect.name).put("background", background).put("blur", blur.toDouble())
        .put("clips", JSONArray().apply { clips.forEach { put(it.toJson()) } })
        .put("audio", JSONArray().apply { audio.forEach { put(it.toJson()) } })
        .put("texts", JSONArray().apply { texts.forEach { put(it.toJson()) } })
        .put("overlays", JSONArray().apply { overlays.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Project {
            val arr = o.optJSONArray("clips") ?: JSONArray()
            val audio = ArrayList<AudioTrack>()
            o.optJSONArray("audio")?.let { a -> for (i in 0 until a.length()) audio.add(AudioTrack.fromJson(a.getJSONObject(i))) }
            // Version 1 stored one looping music track.
            o.optJSONObject("music")?.let { m ->
                val src = m.optLong("durationMs", 0)
                audio.add(
                    AudioTrack(
                        uri = m.getString("uri"),
                        name = m.optString("name", "Music"),
                        sourceDurationMs = src,
                        trimEndMs = src,
                        volume = m.f("volume", 0.8f),
                        loop = true,
                    )
                )
            }
            return Project(
                id = o.getString("id"),
                name = o.optString("name", "Project"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                aspect = runCatching { Aspect.valueOf(o.optString("aspect")) }.getOrDefault(Aspect.R9_16),
                background = o.optString("background", "black"),
                blur = o.f("blur", 0.5f),
                clips = (0 until arr.length()).map { Clip.fromJson(arr.getJSONObject(it)) },
                audio = audio,
                texts = o.optJSONArray("texts")?.let { a -> (0 until a.length()).map { TextItem.fromJson(a.getJSONObject(it)) } } ?: emptyList(),
                overlays = o.optJSONArray("overlays")?.let { a -> (0 until a.length()).map { OverlayItem.fromJson(a.getJSONObject(it)) } } ?: emptyList(),
            ).liftLayers()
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
