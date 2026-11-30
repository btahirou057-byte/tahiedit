package com.tahiedit.app.engine

/**
 * Colour filters expressed as affine RGB matrices (3 rows × [r, g, b, offset], offsets in 0..1).
 * The same matrix feeds Media3's [androidx.media3.effect.RgbMatrix] for preview/export and
 * Compose's ColorMatrix for the filter thumbnails.
 */
object Filters {

    class Filter(val id: String, val name: String, val m: FloatArray)

    private val identity = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
    )

    /** a ∘ b : apply b first, then a. */
    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(12)
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                o[r * 4 + c] = a[r * 4] * b[c] + a[r * 4 + 1] * b[4 + c] + a[r * 4 + 2] * b[8 + c]
            }
            o[r * 4 + 3] = a[r * 4] * b[3] + a[r * 4 + 1] * b[7] + a[r * 4 + 2] * b[11] + a[r * 4 + 3]
        }
        return o
    }

    fun saturation(s: Float): FloatArray {
        val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
        return floatArrayOf(
            lr * (1 - s) + s, lg * (1 - s), lb * (1 - s), 0f,
            lr * (1 - s), lg * (1 - s) + s, lb * (1 - s), 0f,
            lr * (1 - s), lg * (1 - s), lb * (1 - s) + s, 0f,
        )
    }

    fun contrast(c: Float): FloatArray {
        val o = 0.5f * (1 - c)
        return floatArrayOf(c, 0f, 0f, o, 0f, c, 0f, o, 0f, 0f, c, o)
    }

    fun scale(r: Float, g: Float, b: Float, offR: Float = 0f, offG: Float = 0f, offB: Float = 0f) =
        floatArrayOf(r, 0f, 0f, offR, 0f, g, 0f, offG, 0f, 0f, b, offB)

    private val sepia = floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f,
        0.349f, 0.686f, 0.168f, 0f,
        0.272f, 0.534f, 0.131f, 0f,
    )

    val all: List<Filter> = listOf(
        Filter("none", "Original", identity),
        Filter("vivid", "Éclat", mul(contrast(1.12f), saturation(1.45f))),
        Filter("warm", "Soleil", mul(scale(1.08f, 1.0f, 0.86f, 0.03f, 0.01f, 0f), saturation(1.1f))),
        Filter("cool", "Glacier", mul(scale(0.9f, 1.0f, 1.12f, 0f, 0.01f, 0.03f), saturation(0.95f))),
        Filter("bw", "Noir & Blanc", mul(contrast(1.15f), saturation(0f))),
        Filter("sepia", "Sépia", sepia),
        Filter("vintage", "Vintage", mul(scale(1.0f, 0.95f, 0.8f, 0.06f, 0.05f, 0.04f), mul(contrast(0.88f), saturation(0.7f)))),
        Filter("cinema", "Cinéma", mul(floatArrayOf(
            1.08f, 0.0f, -0.06f, 0.0f,
            -0.03f, 1.02f, 0.0f, 0.0f,
            -0.1f, 0.04f, 1.12f, 0.02f,
        ), contrast(1.12f))),
        Filter("fade", "Pastel", mul(contrast(0.78f), mul(saturation(0.8f), scale(1f, 1f, 1f, 0.04f, 0.04f, 0.05f)))),
        Filter("night", "Nuit", mul(scale(0.75f, 0.85f, 1.1f, 0f, 0f, 0.04f), contrast(1.1f))),
        Filter("rose", "Rosé", mul(scale(1.08f, 0.94f, 1.0f, 0.04f, 0f, 0.03f), saturation(1.05f))),
        Filter("gold", "Doré", mul(scale(1.1f, 1.02f, 0.72f, 0.04f, 0.02f, 0f), contrast(1.06f))),
        Filter("drama", "Dramatique", mul(contrast(1.4f), saturation(0.75f))),
        Filter("mono_blue", "Bleu nuit", mul(scale(0.55f, 0.75f, 1.15f), saturation(0f))),
        Filter("film", "Pellicule", mul(scale(1.02f, 1.0f, 0.95f, 0.05f, 0.04f, 0.03f), mul(contrast(1.05f), saturation(0.85f)))),
        Filter("pop", "Pop", mul(contrast(1.2f), saturation(1.8f))),
    )

    fun byId(id: String): Filter = all.firstOrNull { it.id == id } ?: all[0]

    fun temperature(t: Float): FloatArray =
        if (t >= 0) scale(1f + 0.12f * t, 1f + 0.02f * t, 1f - 0.18f * t) else scale(1f + 0.15f * t, 1f, 1f - 0.15f * t)

    /** Media3 RgbMatrix: 4x4 column-major, applied to (r, g, b, 1). */
    fun toGl(m: FloatArray): FloatArray = floatArrayOf(
        m[0], m[4], m[8], 0f,
        m[1], m[5], m[9], 0f,
        m[2], m[6], m[10], 0f,
        m[3], m[7], m[11], 1f,
    )

    /** Compose / android ColorMatrix: 4x5 row-major, offsets in 0..255. */
    fun toColorMatrix(m: FloatArray): FloatArray = floatArrayOf(
        m[0], m[1], m[2], 0f, m[3] * 255f,
        m[4], m[5], m[6], 0f, m[7] * 255f,
        m[8], m[9], m[10], 0f, m[11] * 255f,
        0f, 0f, 0f, 1f, 0f,
    )

    fun isIdentity(m: FloatArray) = m.contentEquals(identity)
}
