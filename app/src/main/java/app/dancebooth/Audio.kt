package app.dancebooth

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Decoding the user's song, finding its tempo, and putting it under the finished video. All on the phone. */
object Audio {

    class Pcm(val samples: ShortArray, val sampleRate: Int, val channels: Int)

    /** Decodes up to [lengthUs] of audio starting at [startUs] into 16-bit PCM (at most 2 channels). */
    fun decode(ctx: Context, uri: Uri, startUs: Long, lengthUs: Long): Pcm {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IllegalArgumentException("That file has no audio in it.")
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fmt, null, null, 0)
        dec.start()

        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var out = ShortArray(0)
        var used = 0
        var wantFrames = -1L
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var done = false
        val deadline = System.currentTimeMillis() + 60_000

        try {
            while (!done && System.currentTimeMillis() < deadline) {
                if (!inDone) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = dec.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance()
                        }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    dec.outputFormat.let {
                        sr = it.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        ch = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                } else if (o >= 0) {
                    if (info.size > 0 && info.presentationTimeUs >= startUs - 30_000) {
                        if (wantFrames < 0) {
                            wantFrames = lengthUs * sr / 1_000_000
                            out = ShortArray((wantFrames * min(ch, 2)).toInt().coerceAtLeast(1))
                        }
                        val sb = dec.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }
                            .slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frames = sb.remaining() / ch
                        val keep = min(ch, 2)
                        for (f in 0 until frames) {
                            if (used + keep > out.size) { done = true; break }
                            for (c in 0 until keep) out[used + c] = sb.get(f * ch + c)
                            used += keep
                        }
                    }
                    dec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
        } finally {
            dec.stop(); dec.release(); ex.release()
        }
        if (used == 0) throw IllegalArgumentException("Couldn't read that part of the song. Try an earlier start point.")
        return Pcm(out.copyOf(used), sr, min(ch, 2))
    }

    /** Rough tempo in beats per minute from onset strength autocorrelation, or null if unclear. */
    fun estimateBpm(pcm: Pcm): Int? {
        val hop = 512
        val frames = pcm.samples.size / pcm.channels / hop
        if (frames < 64) return null
        val energy = DoubleArray(frames)
        for (f in 0 until frames) {
            var s = 0.0
            val base = f * hop * pcm.channels
            for (k in 0 until hop * pcm.channels) s += abs(pcm.samples[base + k].toDouble())
            energy[f] = s
        }
        val onset = DoubleArray(frames) { i -> if (i == 0) 0.0 else (energy[i] - energy[i - 1]).coerceAtLeast(0.0) }
        val fps = pcm.sampleRate.toDouble() / hop
        var bestLag = -1; var best = 0.0
        val minLag = (fps * 60 / 180).toInt().coerceAtLeast(1)
        val maxLag = (fps * 60 / 70).toInt()
        for (lag in minLag..maxLag) {
            var s = 0.0
            for (i in 0 until frames - lag) s += onset[i] * onset[i + lag]
            if (s > best) { best = s; bestLag = lag }
        }
        if (bestLag <= 0) return null
        var bpm = 60 * fps / bestLag
        while (bpm < 80) bpm *= 2
        while (bpm > 165) bpm /= 2
        return bpm.roundToInt()
    }

    /** Writes [out]: the video track of [video] with [pcm] encoded as AAC under it, faded at both ends. */
    fun mux(video: File, pcm: Pcm, out: File) {
        val vex = MediaExtractor()
        vex.setDataSource(video.path)
        val vTrack = (0 until vex.trackCount).first {
            vex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        vex.selectTrack(vTrack)
        val vFmt = vex.getTrackFormat(vTrack)
        val durUs = if (vFmt.containsKey(MediaFormat.KEY_DURATION)) vFmt.getLong(MediaFormat.KEY_DURATION) else 10_000_000L

        // Trim the song to the video and fade it.
        val ch = pcm.channels
        val frames = min(pcm.samples.size / ch.toLong(), durUs * pcm.sampleRate / 1_000_000).toInt()
        val samples = pcm.samples.copyOf(frames * ch)
        val fadeIn = (pcm.sampleRate * 0.05).toInt()
        val fadeOut = (pcm.sampleRate * 1.5).toInt().coerceAtMost(frames / 3)
        for (f in 0 until frames) {
            val g = when {
                f < fadeIn -> f.toDouble() / fadeIn
                f > frames - fadeOut -> (frames - f).toDouble() / fadeOut
                else -> 1.0
            }
            if (g < 1.0) for (c in 0 until ch) samples[f * ch + c] = (samples[f * ch + c] * g).toInt().toShort()
        }

        // Encode to AAC, keeping the packets in memory (a few hundred KB at most).
        val aFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.sampleRate, ch).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(aFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val packets = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
        var encOut: MediaFormat? = null
        var pos = 0
        var inDone = false
        val info = MediaCodec.BufferInfo()
        try {
            while (true) {
                if (!inDone) {
                    val i = enc.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = enc.getInputBuffer(i)!!
                        buf.clear()
                        val n = min(buf.capacity() / 2 / ch * ch, samples.size - pos)
                        val pts = (pos / ch).toLong() * 1_000_000 / pcm.sampleRate
                        if (n <= 0) {
                            enc.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, pos, n)
                            enc.queueInputBuffer(i, 0, n * 2, pts, 0)
                            pos += n
                        }
                    }
                }
                val o = enc.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    encOut = enc.outputFormat
                } else if (o >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                        val b = ByteArray(info.size)
                        enc.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }.get(b)
                        packets.add(b to MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) })
                    }
                    enc.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            enc.stop(); enc.release()
        }

        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            if (vFmt.containsKey("rotation-degrees")) muxer.setOrientationHint(vFmt.getInteger("rotation-degrees"))
            val vi = muxer.addTrack(vFmt)
            val ai = muxer.addTrack(encOut ?: throw IllegalStateException("Audio encoder gave no format"))
            muxer.start()
            val maxIn = if (vFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) vFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 4 shl 20
            val buf = ByteBuffer.allocate(maxIn.coerceAtLeast(1 shl 20))
            val vInfo = MediaCodec.BufferInfo()
            while (true) {
                val n = vex.readSampleData(buf, 0)
                if (n < 0) break
                val key = vex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                vInfo.set(0, n, vex.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(vi, buf, vInfo)
                vex.advance()
            }
            for ((bytes, pInfo) in packets) {
                if (pInfo.presentationTimeUs > durUs) break
                pInfo.flags = pInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                muxer.writeSampleData(ai, ByteBuffer.wrap(bytes), pInfo)
            }
            muxer.stop()
        } finally {
            muxer.release(); vex.release()
        }
    }
}
