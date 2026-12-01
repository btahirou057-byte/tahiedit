package com.tahiedit.app.engine

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect

/**
 * Frames a clip into the output size (like Presentation "fit") and fills the empty bands with
 * either a solid colour or a blurred, zoomed copy of the same frame.
 */
class CanvasEffect(
    private val outWidth: Int,
    private val outHeight: Int,
    private val blurMode: Boolean,
    private val color: Int,
    private val blur: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram =
        CanvasShaderProgram(outWidth, outHeight, blurMode, color, blur, useHdr)
}

private class CanvasShaderProgram(
    private val outW: Int,
    private val outH: Int,
    private val blurMode: Boolean,
    private val color: Int,
    private val blur: Float,
    useHdr: Boolean,
) : BaseGlShaderProgram(useHdr, 1) {

    private val program: GlProgram = try {
        GlProgram(VERTEX, FRAGMENT)
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }
    private var inW = 1
    private var inH = 1

    init {
        program.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        inW = inputWidth
        inH = inputHeight
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val inAspect = inW.toFloat() / inH
            val outAspect = outW.toFloat() / outH
            // Size of the fitted picture in output uv, and of the "cover" crop in input uv.
            val fit = if (inAspect > outAspect) floatArrayOf(1f, outAspect / inAspect) else floatArrayOf(inAspect / outAspect, 1f)
            val fill = if (inAspect > outAspect) floatArrayOf(outAspect / inAspect, 1f) else floatArrayOf(1f, inAspect / outAspect)
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatsUniform("uFit", fit)
            program.setFloatsUniform("uFill", fill)
            program.setFloatUniform("uBlurMode", if (blurMode) 1f else 0f)
            program.setFloatUniform("uRadius", 0.01f + blur * 0.05f)
            program.setFloatsUniform(
                "uColor",
                floatArrayOf(((color shr 16) and 0xFF) / 255f, ((color shr 8) and 0xFF) / 255f, (color and 0xFF) / 255f),
            )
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

    companion object {
        private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTex;
void main() {
  gl_Position = aFramePosition;
  vTex = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""
        private const val FRAGMENT = """
precision mediump float;
uniform sampler2D uTexSampler;
uniform vec2 uFit;
uniform vec2 uFill;
uniform float uBlurMode;
uniform float uRadius;
uniform vec3 uColor;
varying vec2 vTex;

void main() {
  vec2 d = vTex - 0.5;
  if (abs(d.x) <= uFit.x * 0.5 && abs(d.y) <= uFit.y * 0.5) {
    gl_FragColor = texture2D(uTexSampler, d / uFit + 0.5);
    return;
  }
  if (uBlurMode < 0.5) {
    gl_FragColor = vec4(uColor, 1.0);
    return;
  }
  // Blurred "cover" copy: golden-angle spiral of samples.
  vec2 c = d * uFill + 0.5;
  vec3 acc = vec3(0.0);
  float total = 0.0;
  for (int i = 0; i < 32; i++) {
    float fi = float(i);
    float r = sqrt((fi + 0.5) / 32.0) * uRadius;
    float a = fi * 2.39996;
    vec2 p = clamp(c + vec2(cos(a), sin(a)) * r, 0.0, 1.0);
    acc += texture2D(uTexSampler, p).rgb;
    total += 1.0;
  }
  gl_FragColor = vec4(acc / total * 0.8, 1.0);
}
"""
    }
}
