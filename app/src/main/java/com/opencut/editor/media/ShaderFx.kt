package com.opencut.editor.media

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** GPU video effects written as GLSL fragment shaders (glitch, VHS, grain, glow…). */
object ShaderFx {

    val effects = listOf(
        Preset("none", "None", "⊘"),
        Preset("glitch", "Glitch", "📺"),
        Preset("vhs", "VHS", "📼"),
        Preset("oldfilm", "Old film", "🎞"),
        Preset("grain", "Grain", "🌫"),
        Preset("vignette", "Vignette", "⚫"),
        Preset("glow", "Glow", "✨"),
        Preset("letterbox", "Cinema bars", "🎬"),
        Preset("rgbsplit", "RGB split", "🌈"),
        Preset("shake", "Shake", "📳"),
        Preset("pixelate", "Pixelate", "👾"),
        Preset("soft", "Soft blur", "💧"),
        Preset("mirror", "Mirror", "🪞"),
        Preset("edges", "Neon edges", "⚡"),
        Preset("hue", "Rainbow", "🦄"),
    )

    const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

    private const val HEADER = """
precision highp float;
uniform sampler2D uTexSampler;
uniform float uTime;
uniform float uAmount;
uniform vec2 uSize;
varying vec2 vTexSamplingCoord;
float rand(vec2 co) { return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453); }
vec4 tex(vec2 uv) { return texture2D(uTexSampler, clamp(uv, 0.0, 1.0)); }
"""

    // Keeps every uniform "used" so the GLSL compiler never strips one (setting a stripped uniform crashes).
    private const val FOOTER = """
  if (uTime < -100000.0 || uSize.x < 0.0 || uAmount < -100.0) { c = vec4(1.0, 0.0, 1.0, 1.0); }
  gl_FragColor = c;
}
"""

    private fun body(kind: String): String = when (kind) {
        "vignette" -> """
  vec4 c = tex(uv);
  vec2 d = uv - 0.5;
  d.x *= uSize.x / uSize.y;
  float r = length(d) / length(vec2(0.5 * uSize.x / uSize.y, 0.5));
  c.rgb *= 1.0 - uAmount * smoothstep(0.35, 1.0, r);
"""
        "grain" -> """
  vec4 c = tex(uv);
  float n = rand(floor(uv * uSize / 1.5) + fract(uTime * 7.31) * 100.0) - 0.5;
  c.rgb += n * 0.35 * uAmount;
"""
        "vhs" -> """
  float row = floor(uv.y * uSize.y / 3.0);
  uv.x += (rand(vec2(row, floor(uTime * 24.0))) - 0.5) * 0.006 * uAmount;
  float off = 0.004 * uAmount * (1.0 + 0.5 * sin(uTime * 3.0));
  vec4 c = vec4(tex(uv + vec2(off, 0.0)).r, tex(uv).g, tex(uv - vec2(off, 0.0)).b, 1.0);
  c.rgb *= 0.88 + 0.12 * sin(uv.y * uSize.y * 1.4);
  c.rgb += (rand(uv * uSize + uTime) - 0.5) * 0.12 * uAmount;
  c.rgb = mix(c.rgb, c.rgb * vec3(1.05, 0.95, 1.08), uAmount);
"""
        "glitch" -> """
  float t = floor(uTime * 12.0);
  float band = floor(uv.y * 24.0);
  float r = rand(vec2(band, t));
  float shift = r > 1.0 - 0.35 * uAmount ? (rand(vec2(t, band)) - 0.5) * 0.2 * uAmount : 0.0;
  uv.x += shift;
  float split = 0.012 * uAmount * step(0.7, rand(vec2(t, 3.0)));
  vec4 c = vec4(tex(uv + vec2(split, 0.0)).r, tex(uv).g, tex(uv - vec2(split, 0.0)).b, 1.0);
"""
        "shake" -> """
  uv = (uv - 0.5) * (1.0 - 0.06 * uAmount) + 0.5;
  uv += vec2(sin(uTime * 53.0) + sin(uTime * 31.0), cos(uTime * 47.0) + sin(uTime * 23.0)) * 0.006 * uAmount;
  vec4 c = tex(uv);
"""
        "glow" -> """
  vec4 c = tex(uv);
  vec2 px = 4.0 / uSize;
  vec3 b = vec3(0.0);
  b += tex(uv + vec2(px.x, 0.0)).rgb; b += tex(uv - vec2(px.x, 0.0)).rgb;
  b += tex(uv + vec2(0.0, px.y)).rgb; b += tex(uv - vec2(0.0, px.y)).rgb;
  b += tex(uv + px * 2.0).rgb; b += tex(uv - px * 2.0).rgb;
  b += tex(uv + vec2(px.x, -px.y) * 2.0).rgb; b += tex(uv + vec2(-px.x, px.y) * 2.0).rgb;
  b /= 8.0;
  c.rgb += smoothstep(0.45, 1.0, b) * uAmount * 0.9;
"""
        "letterbox" -> """
  vec4 c = tex(uv);
  float visible = (uSize.x / 2.39) / uSize.y;
  float bar = visible < 1.0 ? (1.0 - visible) / 2.0 : 0.08;
  bar *= min(1.0, uAmount * 1.67);
  if (uv.y < bar || uv.y > 1.0 - bar) c = vec4(0.0, 0.0, 0.0, 1.0);
"""
        "rgbsplit" -> """
  float o = 0.012 * uAmount;
  vec4 c = vec4(tex(uv + vec2(o, o * 0.5)).r, tex(uv).g, tex(uv - vec2(o, o * 0.5)).b, 1.0);
"""
        "pixelate" -> """
  float cell = mix(4.0, 48.0, uAmount);
  uv = (floor(uv * uSize / cell) + 0.5) * cell / uSize;
  vec4 c = tex(uv);
"""
        "soft" -> """
  vec2 px = (1.0 + 7.0 * uAmount) / uSize;
  vec4 c = vec4(0.0);
  for (int i = -2; i <= 2; i++) {
    for (int j = -2; j <= 2; j++) {
      c += tex(uv + vec2(float(i), float(j)) * px);
    }
  }
  c /= 25.0;
"""
        "mirror" -> """
  if (uv.x > 0.5) uv.x = 1.0 - uv.x;
  vec4 c = tex(uv);
"""
        "edges" -> """
  vec2 px = 1.5 / uSize;
  float tl = dot(tex(uv + vec2(-px.x, px.y)).rgb, vec3(0.333));
  float t = dot(tex(uv + vec2(0.0, px.y)).rgb, vec3(0.333));
  float tr = dot(tex(uv + vec2(px.x, px.y)).rgb, vec3(0.333));
  float l = dot(tex(uv + vec2(-px.x, 0.0)).rgb, vec3(0.333));
  float r = dot(tex(uv + vec2(px.x, 0.0)).rgb, vec3(0.333));
  float bl = dot(tex(uv + vec2(-px.x, -px.y)).rgb, vec3(0.333));
  float b = dot(tex(uv + vec2(0.0, -px.y)).rgb, vec3(0.333));
  float br = dot(tex(uv + vec2(px.x, -px.y)).rgb, vec3(0.333));
  float gx = -tl - 2.0 * l - bl + tr + 2.0 * r + br;
  float gy = -tl - 2.0 * t - tr + bl + 2.0 * b + br;
  float e = clamp(length(vec2(gx, gy)) * 2.0, 0.0, 1.0);
  vec3 neon = vec3(0.5 + 0.5 * sin(uTime * 2.0), 0.5 + 0.5 * sin(uTime * 2.0 + 2.1), 0.5 + 0.5 * sin(uTime * 2.0 + 4.2));
  vec4 orig = tex(uv);
  vec4 c = vec4(mix(orig.rgb, e * neon * 1.5, uAmount), 1.0);
"""
        "hue" -> """
  vec4 c = tex(uv);
  float a = uTime * 1.5 * uAmount;
  float cosA = cos(a); float sinA = sin(a);
  mat3 m = mat3(
    0.299 + 0.701 * cosA + 0.168 * sinA, 0.299 - 0.299 * cosA - 0.328 * sinA, 0.299 - 0.3 * cosA + 1.25 * sinA,
    0.587 - 0.587 * cosA + 0.330 * sinA, 0.587 + 0.413 * cosA + 0.035 * sinA, 0.587 - 0.588 * cosA - 1.05 * sinA,
    0.114 - 0.114 * cosA - 0.497 * sinA, 0.114 - 0.114 * cosA + 0.292 * sinA, 0.114 + 0.886 * cosA - 0.203 * sinA);
  c.rgb = clamp(m * c.rgb, 0.0, 1.0);
"""
        "oldfilm" -> """
  vec4 c = tex(uv);
  float g = dot(c.rgb, vec3(0.299, 0.587, 0.114));
  vec3 sep = vec3(g * 1.07, g * 0.95, g * 0.78);
  c.rgb = mix(c.rgb, sep, uAmount);
  c.rgb += (rand(floor(uv * uSize / 2.0) + uTime) - 0.5) * 0.2 * uAmount;
  c.rgb *= 1.0 - 0.08 * uAmount * rand(vec2(floor(uTime * 18.0), 1.0));
  float sx = rand(vec2(floor(uTime * 8.0), 7.0));
  if (abs(uv.x - sx) < 0.0015 && rand(vec2(floor(uTime * 8.0), 9.0)) > 0.4) c.rgb *= 0.6;
  vec2 d = uv - 0.5;
  c.rgb *= 1.0 - 0.6 * uAmount * smoothstep(0.3, 0.75, length(d));
"""
        else -> "  vec4 c = tex(uv);\n"
    }

    fun fragment(kind: String): String =
        HEADER + "void main() {\n  vec2 uv = vTexSamplingCoord;\n" + body(kind) + FOOTER

    /** Chroma key: pixels close to uKey (in CbCr space) are replaced by uBg, with soft edges and spill removal. */
    fun chromaFragment(): String = HEADER + """
uniform vec3 uKey;
uniform vec3 uBg;
uniform float uSoft;
void main() {
  vec2 uv = vTexSamplingCoord;
  vec4 c = tex(uv);
  vec2 kc = vec2(-0.1687 * uKey.r - 0.3313 * uKey.g + 0.5 * uKey.b, 0.5 * uKey.r - 0.4187 * uKey.g - 0.0813 * uKey.b);
  vec2 pc = vec2(-0.1687 * c.r - 0.3313 * c.g + 0.5 * c.b, 0.5 * c.r - 0.4187 * c.g - 0.0813 * c.b);
  float d = distance(pc, kc);
  float a = smoothstep(uAmount, uAmount + uSoft, d);
  float y = dot(c.rgb, vec3(0.299, 0.587, 0.114));
  vec3 fg = mix(vec3(y), c.rgb, smoothstep(uAmount, uAmount + uSoft * 3.0 + 0.01, d));
  c = vec4(mix(uBg, fg, a), 1.0);
""" + FOOTER
}

/** GPU chroma key for main-track clips. */
class ChromaKeyEffect(
    private val key: Int,
    private val strength: Float,
    private val softness: Float,
    private val background: Int,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        fun rgb(c: Int) = floatArrayOf(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
        return FxShaderProgram(
            ShaderFx.chromaFragment(),
            strength.coerceIn(0.01f, 0.6f),
            useHdr,
            mapOf("uKey" to rgb(key), "uBg" to rgb(background), "uSoft" to floatArrayOf(softness.coerceIn(0.005f, 0.5f))),
        )
    }
}

/** Media3 effect wrapper for a [ShaderFx] shader. */
class FxEffect(private val kind: String, private val amount: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        FxShaderProgram(ShaderFx.fragment(kind), amount, useHdr, emptyMap())
}

private class FxShaderProgram(
    fragment: String,
    private val amount: Float,
    useHdr: Boolean,
    private val extras: Map<String, FloatArray>,
) : BaseGlShaderProgram(useHdr, 1) {

    private val program: GlProgram = createProgram(fragment)
    private var width = 1f
    private var height = 1f
    private var base = Long.MIN_VALUE

    private fun createProgram(fragment: String): GlProgram {
        try {
            return GlProgram(ShaderFx.VERTEX, fragment)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    init {
        program.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth.toFloat()
        height = inputHeight.toFloat()
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (base == Long.MIN_VALUE) base = presentationTimeUs
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatUniform("uTime", ((presentationTimeUs - base) / 1_000_000.0).toFloat())
            program.setFloatUniform("uAmount", amount)
            program.setFloatsUniform("uSize", floatArrayOf(width, height))
            for ((name, v) in extras) {
                if (v.size == 1) program.setFloatUniform(name, v[0]) else program.setFloatsUniform(name, v)
            }
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}
