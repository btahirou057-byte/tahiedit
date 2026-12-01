package com.tahiedit.app.media

import android.content.Context
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max

/** Audio peak envelopes (one value per 20 ms) for drawing waveforms, cached in memory and on disk. */
object Waveforms {
    const val BUCKET_MS = 20
    private const val RATE = 2000
    private val memory = LruCache<String, FloatArray>(24)
    private val lock = Mutex()

    suspend fun peaks(context: Context, uri: String): FloatArray? = withContext(Dispatchers.IO) {
        memory.get(uri)?.let { return@withContext it }
        lock.withLock {
            memory.get(uri)?.let { return@withLock it }
            val dir = File(context.cacheDir, "wave").apply { mkdirs() }
            val f = File(dir, Integer.toHexString(uri.hashCode()) + ".bin")
            val data = if (f.exists()) {
                val bb = ByteBuffer.wrap(f.readBytes())
                FloatArray(bb.remaining() / 4) { bb.float }
            } else {
                val out = ArrayList<Float>()
                val per = RATE * BUCKET_MS / 1000
                var acc = 0f
                var n = 0
                runCatching {
                    AudioDecoder.decode(context, Uri.parse(uri), RATE) { s, count ->
                        for (i in 0 until count) {
                            acc = max(acc, abs(s[i] / 32768f)); n++
                            if (n == per) { out.add(acc); acc = 0f; n = 0 }
                        }
                    }
                }.onFailure { return@withLock null }
                val peak = (out.maxOrNull() ?: 1f).coerceAtLeast(0.05f)
                val arr = FloatArray(out.size) { (out[it] / peak).coerceIn(0f, 1f) }
                val bb = ByteBuffer.allocate(arr.size * 4)
                arr.forEach { bb.putFloat(it) }
                f.writeBytes(bb.array())
                arr
            }
            memory.put(uri, data)
            data
        }
    }
}
