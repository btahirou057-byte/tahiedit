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
 * One GPU pass for the "pro" image effects: sharpen (unsharp mask), vignette, film grain,
 * pixelate and chroma key (green-screen background removal, output with alpha).
 */
data class StylizeEffect(
    val sharpen: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val pixelate: Float = 0f,
    val keyEnabled: Boolean = false,
    val keyR: Float = 0f,
    val keyG: Float = 1f,
    val keyB: Float = 0f,
    val keySimilarity: Float = 0.35f,
    val keySmoothness: Float = 0.1f,
) : GlEffect {

    val isActive get() = sharpen > 0.001f || vignette > 0.001f || grain > 0.001f || pixelate > 0.001f || keyEnabled

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram =
        StylizeShaderProgram(this, useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = !isActive
}

private class StylizeShaderProgram(private val fx: StylizeEffect, useHdr: Boolean) :
    BaseGlShaderProgram(useHdr, 1) {

    private val program: GlProgram
    private var width = 1
    private var height = 1

    init {
        try {
            program = GlProgram(VERTEX, FRAGMENT)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        program.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth
        height = inputHeight
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatsUniform("uTexel", floatArrayOf(1f / width, 1f / height))
            program.setFloatUniform("uSharpen", fx.sharpen * 1.6f)
            program.setFloatUniform("uVignette", fx.vignette)
            program.setFloatUniform("uGrain", fx.grain * 0.18f)
            program.setFloatUniform("uSeed", ((presentationTimeUs / 33_333L) % 997L).toFloat() / 997f)
            // Pixel block size: up to 1/25 of the width.
            val block = 1f + fx.pixelate * (width / 25f)
            program.setFloatsUniform("uBlock", floatArrayOf(block / width, block / height))
            program.setFloatUniform("uPixelate", if (fx.pixelate > 0.001f) 1f else 0f)
            program.setFloatUniform("uKey", if (fx.keyEnabled) 1f else 0f)
            program.setFloatsUniform("uKeyColor", floatArrayOf(fx.keyR, fx.keyG, fx.keyB))
            program.setFloatUniform("uSimilarity", fx.keySimilarity)
            program.setFloatUniform("uSmoothness", fx.keySmoothness.coerceAtLeast(0.001f))
            program.setFloatUniform("uAspect", width.toFloat() / height)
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
uniform vec2 uTexel;
uniform float uSharpen;
uniform float uVignette;
uniform float uGrain;
uniform float uSeed;
uniform vec2 uBlock;
uniform float uPixelate;
uniform float uKey;
uniform vec3 uKeyColor;
uniform float uSimilarity;
uniform float uSmoothness;
uniform float uAspect;
varying vec2 vTex;

float rand(vec2 co) {
  return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453);
}

vec2 toCbCr(vec3 c) {
  return vec2(-0.1687 * c.r - 0.3313 * c.g + 0.5 * c.b, 0.5 * c.r - 0.4187 * c.g - 0.0813 * c.b);
}

void main() {
  vec2 uv = vTex;
  if (uPixelate > 0.5) {
    uv = (floor(uv / uBlock) + 0.5) * uBlock;
  }
  vec4 color = texture2D(uTexSampler, uv);
  if (uSharpen > 0.0) {
    vec3 blur = (texture2D(uTexSampler, uv + vec2(uTexel.x, 0.0)).rgb
               + texture2D(uTexSampler, uv - vec2(uTexel.x, 0.0)).rgb
               + texture2D(uTexSampler, uv + vec2(0.0, uTexel.y)).rgb
               + texture2D(uTexSampler, uv - vec2(0.0, uTexel.y)).rgb) * 0.25;
    color.rgb = clamp(color.rgb + (color.rgb - blur) * uSharpen, 0.0, 1.0);
  }
  if (uKey > 0.5) {
    float d = distance(toCbCr(color.rgb), toCbCr(uKeyColor));
    float a = smoothstep(uSimilarity * 0.5, uSimilarity * 0.5 + uSmoothness, d);
    // Remove the key colour spill on edges.
    float spill = 1.0 - a;
    color.rgb = mix(color.rgb, vec3(dot(color.rgb, vec3(0.299, 0.587, 0.114))), spill * 0.6);
    color.a *= a;
    color.rgb *= a;
  }
  if (uVignette > 0.0) {
    vec2 p = (vTex - 0.5) * vec2(uAspect, 1.0);
    float r = length(p) / length(vec2(uAspect, 1.0) * 0.5);
    float v = smoothstep(0.35, 1.05, r);
    color.rgb *= 1.0 - v * uVignette * 0.85;
  }
  if (uGrain > 0.0) {
    float n = rand(vTex * 1000.0 + uSeed * 37.0) - 0.5;
    color.rgb = clamp(color.rgb + n * uGrain, 0.0, 1.0);
  }
  gl_FragColor = color;
}
"""
    }
}
