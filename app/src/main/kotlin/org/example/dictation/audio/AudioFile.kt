// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/** Decodes the audio track of any file Android can play, a little at a time. */
class AudioFile(context: Context, uri: Uri) : PcmSource {
    private val extractor = MediaExtractor()
    private var codec: MediaCodec? = null
    private var rate = 0
    private var channels = 1
    private var float = false
    private var resampler: Resampler? = null
    private var inputDone = false
    private var outputDone = false
    private val info = MediaCodec.BufferInfo()
    private val out = ByteArrayOutputStream()

    init {
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("no audio track")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            describe(format)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            if (mime != MediaFormat.MIMETYPE_AUDIO_RAW) {
                codec = MediaCodec.createDecoderByType(mime).also {
                    it.configure(format, null, null, 0)
                    it.start()
                }
            }
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun describe(format: MediaFormat) {
        val newRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        if (newRate != rate) resampler = null
        rate = newRate
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        float = encoding == AudioFormat.ENCODING_PCM_FLOAT
        if (!float && encoding != AudioFormat.ENCODING_PCM_16BIT) throw IOException("unsupported sample format")
    }

    private fun emit(data: ByteBuffer?, last: Boolean = false) {
        val samples = data?.let { Pcm.mono(it, channels, float) } ?: FloatArray(0)
        val converter = resampler ?: Resampler(rate, 16_000).also { resampler = it }
        out.write(Pcm.toBytes(converter.process(samples, last)))
    }

    private fun finish() {
        emit(null, last = true)
        outputDone = true
    }

    override fun read(): ByteArray {
        out.reset()
        var idle = 0
        while (out.size() < 32_000 && !outputDone) {
            val moved = codec?.let(::decode) ?: copyRaw()
            idle = if (moved) 0 else idle + 1
            if (idle > 500) throw IOException("the decoder stopped responding")
        }
        return out.toByteArray()
    }

    private fun copyRaw(): Boolean {
        val data = ByteBuffer.allocateDirect(64 * 1024)
        val size = extractor.readSampleData(data, 0)
        if (size < 0) {
            finish()
        } else {
            data.limit(size)
            emit(data)
            extractor.advance()
        }
        return true
    }

    private fun decode(codec: MediaCodec): Boolean {
        var moved = false
        if (!inputDone) {
            val index = codec.dequeueInputBuffer(5_000)
            if (index >= 0) {
                val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                if (size < 0) {
                    codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
                moved = true
            }
        }
        val index = codec.dequeueOutputBuffer(info, 5_000)
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            describe(codec.outputFormat)
            moved = true
        } else if (index >= 0) {
            val data = codec.getOutputBuffer(index)!!
            data.limit(info.offset + info.size)
            data.position(info.offset)
            if (info.size > 0) emit(data)
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finish()
            moved = true
        }
        return moved
    }

    override fun close() {
        codec?.release()
        codec = null
        extractor.release()
    }
}
