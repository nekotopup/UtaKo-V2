package com.utako.app.ui.share.enhance

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * OpenGL ES 2.0 version of the fast enhance (Tajam / HD): the same four steps as [EnhanceFilter]
 * (Lee edge-keeping smoothing, wide brightness map for clarity, Catmull-Rom upscale, halo-free sharpening), run in an
 * offscreen EGL context. Ported from Auvalys's Media3 GL effect without pulling Media3 Transformer into the app;
 * [apply] returns null when the phone's GPU refuses the context or a shader, so callers fall back to the CPU filter.
 * ponytail: bitmap-only offscreen GLES20; when video poster playback/export lands, reuse these shaders in a Media3
 * GlEffect (add media3-effect) or the existing EGL surface instead of adding another renderer.
 */
internal object EnhanceGl {
    private const val TAG = "UtakoEnhanceGl"

    class Result(val bitmap: Bitmap, val usedGl: Boolean)

    /** Applies [p] to [src], upscaled to [outW] x [outH]; falls back to the CPU filter when GL is unavailable. */
    fun enhance(src: Bitmap, outW: Int, outH: Int, p: FilterParams): Result {
        val gl = runCatching { renderGl(src, outW, outH, p) }.getOrElse {
            Log.w(TAG, "GL enhance failed, using CPU", it)
            null
        }
        if (gl != null) return Result(gl, true)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        EnhanceFilter(p).run(BitmapPixels(src), BitmapPixels(out))
        return Result(out, false)
    }

    private fun renderGl(src: Bitmap, outW: Int, outH: Int, p: FilterParams): Bitmap? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
        var context: EGLContext? = null
        var surface: EGLSurface? = null
        val textures = ArrayList<Int>()
        val programs = ArrayList<Int>()
        val fbos = ArrayList<Int>()
        try {
            val configAttrs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, num, 0) || num[0] == 0) return null
            val config = configs[0] ?: return null
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            if (context == EGL14.EGL_NO_CONTEXT) return null
            // 1x1 pbuffer only: every pass renders into its own FBO texture
            surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            if (surface == EGL14.EGL_NO_SURFACE) return null
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null

            val inW = src.width
            val inH = src.height
            val inTex = texture(inW, inH, textures)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inTex)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, src, 0)
            checkGl()

            val denoise = program(DENOISE, programs)
            val reduce = program(REDUCE, programs)
            val blur = program(BLUR, programs)
            val upscale = program(UPSCALE, programs)
            val finish = program(FINISH, programs)
            val copy = program(COPY, programs)

            // 1. smoothing at the source size
            val sTex = texture(inW, inH, textures)
            val sFbo = fbo(sTex, fbos)
            focus(sFbo, inW, inH)
            use(denoise)
            bindTex(denoise, "uTex", inTex, 0)
            uniform2(denoise, "uTexel", 1f / inW, 1f / inH)
            val n = p.noise / 255f
            uniform1(denoise, "uNoise2", n * n)
            draw()

            // 2. wide brightness map
            val cw = max(1, (inW + 7) / 8)
            val ch = max(1, (inH + 7) / 8)
            val aTex = texture(cw, ch, textures)
            val aFbo = fbo(aTex, fbos)
            val bTex = texture(cw, ch, textures)
            val bFbo = fbo(bTex, fbos)
            if (p.clarity > 0f) {
                focus(aFbo, cw, ch)
                use(reduce)
                bindTex(reduce, "uTex", inTex, 0)
                uniform2(reduce, "uSrcSize", inW.toFloat(), inH.toFloat())
                uniform2(reduce, "uDstSize", cw.toFloat(), ch.toFloat())
                draw()
                focus(bFbo, cw, ch)
                use(blur)
                bindTex(blur, "uTex", aTex, 0)
                uniform2(blur, "uStep", 1f / cw, 0f)
                draw()
                focus(aFbo, cw, ch)
                use(blur)
                bindTex(blur, "uTex", bTex, 0)
                uniform2(blur, "uStep", 0f, 1f / ch)
                draw()
            }

            // 3. cubic upscale, when larger
            var srcForFinish = sTex
            var finishW = inW
            var finishH = inH
            if (outW != inW || outH != inH) {
                val gTex = texture(outW, outH, textures)
                val gFbo = fbo(gTex, fbos)
                focus(gFbo, outW, outH)
                use(upscale)
                bindTex(upscale, "uTex", sTex, 0)
                uniform2(upscale, "uSrcSize", inW.toFloat(), inH.toFloat())
                draw()
                srcForFinish = gTex
                finishW = outW
                finishH = outH
            }

            // 4. sharpening + local contrast into an offscreen FBO, then read back
            val outTex = texture(finishW, finishH, textures)
            val outFbo = fbo(outTex, fbos)
            focus(outFbo, finishW, finishH)
            use(finish)
            bindTex(finish, "uTex", srcForFinish, 0)
            bindTex(finish, "uWide", aTex, 1)
            uniform2(finish, "uTexel", 1f / finishW, 1f / finishH)
            uniform1(finish, "uAmount", p.sharpen)
            uniform1(finish, "uOver", p.overshoot)
            uniform1(finish, "uClarity", p.clarity)
            uniform1(finish, "uFlatLow", FilterParams.FLAT_LOW / 255f)
            uniform1(finish, "uFlatHigh", FilterParams.FLAT_HIGH / 255f)
            draw()

            val pixels = ByteBuffer.allocateDirect(finishW * finishH * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, finishW, finishH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            checkGl()
            val out = Bitmap.createBitmap(finishW, finishH, Bitmap.Config.ARGB_8888)
            // Bitmap row 0 is uploaded at GL v=0 (the bottom row), so readPixels' first row is already the top row.
            val row = IntArray(finishW)
            val raw = IntArray(finishW * finishH)
            pixels.rewind()
            pixels.asIntBuffer().get(raw)
            for (y in 0 until finishH) {
                val srcRow = y * finishW
                for (x in 0 until finishW) {
                    val c = raw[srcRow + x]
                    // little-endian RGBA in memory -> ARGB int
                    val r = c and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = (c shr 16) and 0xFF
                    val a = (c ushr 24) and 0xFF
                    row[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                out.setPixels(row, 0, finishW, 0, y, finishW, 1)
            }
            // the copy program is kept so shader creation stays symmetrical; unused path is fine
            @Suppress("UNUSED_VARIABLE") val unusedCopy = copy
            return out
        } catch (t: Throwable) {
            Log.w(TAG, "GL enhance error", t)
            return null
        } finally {
            fbos.forEach { runCatching { GLES20.glDeleteFramebuffers(1, intArrayOf(it), 0) } }
            textures.forEach { runCatching { GLES20.glDeleteTextures(1, intArrayOf(it), 0) } }
            programs.forEach { runCatching { GLES20.glDeleteProgram(it) } }
            if (surface != null && surface != EGL14.EGL_NO_SURFACE) runCatching { EGL14.eglDestroySurface(display, surface) }
            if (context != null && context != EGL14.EGL_NO_CONTEXT) runCatching { EGL14.eglDestroyContext(display, context) }
            runCatching { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
            runCatching { EGL14.eglTerminate(display) }
        }
    }

    private fun texture(w: Int, h: Int, list: MutableList<Int>): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val tex = ids[0]
        list += tex
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return tex
    }

    private fun fbo(tex: Int, list: MutableList<Int>): Int {
        val ids = IntArray(1)
        GLES20.glGenFramebuffers(1, ids, 0)
        val fbo = ids[0]
        list += fbo
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        checkGl()
        return fbo
    }

    private fun focus(fbo: Int, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glViewport(0, 0, w, h)
    }

    private fun checkGl() {
        val e = GLES20.glGetError()
        if (e != GLES20.GL_NO_ERROR) throw IllegalStateException("GL error $e")
    }

    private fun program(fragment: String, list: MutableList<Int>): Int {
        val vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragment)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (ok[0] == 0) {
            GLES20.glDeleteProgram(p)
            throw IllegalStateException("program link failed: ${GLES20.glGetProgramInfoLog(p)}")
        }
        list += p
        return p
    }

    private fun compile(type: Int, source: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, source)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw IllegalStateException("shader compile failed: $log")
        }
        return s
    }

    private var attrPos = 0

    private fun use(p: Int) {
        GLES20.glUseProgram(p)
        attrPos = GLES20.glGetAttribLocation(p, "aFramePosition")
        if (attrPos >= 0) {
            GLES20.glEnableVertexAttribArray(attrPos)
            GLES20.glVertexAttribPointer(attrPos, 2, GLES20.GL_FLOAT, false, 8, QUAD)
        }
    }

    private fun draw() {
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        checkGl()
    }

    private fun bindTex(p: Int, name: String, tex: Int, unit: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(p, name), unit)
    }

    private fun uniform1(p: Int, name: String, v: Float) = GLES20.glUniform1f(GLES20.glGetUniformLocation(p, name), v)
    private fun uniform2(p: Int, name: String, x: Float, y: Float) = GLES20.glUniform2f(GLES20.glGetUniformLocation(p, name), x, y)

    private val QUAD: FloatBuffer = ByteBuffer.allocateDirect(4 * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }

    private const val VERTEX = """
attribute vec2 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = vec4(aFramePosition, 0.0, 1.0);
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

    private const val COPY = """
precision mediump float;
uniform sampler2D uTex;
varying vec2 vTexSamplingCoord;
void main() { gl_FragColor = texture2D(uTex, vTexSamplingCoord); }
"""

    private const val DENOISE = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uTexel;
uniform float uNoise2;
varying vec2 vTexSamplingCoord;
const vec3 W = vec3(0.299, 0.587, 0.114);
void main() {
  vec4 c = texture2D(uTex, vTexSamplingCoord);
  float y = dot(c.rgb, W);
  float s = 0.0;
  float s2 = 0.0;
  for (int j = -2; j <= 2; j++) {
    for (int i = -2; i <= 2; i++) {
      float l = dot(texture2D(uTex, vTexSamplingCoord + vec2(float(i), float(j)) * uTexel).rgb, W);
      s += l;
      s2 += l * l;
    }
  }
  float m = s / 25.0;
  float v = max(s2 / 25.0 - m * m, 0.0);
  float q = m + v / (v + uNoise2) * (y - m);
  gl_FragColor = vec4(clamp(c.rgb + (q - y), 0.0, 1.0), 1.0);
}
"""

    private const val REDUCE = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uSrcSize;
uniform vec2 uDstSize;
varying vec2 vTexSamplingCoord;
const vec3 W = vec3(0.299, 0.587, 0.114);
void main() {
  vec2 block = floor(vTexSamplingCoord * uDstSize);
  float s = 0.0;
  for (int j = 0; j < 4; j++) {
    for (int i = 0; i < 4; i++) {
      vec2 p = block * 8.0 + vec2(float(i) * 2.0 + 1.0, float(j) * 2.0 + 1.0);
      s += dot(texture2D(uTex, p / uSrcSize).rgb, W);
    }
  }
  gl_FragColor = vec4(s / 16.0, 0.0, 0.0, 1.0);
}
"""

    private const val BLUR = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uStep;
varying vec2 vTexSamplingCoord;
void main() {
  float s = 0.0;
  for (int k = -4; k <= 4; k++) {
    s += (5.0 - abs(float(k))) * texture2D(uTex, vTexSamplingCoord + float(k) * uStep).r;
  }
  gl_FragColor = vec4(s / 25.0, 0.0, 0.0, 1.0);
}
"""

    private const val UPSCALE = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uSrcSize;
varying vec2 vTexSamplingCoord;
vec4 cr(float t) {
  float t2 = t * t;
  float t3 = t2 * t;
  return vec4((-t3 + 2.0 * t2 - t) * 0.5, (3.0 * t3 - 5.0 * t2 + 2.0) * 0.5, (-3.0 * t3 + 4.0 * t2 + t) * 0.5, (t3 - t2) * 0.5);
}
vec3 row(float y, float x0, vec4 wx) {
  return wx.x * texture2D(uTex, vec2(x0 - 0.5, y) / uSrcSize).rgb
       + wx.y * texture2D(uTex, vec2(x0 + 0.5, y) / uSrcSize).rgb
       + wx.z * texture2D(uTex, vec2(x0 + 1.5, y) / uSrcSize).rgb
       + wx.w * texture2D(uTex, vec2(x0 + 2.5, y) / uSrcSize).rgb;
}
void main() {
  vec2 p = vTexSamplingCoord * uSrcSize - 0.5;
  vec2 i = floor(p);
  vec2 t = p - i;
  vec4 wx = cr(t.x);
  vec4 wy = cr(t.y);
  vec3 c = wy.x * row(i.y - 0.5, i.x, wx)
         + wy.y * row(i.y + 0.5, i.x, wx)
         + wy.z * row(i.y + 1.5, i.x, wx)
         + wy.w * row(i.y + 2.5, i.x, wx);
  gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

    private const val FINISH = """
precision highp float;
uniform sampler2D uTex;
uniform sampler2D uWide;
uniform vec2 uTexel;
uniform float uAmount;
uniform float uOver;
uniform float uClarity;
uniform float uFlatLow;
uniform float uFlatHigh;
varying vec2 vTexSamplingCoord;
const vec3 W = vec3(0.299, 0.587, 0.114);
float bw(int k) {
  float a = abs(float(k));
  return a < 0.5 ? 6.0 : (a < 1.5 ? 4.0 : 1.0);
}
void main() {
  vec4 c = texture2D(uTex, vTexSamplingCoord);
  float y = dot(c.rgb, W);
  float blur = 0.0;
  float mn = 1.0;
  float mx = 0.0;
  for (int j = -2; j <= 2; j++) {
    for (int i = -2; i <= 2; i++) {
      float l = dot(texture2D(uTex, vTexSamplingCoord + vec2(float(i), float(j)) * uTexel).rgb, W);
      blur += bw(i) * bw(j) * l;
      if (i >= -1 && i <= 1 && j >= -1 && j <= 1) {
        mn = min(mn, l);
        mx = max(mx, l);
      }
    }
  }
  blur /= 256.0;
  float range = mx - mn;
  float g = smoothstep(uFlatLow, uFlatHigh, range) * uAmount;
  float s = clamp(y + g * (y - blur), mn - uOver * range, mx + uOver * range);
  float t = y * 2.0 - 1.0;
  s += uClarity * (y - texture2D(uWide, vTexSamplingCoord).r) * (1.0 - t * t);
  gl_FragColor = vec4(clamp(c.rgb + (s - y), 0.0, 1.0), 1.0);
}
"""
}
