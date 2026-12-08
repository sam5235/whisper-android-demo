package expo.modules.whispertranscriber

/** A transcribed span. Times are microseconds. */
data class Segment(val startUs: Long, val endUs: Long, val text: String)

/** Saved after each window's text is on disk; the job resumes from here. */
data class Checkpoint(
  val fileKey: String,
  val modelId: String,
  val offsetUs: Long,
  val segmentCount: Long,
  val transcriptBytes: Long,
  val done: Boolean,
)

/** Streaming 16 kHz mono float audio. */
interface AudioSource {
  val durationUs: Long
  fun seekTo(us: Long)
  /** Returns the number of samples read, or -1 at end of stream. */
  fun read(dest: FloatArray, off: Int, len: Int): Int
  fun close()
}

/**
 * One window's result. Segment times are relative to the window start. [seekUs] is where the
 * next window should start: the end of the last finished segment (an unfinished tail is dropped
 * and transcribed again in the next window), or the whole window.
 */
data class TranscribeResult(val segments: List<Segment>, val seekUs: Long)

/** Turns one 30 s window into segments. */
interface Transcriber {
  fun transcribe(window: FloatArray, validSamples: Int): TranscribeResult
}

data class Progress(val offsetUs: Long, val durationUs: Long, val segmentCount: Long, val windowMillis: Long)

enum class JobResult { COMPLETED, STOPPED, FAILED }

/** Identifies a picked file across app restarts. */
fun fileKey(name: String, sizeBytes: Long): String =
  java.security.MessageDigest.getInstance("SHA-256")
    .digest("$name:$sizeBytes".toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

/**
 * Transcribes [source] 30 seconds at a time into [transcript], resumable after any kill.
 *
 * Order per window: (1) append the window's segments and fsync, (2) save the checkpoint.
 * A kill between the two is safe: on resume the transcript is truncated back to the last
 * checkpoint's length and that window is redone once.
 */
class TranscriptionJob(
  private val source: AudioSource,
  private val transcriber: Transcriber,
  private val transcript: expo.modules.whispertranscriber.store.TranscriptFile,
  private val store: expo.modules.whispertranscriber.store.CheckpointStore,
  private val fileKey: String,
  private val modelId: String,
  private val onProgress: (Progress) -> Unit,
  private val shouldStop: () -> Boolean,
) {
  companion object {
    const val SAMPLE_RATE = 16_000
    const val WINDOW_SAMPLES = 30 * SAMPLE_RATE
    private const val MIN_ADVANCE_US = 1_000_000L
    private fun samplesToUs(n: Int) = n * 1_000_000L / SAMPLE_RATE
  }

  private val window = FloatArray(WINDOW_SAMPLES)

  /** Why the last run returned FAILED, for the user. */
  var lastError: String? = null
    private set

  fun run(): JobResult {
    try {
      var offset: Long
      var count: Long
      val cp = store.load()
      if (cp == null || cp.fileKey != fileKey || cp.modelId != modelId) {
        transcript.truncateTo(0)
        offset = 0; count = 0
      } else if (cp.done) {
        return JobResult.COMPLETED
      } else {
        transcript.truncateTo(cp.transcriptBytes)
        offset = cp.offsetUs; count = cp.segmentCount
      }
      if (offset > 0) source.seekTo(offset)

      while (true) {
        if (shouldStop()) return JobResult.STOPPED
        val valid = fill()
        val eof = valid < WINDOW_SAMPLES
        if (valid == 0) {
          store.save(Checkpoint(fileKey, modelId, offset, count, transcript.length(), done = true))
          return JobResult.COMPLETED
        }
        val t0 = System.nanoTime()
        val result = transcriber.transcribe(window, valid)
        val segs = result.segments
        val validUs = samplesToUs(valid)
        val advance = if (eof) validUs else result.seekUs.coerceIn(MIN_ADVANCE_US, validUs)

        val bytes = transcript.append(segs, offset)                                    // 1. text on disk
        count += segs.size
        store.save(Checkpoint(fileKey, modelId, offset + advance, count, bytes, done = eof)) // 2. then the checkpoint
        if (advance < validUs) source.seekTo(offset + advance)
        offset += advance
        onProgress(Progress(offset, source.durationUs, count, (System.nanoTime() - t0) / 1_000_000))
        if (eof) return JobResult.COMPLETED
      }
    } catch (e: java.io.IOException) {
      lastError = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
      return JobResult.FAILED
    }
  }

  /** Fills the reused window from the source, zero-padding the tail; returns valid samples. */
  private fun fill(): Int {
    var n = 0
    while (n < WINDOW_SAMPLES) {
      val r = source.read(window, n, WINDOW_SAMPLES - n)
      if (r < 0) break
      n += r
    }
    if (n < WINDOW_SAMPLES) java.util.Arrays.fill(window, n, WINDOW_SAMPLES, 0f)
    return n
  }
}
