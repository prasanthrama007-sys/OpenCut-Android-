package com.opencut.editor.media

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.CharacterStyle
import android.text.style.TypefaceSpan
import android.text.TextPaint
import androidx.media3.common.Effect
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextOverlay
import com.opencut.editor.model.Clip
import com.opencut.editor.model.TextItem
import kotlin.math.roundToInt

data class FilterPreset(val id: String, val name: String)

object VideoEffects {

    val filters = listOf(
        FilterPreset("none", "Original"),
        FilterPreset("vivid", "Vivid"),
        FilterPreset("pop", "Pop"),
        FilterPreset("warm", "Warm"),
        FilterPreset("golden", "Golden"),
        FilterPreset("cool", "Cool"),
        FilterPreset("teal", "Teal"),
        FilterPreset("film", "Film"),
        FilterPreset("fade", "Fade"),
        FilterPreset("vintage", "Vintage"),
        FilterPreset("sepia", "Sepia"),
        FilterPreset("dramatic", "Drama"),
        FilterPreset("mono", "Mono"),
        FilterPreset("noir", "Noir"),
        FilterPreset("invert", "Invert"),
    )

    // Column-major 4x4 matrices.
    private val SEPIA = floatArrayOf(
        0.393f, 0.349f, 0.272f, 0f,
        0.769f, 0.686f, 0.534f, 0f,
        0.189f, 0.168f, 0.131f, 0f,
        0f, 0f, 0f, 1f,
    )
    private val SEPIA_LIGHT = floatArrayOf(
        0.70f, 0.17f, 0.14f, 0f,
        0.35f, 0.80f, 0.27f, 0f,
        0.09f, 0.08f, 0.62f, 0f,
        0f, 0f, 0f, 1f,
    )

    private fun matrix(m: FloatArray): RgbMatrix = RgbMatrix { _, _ -> m }

    private fun rgb(r: Float, g: Float, b: Float): Effect =
        RgbAdjustment.Builder().setRedScale(r).setGreenScale(g).setBlueScale(b).build()

    private fun sat(s: Float): Effect = HslAdjustment.Builder().adjustSaturation(s).build()

    fun filterEffects(id: String): List<Effect> = when (id) {
        "vivid" -> listOf(sat(35f), Contrast(0.12f))
        "pop" -> listOf(sat(60f), Contrast(0.25f))
        "warm" -> listOf(rgb(1.12f, 1.02f, 0.86f))
        "golden" -> listOf(rgb(1.15f, 1.05f, 0.75f), sat(15f))
        "cool" -> listOf(rgb(0.88f, 1.0f, 1.15f))
        "teal" -> listOf(rgb(0.85f, 1.05f, 1.1f), Contrast(0.2f))
        "film" -> listOf(Contrast(0.2f), sat(-15f), rgb(1.05f, 1.0f, 0.95f))
        "fade" -> listOf(Contrast(-0.25f), Brightness(0.06f), sat(-25f))
        "vintage" -> listOf(matrix(SEPIA_LIGHT), Contrast(-0.1f))
        "sepia" -> listOf(matrix(SEPIA))
        "dramatic" -> listOf(Contrast(0.45f), sat(-30f), Brightness(-0.05f))
        "mono" -> listOf(RgbFilter.createGrayscaleFilter())
        "noir" -> listOf(RgbFilter.createGrayscaleFilter(), Contrast(0.35f))
        "invert" -> listOf(RgbFilter.createInvertedFilter())
        else -> emptyList()
    }

    /** Filter + manual adjustments. */
    fun colorEffects(clip: Clip): List<Effect> {
        val list = ArrayList<Effect>()
        list.addAll(filterEffects(clip.filter))
        if (clip.brightness != 0f) list.add(Brightness((clip.brightness * 0.5f).coerceIn(-1f, 1f)))
        if (clip.contrast != 0f) list.add(Contrast((clip.contrast * 0.6f).coerceIn(-1f, 1f)))
        if (clip.saturation != 0f) list.add(sat((clip.saturation * 100f).coerceIn(-100f, 100f)))
        return list
    }

    /** Rotation and mirroring. */
    fun transformEffects(clip: Clip): List<Effect> {
        if (clip.rotation == 0 && !clip.flipH && !clip.flipV) return emptyList()
        val t = ScaleAndRotateTransformation.Builder()
            .setScale(if (clip.flipH) -1f else 1f, if (clip.flipV) -1f else 1f)
            // Media3 rotates counter-clockwise; the UI rotates clockwise.
            .setRotationDegrees(((360 - clip.rotation) % 360).toFloat())
            .build()
        return listOf(t)
    }

    fun shaderEffects(clip: Clip): List<Effect> =
        if (clip.effect == "none") emptyList() else listOf(FxEffect(clip.effect, clip.effectAmount.coerceIn(0.05f, 1f)))

    fun chromaEffects(clip: Clip): List<Effect> =
        if (!clip.chroma) emptyList() else listOf(ChromaKeyEffect(clip.keyColor, clip.keyStrength, clip.keySoft, clip.keyBg))

    fun previewEffects(clip: Clip): List<Effect> =
        chromaEffects(clip) + colorEffects(clip) + transformEffects(clip) + shaderEffects(clip)

    val fonts = listOf(
        "default" to "Sans",
        "black" to "Heavy",
        "condensed" to "Condensed",
        "serif" to "Serif",
        "mono" to "Mono",
        "cursive" to "Script",
        "casual" to "Casual",
        "thin" to "Thin",
        "smallcaps" to "Small caps",
    )

    fun typeface(font: String): Typeface = when (font) {
        "serif" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        "cursive" -> Typeface.create("cursive", Typeface.NORMAL)
        "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        "black" -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        "casual" -> Typeface.create("casual", Typeface.NORMAL)
        "thin" -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
        "smallcaps" -> Typeface.create("sans-serif-smallcaps", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }

    private class ShadowSpan(val radius: Float, val dx: Float, val dy: Float, val color: Int) : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.setShadowLayer(radius, dx, dy, color)
        }
    }

    fun spannable(t: TextItem, text: String, alpha: Float, outputHeight: Int): SpannableString {
        val s = SpannableString(text.ifEmpty { " " })
        val flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        val px = (t.size * outputHeight).roundToInt().coerceAtLeast(8)
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val color = (t.color and 0x00FFFFFF) or (((t.color ushr 24) * a / 255) shl 24)
        s.setSpan(ForegroundColorSpan(color), 0, s.length, flags)
        s.setSpan(AbsoluteSizeSpan(px), 0, s.length, flags)
        s.setSpan(TypefaceSpan(typeface(t.font)), 0, s.length, flags)
        if (t.bold) s.setSpan(StyleSpan(Typeface.BOLD), 0, s.length, flags)
        if (t.background) s.setSpan(BackgroundColorSpan(((0x99 * a / 255) shl 24)), 0, s.length, flags)
        val shadowAlpha = (a shl 24)
        if (t.outline) s.setSpan(ShadowSpan(px * 0.12f, 0f, 0f, shadowAlpha), 0, s.length, flags)
        else if (t.shadow) s.setSpan(ShadowSpan(px * 0.1f, px * 0.06f, px * 0.06f, ((0xAA * a / 255) shl 24)), 0, s.length, flags)
        return s
    }
}
