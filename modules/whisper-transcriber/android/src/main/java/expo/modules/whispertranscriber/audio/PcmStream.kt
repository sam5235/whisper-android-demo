package expo.modules.whispertranscriber.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import expo.modules.whispertranscriber.AudioSource
import java.io.Closeable
import java.io.IOException
import java.nio.ByteOrder

/**
 * Streams any audio file Android can decode as 16 kHz mono floats.
 * Never holds more than a few codec buffers of audio at once; every buffer is reused.
 */
class PcmStream(context: Context, uri: Uri) : AudioSource, Closeable {
  private val extractor = MediaExtractor()
  private val format: MediaFormat
  private var codec: MediaCodec
  private var inRate: Int
  private var channels: Int
  private var pcmFloat = false
  override val durationUs: Long

  private var resampler: Resampler
  private val ready = FloatArrayBuilder(16_384)
  private var mono = FloatArray(8_192)
  private val info = MediaCodec.BufferInfo()
  private var inputDone = false
  private var outputDone = false
  private var discardUntilUs = -1L
  /** End of the last audio the decoder gave us: where to restart a wedged decoder. */
  private var decodedUntilUs = 0L
  private val watch = StallWatch(STALL_MS)

  init {
    extractor.setDataSource(context, uri, null)
    val track = (0 until extractor.trackCount).firstOrNull {
      extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
    } ?: throw IllegalArgumentException("no audio track in $uri")
    extractor.selectTrack(track)
    format = extractor.getTrackFormat(track)
    inRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
    codec = newCodec()
    resampler = Resampler(inRate)
  }

  private fun newCodec(): MediaCodec =
    MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply {
      configure(format, null, null, 0)
      start()
    }

  override fun seekTo(us: Long) {
    extractor.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    if (runCatching { codec.flush() }.isFailure) replaceCodec() // the old one is already broken
    ready.clear()
    restartAt(us)
  }

  private fun replaceCodec() {
    runCatching { codec.stop() }
    runCatching { codec.release() }
    codec = newCodec()
  }

  /** Replace a decoder that stalled or threw and carry on from the last audio it produced. */
  private fun rebuildCodec(cause: Throwable? = null) {
    Log.w("PcmStream", "replacing audio decoder at ${decodedUntilUs / 1000} ms, strike ${watch.strikes}", cause)
    if (watch.strikes > MAX_REBUILDS) throw IOException("Audio decoder stopped working", cause)
    replaceCodec()
    extractor.seekTo(decodedUntilUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    restartAt(decodedUntilUs) // keep `ready`: it is audio from before the stall
  }

  private fun restartAt(us: Long) {
    resampler.reset()
    inputDone = false
    outputDone = false
    discardUntilUs = us
    decodedUntilUs = us
    watch.restartClock()
  }

  override fun read(dest: FloatArray, off: Int, len: Int): Int {
    while (ready.size < len && !outputDone) {
      try {
        decodeStep()
      } catch (e: IllegalStateException) { // includes MediaCodec.CodecException
        watch.failed()
        rebuildCodec(e)
      }
    }
    if (ready.size == 0 && outputDone) return -1
    val n = minOf(len, ready.size)
    System.arraycopy(ready.array, 0, dest, off, n)
    ready.dropFirst(n)
    return n
  }

  private fun decodeStep() {
    if (!inputDone) {
      val inIdx = codec.dequeueInputBuffer(10_000)
      if (inIdx >= 0) {
        val buf = codec.getInputBuffer(inIdx)!!
        val size = extractor.readSampleData(buf, 0)
        if (size < 0) {
          codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
          inputDone = true
        } else {
          codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
          extractor.advance()
        }
      }
    }
    val outIdx = codec.dequeueOutputBuffer(info, 10_000)
    if (outIdx >= 0 || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) watch.restartClock()
    else if (watch.stalled()) { rebuildCodec(); return }
    when {
      outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
        val f = codec.outputFormat
        // HE-AAC files declare the core rate (e.g. 22.05 kHz); the decoder outputs double that.
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          val rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          if (rate != inRate) { inRate = rate; resampler = Resampler(rate) }
        }
        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        pcmFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
          f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
      }
      outIdx >= 0 -> {
        if (info.size > 0) {
          val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.nativeOrder())
          buf.position(info.offset); buf.limit(info.offset + info.size)
          val bytesPerSample = if (pcmFloat) 4 else 2
          val frames = info.size / (bytesPerSample * channels)
          var skip = 0
          if (discardUntilUs >= 0) {
            val skipUs = discardUntilUs - info.presentationTimeUs
            skip = if (skipUs <= 0) 0 else minOf(frames.toLong(), skipUs * inRate / 1_000_000L).toInt()
            if (skip < frames) discardUntilUs = -1
          }
          if (mono.size < frames) mono = FloatArray(frames)
          var count = 0
          for (fr in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) {
              sum += if (pcmFloat) buf.float else buf.short / 32768f
            }
            if (fr >= skip) mono[count++] = sum / channels
          }
          if (count > 0) resampler.process(mono, count, ready)
          val end = info.presentationTimeUs + frames * 1_000_000L / inRate
          // Only audio past the last good point clears strikes, so a bad spot in a file can't retry forever.
          if (end > decodedUntilUs) { decodedUntilUs = end; watch.progressed() }
        }
        codec.releaseOutputBuffer(outIdx, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
      }
    }
  }

  private companion object {
    const val STALL_MS = 10_000L
    const val MAX_REBUILDS = 3
  }

  override fun close() {
    runCatching { codec.stop() }
    codec.release()
    extractor.release()
  }
}
