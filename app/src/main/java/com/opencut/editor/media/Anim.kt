package com.opencut.editor.media

import com.opencut.editor.model.Clip
import com.opencut.editor.model.TextItem
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A per-frame transform shared by the live preview and the exporter, so both look the same.
 * scale: uniform zoom, tx/ty: translation in NDC (canvas spans -1..1), rot: degrees counter-clockwise,
 * dark / white: how much the frame is faded towards black / white (0..1).
 */
data class Xform(
    val scale: Float = 1f,
    val tx: Float = 0f,
    val ty: Float = 0f,
    val rot: Float = 0f,
    val dark: Float = 0f,
    val white: Float = 0f,
) {
    val isIdentity: Boolean
        get() = scale == 1f && tx == 0f && ty == 0f && rot == 0f && dark == 0f && white == 0f

    fun combine(o: Xform) = Xform(
        scale = scale * o.scale,
        tx = tx + o.tx,
        ty = ty + o.ty,
        rot = rot + o.rot,
        dark = max(dark, o.dark),
        white = max(white, o.white),
    )
}

data class Preset(val id: String, val name: String, val icon: String)

data class TextFrame(val text: String, val alpha: Float, val scale: Float, val dy: Float)

object Anim {

    val transitions = listOf(
        Preset("none", "None", "⊘"),
        Preset("fade", "Fade", "◐"),
        Preset("flash", "Flash", "⚪"),
        Preset("zoom", "Zoom", "🔍"),
        Preset("shrink", "Shrink", "⤡"),
        Preset("slideleft", "Push left", "⬅"),
        Preset("slideright", "Push right", "➡"),
        Preset("slideup", "Push up", "⬆"),
        Preset("slidedown", "Push down", "⬇"),
        Preset("spin", "Spin", "🌀"),
    )

    val animsIn = listOf(
        Preset("none", "None", "⊘"),
        Preset("fade", "Fade in", "◐"),
        Preset("zoomin", "Zoom in", "🔍"),
        Preset("zoomout", "Zoom out", "⤡"),
        Preset("slideleft", "From right", "⬅"),
        Preset("slideright", "From left", "➡"),
        Preset("slideup", "From bottom", "⬆"),
        Preset("slidedown", "From top", "⬇"),
        Preset("spin", "Spin in", "🌀"),
        Preset("bounce", "Bounce", "🏀"),
    )

    val animsOut = listOf(
        Preset("none", "None", "⊘"),
        Preset("fade", "Fade out", "◑"),
        Preset("zoomin", "Zoom in", "🔍"),
        Preset("zoomout", "Zoom out", "⤡"),
        Preset("slideleft", "To left", "⬅"),
        Preset("slideright", "To right", "➡"),
        Preset("slideup", "To top", "⬆"),
        Preset("slidedown", "To bottom", "⬇"),
        Preset("spin", "Spin out", "🌀"),
    )

    val motions = listOf(
        Preset("none", "None", "⊘"),
        Preset("kbin", "Ken Burns in", "🔎"),
        Preset("kbout", "Ken Burns out", "🔭"),
        Preset("panleft", "Pan left", "⬅"),
        Preset("panright", "Pan right", "➡"),
        Preset("panup", "Pan up", "⬆"),
        Preset("pandown", "Pan down", "⬇"),
        Preset("pulse", "Pulse", "💓"),
        Preset("sway", "Sway", "〰"),
        Preset("shake", "Shake", "📳"),
    )

    val textAnims = listOf(
        Preset("none", "None", "⊘"),
        Preset("fade", "Fade", "◐"),
        Preset("typewriter", "Typewriter", "⌨"),
        Preset("pop", "Pop", "💥"),
        Preset("rise", "Rise", "⬆"),
    )

    private fun smooth(p: Float): Float {
        val x = p.coerceIn(0f, 1f)
        return x * x * (3 - 2 * x)
    }

    private fun lerp(a: Float, b: Float, p: Float) = a + (b - a) * p

    /** Transition [type] seen from the incoming clip (p goes 0..1 over the first half of the transition). */
    private fun transitionIn(type: String, p0: Float): Xform {
        val p = smooth(p0)
        return when (type) {
            "fade" -> Xform(dark = 1 - p)
            "flash" -> Xform(white = 1 - p)
            "zoom" -> Xform(scale = lerp(1.6f, 1f, p), white = (1 - p) * 0.6f)
            "shrink" -> Xform(scale = lerp(0.3f, 1f, p), dark = (1 - p) * 0.5f)
            "slideleft" -> Xform(tx = lerp(2f, 0f, p))
            "slideright" -> Xform(tx = lerp(-2f, 0f, p))
            "slideup" -> Xform(ty = lerp(-2f, 0f, p))
            "slidedown" -> Xform(ty = lerp(2f, 0f, p))
            "spin" -> Xform(rot = lerp(-180f, 0f, p), scale = lerp(0.3f, 1f, p))
            else -> Xform()
        }
    }

    /** Transition [type] seen from the outgoing clip (p goes 0..1 over the second half of the transition). */
    private fun transitionOut(type: String, p0: Float): Xform {
        val p = smooth(p0)
        return when (type) {
            "fade" -> Xform(dark = p)
            "flash" -> Xform(white = p)
            "zoom" -> Xform(scale = lerp(1f, 1.6f, p), white = p * 0.6f)
            "shrink" -> Xform(scale = lerp(1f, 0.3f, p), dark = p * 0.5f)
            "slideleft" -> Xform(tx = lerp(0f, -2f, p))
            "slideright" -> Xform(tx = lerp(0f, 2f, p))
            "slideup" -> Xform(ty = lerp(0f, 2f, p))
            "slidedown" -> Xform(ty = lerp(0f, -2f, p))
            "spin" -> Xform(rot = lerp(0f, 180f, p), scale = lerp(1f, 0.3f, p))
            else -> Xform()
        }
    }

    private fun animIn(type: String, p0: Float): Xform {
        val p = smooth(p0)
        return when (type) {
            "fade" -> Xform(dark = 1 - p)
            "zoomin" -> Xform(scale = lerp(0.5f, 1f, p), dark = (1 - p) * 0.6f)
            "zoomout" -> Xform(scale = lerp(1.5f, 1f, p), dark = (1 - p) * 0.6f)
            "slideleft" -> Xform(tx = lerp(2f, 0f, p))
            "slideright" -> Xform(tx = lerp(-2f, 0f, p))
            "slideup" -> Xform(ty = lerp(-2f, 0f, p))
            "slidedown" -> Xform(ty = lerp(2f, 0f, p))
            "spin" -> Xform(rot = lerp(-360f, 0f, p), scale = lerp(0.2f, 1f, p))
            "bounce" -> {
                val x = p0.coerceIn(0f, 1f)
                val s = if (x < 0.6f) lerp(0.3f, 1.12f, x / 0.6f) else lerp(1.12f, 1f, (x - 0.6f) / 0.4f)
                Xform(scale = s, dark = max(0f, 1 - x * 2.5f))
            }
            else -> Xform()
        }
    }

    private fun animOut(type: String, p0: Float): Xform {
        val p = smooth(p0)
        return when (type) {
            "fade" -> Xform(dark = p)
            "zoomin" -> Xform(scale = lerp(1f, 1.5f, p), dark = p * 0.6f)
            "zoomout" -> Xform(scale = lerp(1f, 0.5f, p), dark = p * 0.6f)
            "slideleft" -> Xform(tx = lerp(0f, -2f, p))
            "slideright" -> Xform(tx = lerp(0f, 2f, p))
            "slideup" -> Xform(ty = lerp(0f, 2f, p))
            "slidedown" -> Xform(ty = lerp(0f, -2f, p))
            "spin" -> Xform(rot = lerp(0f, 360f, p), scale = lerp(1f, 0.2f, p))
            else -> Xform()
        }
    }

    private fun motion(type: String, amount: Float, t: Long, dur: Long): Xform {
        if (dur <= 0) return Xform()
        val p = (t.toFloat() / dur).coerceIn(0f, 1f)
        val a = amount.coerceIn(0.02f, 0.6f)
        val sec = t / 1000f
        return when (type) {
            "kbin" -> Xform(scale = lerp(1f, 1f + a, p))
            "kbout" -> Xform(scale = lerp(1f + a, 1f, p))
            "panleft" -> Xform(scale = 1f + a, tx = lerp(a, -a, p))
            "panright" -> Xform(scale = 1f + a, tx = lerp(-a, a, p))
            "panup" -> Xform(scale = 1f + a, ty = lerp(-a, a, p))
            "pandown" -> Xform(scale = 1f + a, ty = lerp(a, -a, p))
            "pulse" -> Xform(scale = 1f + a * 0.5f * (0.5f + 0.5f * sin(sec * 2f * PI.toFloat() * 1.5f)))
            "sway" -> Xform(scale = 1f + a * 0.4f, rot = sin(sec * 2f * PI.toFloat() * 0.5f) * a * 20f)
            "shake" -> {
                val s = a * 0.15f
                Xform(
                    scale = 1f + s * 2f,
                    tx = (sin(sec * 53f) + sin(sec * 37f)) * 0.5f * s,
                    ty = (sin(sec * 47f) + sin(sec * 29f)) * 0.5f * s,
                )
            }
            else -> Xform()
        }
    }

    /**
     * Transform for [clip] at [t] ms from its start on the timeline. [next] is the following clip, whose
     * incoming transition also affects the end of this clip.
     */
    fun xformAt(clip: Clip, next: Clip?, t: Long, dur: Long): Xform {
        var x = motion(clip.motion, clip.motionAmount, t, dur)
        val am = min(clip.animMs, dur / 2).coerceAtLeast(1)
        if (clip.animIn != "none" && t < am) x = x.combine(animIn(clip.animIn, t.toFloat() / am))
        if (clip.animOut != "none" && t > dur - am) x = x.combine(animOut(clip.animOut, (t - (dur - am)).toFloat() / am))
        if (clip.transitionIn != "none") {
            val half = min(clip.transitionMs / 2, dur / 2).coerceAtLeast(1)
            if (t < half) x = x.combine(transitionIn(clip.transitionIn, t.toFloat() / half))
        }
        if (next != null && next.transitionIn != "none") {
            val half = min(next.transitionMs / 2, dur / 2).coerceAtLeast(1)
            if (t > dur - half) x = x.combine(transitionOut(next.transitionIn, (t - (dur - half)).toFloat() / half))
        }
        if (clip.fadeInMs > 0 && t < clip.fadeInMs) x = x.combine(Xform(dark = 1f - t.toFloat() / clip.fadeInMs))
        if (clip.fadeOutMs > 0 && t > dur - clip.fadeOutMs) {
            x = x.combine(Xform(dark = (t - (dur - clip.fadeOutMs)).toFloat() / clip.fadeOutMs))
        }
        return x.copy(dark = x.dark.coerceIn(0f, 1f), white = x.white.coerceIn(0f, 1f))
    }

    /** True when a clip has any time-based transform, so the exporter can skip the effect otherwise. */
    fun hasAnimation(clip: Clip, next: Clip?): Boolean =
        clip.motion != "none" || clip.animIn != "none" || clip.animOut != "none" ||
            clip.transitionIn != "none" || (next != null && next.transitionIn != "none") ||
            clip.fadeInMs > 0 || clip.fadeOutMs > 0

    /** Audio gain for a clip's own sound at [t] (volume + fades). */
    fun clipGain(clip: Clip, t: Long, dur: Long): Float {
        if (clip.muted) return 0f
        var g = clip.volume
        if (clip.fadeInMs > 0 && t < clip.fadeInMs) g *= (t.toFloat() / clip.fadeInMs).coerceIn(0f, 1f)
        if (clip.fadeOutMs > 0 && t > dur - clip.fadeOutMs) g *= ((dur - t).toFloat() / clip.fadeOutMs).coerceIn(0f, 1f)
        return g
    }

    /** Visible state of a text layer at [t] ms into its clip, or null when hidden. */
    fun textAt(item: TextItem, t: Long, clipDur: Long): TextFrame? {
        val start = item.startMs.coerceAtLeast(0)
        val end = if (item.endMs < 0) clipDur else min(item.endMs, clipDur)
        if (t < start || t >= end) return null
        val since = t - start + item.leadMs
        val until = end - t + item.tailMs
        return when (item.anim) {
            "fade" -> {
                val a = min(1f, min(since / 400f, until / 400f))
                TextFrame(item.text, a.coerceIn(0f, 1f), 1f, 0f)
            }
            "typewriter" -> {
                val total = (item.text.length * 60L).coerceIn(300L, 2500L)
                val n = ((since.toFloat() / total) * item.text.length).toInt().coerceIn(0, item.text.length)
                TextFrame(if (n == 0) "" else item.text.substring(0, n), 1f, 1f, 0f)
            }
            "pop" -> {
                val p = (since / 350f).coerceIn(0f, 1f)
                val s = if (p < 0.7f) lerp(0.2f, 1.15f, p / 0.7f) else lerp(1.15f, 1f, (p - 0.7f) / 0.3f)
                TextFrame(item.text, min(1f, p * 3f), s, 0f)
            }
            "rise" -> {
                val p = smooth(since / 500f)
                TextFrame(item.text, p, 1f, (1 - p) * -0.15f)
            }
            else -> TextFrame(item.text, 1f, 1f, 0f)
        }
    }

    fun windowVisible(startMs: Long, endMs: Long, t: Long, clipDur: Long): Boolean {
        val end = if (endMs < 0) clipDur else min(endMs, clipDur)
        return t >= startMs && t < end
    }
}
