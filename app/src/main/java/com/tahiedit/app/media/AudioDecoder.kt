package com.tahiedit.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams the audio track of any phone file (video or audio) as mono 16-bit PCM at a chosen sample
 * rate. Memory use stays constant whatever the file length, which matters on low-end phones.
 */
object AudioDecoder {

    class NoAudioException : Exception("Ce média ne contient pas de piste audio.")

    /**
     * Decodes [uri] between [startMs] and [endMs] (source time), calling [onChunk] with mono samples
     * at [targetRate] (0 = keep the source rate). Returns the sample rate used.
     */
    fun decode(
        context: Context,
        uri: Uri,
        targetRate: Int = 0,
        startMs: Long = 0,
        endMs: Long = Long.MAX_VALUE,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
        onChunk: (ShortArray, Int) -> Unit,
    ): Int {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                trackIndex = i; format = f; break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release(); throw NoAudioException()
        }
        extractor.selectTrack(trackIndex)
        if (startMs > 0) extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        var srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var outRate = if (targetRate > 0) targetRate else srcRate
        var resampler = Resampler(srcRate, outRate)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        val endUs = if (endMs == Long.MAX_VALUE) Long.MAX_VALUE else endMs * 1000
        val startUs = startMs * 1000
        try {
            while (!outputDone) {
                if (isCancelled()) break
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        val t = extractor.sampleTime
                        if (size < 0 || t > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, t, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        outRate = if (targetRate > 0) targetRate else srcRate
                        resampler = Resampler(srcRate, outRate)
                    }
                    outIndex >= 0 -> {
                        if (info.size > 0 && info.presentationTimeUs >= startUs - 5_000 && info.presentationTimeUs <= endUs) {
                            val out = codec.getOutputBuffer(outIndex)!!
                            out.position(info.offset); out.limit(info.offset + info.size)
                            val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                            val frames = shorts.remaining() / channels
                            val mono = ShortArray(frames)
                            for (i in 0 until frames) {
                                var acc = 0
                                for (c in 0 until channels) acc += shorts.get(i * channels + c)
                                mono[i] = (acc / channels).toShort()
                            }
                            val res = resampler.process(mono)
                            if (res.isNotEmpty()) onChunk(res, res.size)
                            if (durationUs > 0) {
                                val span = (minOf(endUs, durationUs) - startUs).coerceAtLeast(1)
                                onProgress(((info.presentationTimeUs - startUs).toFloat() / span).coerceIn(0f, 1f))
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            extractor.release()
        }
        return outRate
    }

    /**
     * Copies the audio track of [uri] to a 16-bit WAV keeping its channels and sample rate
     * (used to extract the sound of a video).
     */
    fun extractToWav(context: Context, uri: Uri, out: File, isCancelled: () -> Boolean = { false }, onProgress: (Float) -> Unit = {}) {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { extractor.release(); throw NoAudioException() }
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        var srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var writer: WavWriter? = null
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        try {
            while (!isCancelled()) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    srcChannels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    channels = srcChannels.coerceIn(1, 2)
                } else if (o >= 0) {
                    if (info.size > 0) {
                        if (writer == null) writer = WavWriter(out, channels)
                        val b = codec.getOutputBuffer(o)!!
                        b.position(info.offset); b.limit(info.offset + info.size)
                        val sh = b.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = sh.remaining() / srcChannels
                        val samples = ShortArray(frames * channels)
                        for (f in 0 until frames) for (c in 0 until channels) samples[f * channels + c] = sh.get(f * srcChannels + c)
                        writer.write(samples, samples.size)
                        if (durationUs > 0) onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            extractor.release()
            (writer ?: WavWriter(out, channels)).close(rate)
        }
    }

    /** Decodes to a mono 16-bit WAV file. Returns the sample rate. */
    fun decodeToWav(
        context: Context, uri: Uri, out: File, targetRate: Int = 0,
        isCancelled: () -> Boolean = { false }, onProgress: (Float) -> Unit = {},
    ): Int {
        val writer = WavWriter(out, 1)
        var rate = 0
        try {
            rate = decode(context, uri, targetRate, isCancelled = isCancelled, onProgress = onProgress) { s, n ->
                writer.write(s, n)
            }
        } finally {
            writer.close(if (rate > 0) rate else 44100)
        }
        return rate
    }

    /** Linear-interpolation resampler, stateful across chunks. */
    class Resampler(private val inRate: Int, private val outRate: Int) {
        private var pos = 0.0
        private var last: Short = 0
        private val step = inRate.toDouble() / outRate

        fun process(input: ShortArray): ShortArray {
            if (inRate == outRate) return input
            val out = ShortArray((input.size / step).toInt() + 4)
            var n = 0
            // pos is relative to the start of `input`, with index -1 meaning `last`.
            while (n < out.size) {
                val i0 = Math.floor(pos).toInt()
                if (i0 + 1 >= input.size) break
                val frac = pos - i0
                val a = if (i0 < 0) last.toDouble() else input[i0].toDouble()
                val b = input[i0 + 1].toDouble()
                out[n++] = (a + (b - a) * frac).toInt().toShort()
                pos += step
            }
            pos -= input.size
            if (input.isNotEmpty()) last = input[input.size - 1]
            return if (n == out.size) out else out.copyOf(n)
        }
    }
}

/** Minimal streaming WAV (PCM 16-bit) writer. */
class WavWriter(private val file: File, private val channels: Int) {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(0); write(ByteArray(44)) }
    private var dataBytes = 0L
    private var buf = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN)

    fun write(samples: ShortArray, count: Int = samples.size) {
        if (buf.capacity() < count * 2) buf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.clear()
        for (i in 0 until count) buf.putShort(samples[i])
        raf.write(buf.array(), 0, count * 2)
        dataBytes += count * 2
    }

    fun writeFloats(samples: FloatArray, count: Int = samples.size) {
        val s = ShortArray(count) { (samples[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
        write(s, count)
    }

    fun close(sampleRate: Int) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt((36 + dataBytes).toInt()); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(channels.toShort())
        h.putInt(sampleRate); h.putInt(sampleRate * channels * 2); h.putShort((channels * 2).toShort()); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(dataBytes.toInt())
        raf.seek(0); raf.write(h.array()); raf.close()
    }
}

/** Reads a mono 16-bit WAV written by [WavWriter] in chunks. */
class WavReader(file: File) : AutoCloseable {
    private val raf = RandomAccessFile(file, "r")
    val sampleRate: Int
    val channels: Int
    val totalSamples: Long
    private val dataStart: Long

    init {
        val h = ByteArray(12); raf.readFully(h)
        var rate = 44100; var ch = 1; var dataPos = 44L; var dataLen = raf.length() - 44
        // Walk the chunks to find fmt and data.
        var pos = 12L
        while (pos + 8 <= raf.length()) {
            raf.seek(pos)
            val id = ByteArray(4); raf.readFully(id)
            val len = Integer.reverseBytes(raf.readInt()).toLong() and 0xffffffffL
            val name = String(id)
            if (name == "fmt ") {
                val fmt = ByteArray(16); raf.readFully(fmt)
                val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                bb.short; ch = bb.short.toInt(); rate = bb.int
            } else if (name == "data") {
                dataPos = pos + 8; dataLen = minOf(len, raf.length() - dataPos); break
            }
            pos += 8 + len + (len and 1)
        }
        sampleRate = rate; channels = ch; dataStart = dataPos
        totalSamples = dataLen / 2 / ch
        raf.seek(dataStart)
    }

    fun seekToSample(index: Long) = raf.seek(dataStart + index * 2 * channels)

    /** Reads up to [out].size mono samples (channels are averaged). Returns count, or -1 at end. */
    fun read(out: FloatArray): Int {
        val bytes = ByteArray(out.size * 2 * channels)
        val n = raf.read(bytes)
        if (n <= 0) return -1
        val bb = ByteBuffer.wrap(bytes, 0, n).order(ByteOrder.LITTLE_ENDIAN)
        val frames = n / (2 * channels)
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) acc += bb.short / 32768f
            out[i] = acc / channels
        }
        return frames
    }

    override fun close() = raf.close()
}
