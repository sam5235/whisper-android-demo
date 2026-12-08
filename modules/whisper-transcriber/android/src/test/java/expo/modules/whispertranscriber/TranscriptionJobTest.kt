package expo.modules.whispertranscriber

import expo.modules.whispertranscriber.store.CheckpointStore
import expo.modules.whispertranscriber.store.TranscriptFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TranscriptionJobTest {
  @get:Rule val tmp = TemporaryFolder()

  /** Each sample's value is its absolute time in seconds, so window[0] tells where a window starts. */
  class FakeSource(seconds: Double) : AudioSource {
    private val total = (seconds * 16_000).toLong()
    private var pos = 0L
    val seeks = ArrayList<Long>()
    override val durationUs = total * 1_000_000 / 16_000
    override fun seekTo(us: Long) { seeks.add(us); pos = us * 16_000 / 1_000_000 }
    override fun read(dest: FloatArray, off: Int, len: Int): Int {
      if (pos >= total) return -1
      val n = minOf(len.toLong(), total - pos).toInt()
      for (i in 0 until n) dest[off + i] = (pos + i) / 16_000f
      pos += n
      return n
    }
    override fun close() {}
  }

  /** By default "seek" is the last segment's end, or the whole window when there are none. */
  class FakeTranscriber(
    private val seekUs: ((call: Int, segs: List<Segment>, validUs: Long) -> Long)? = null,
    private val script: (call: Int, startSec: Float) -> List<Segment> = { _, _ -> emptyList() },
  ) : Transcriber {
    val starts = ArrayList<Float>()
    val valids = ArrayList<Int>()
    val windows = ArrayList<FloatArray>()
    override fun transcribe(window: FloatArray, validSamples: Int): TranscribeResult {
      starts.add(window[0]); valids.add(validSamples); windows.add(window)
      val call = starts.size - 1
      val segs = script(call, window[0])
      val validUs = validSamples * 1_000_000L / 16_000
      return TranscribeResult(segs, seekUs?.invoke(call, segs, validUs) ?: validUs)
    }
  }

  private val transcriptFile get() = File(tmp.root, "transcript.jsonl")
  private fun job(
    source: AudioSource, t: Transcriber, store: CheckpointStore = CheckpointStore(tmp.root),
    fileKey: String = "book", stopAfter: Int = Int.MAX_VALUE,
    transcript: TranscriptFile = TranscriptFile(transcriptFile),
  ): TranscriptionJob {
    var windows = 0
    return TranscriptionJob(source, t, transcript, store, fileKey, "base",
      onProgress = { windows++ }, shouldStop = { windows >= stopAfter })
  }

  private fun oneSegmentPerWindow() = FakeTranscriber(script = { _, start -> listOf(Segment(0, 1_000_000, "w@${start.toInt()}")) })

  @Test fun processesWholeFileInWindows() {
    val t = FakeTranscriber()
    assertEquals(JobResult.COMPLETED, job(FakeSource(95.0), t).run())
    assertEquals(listOf(0f, 30f, 60f, 90f), t.starts)
    assertTrue(CheckpointStore(tmp.root).load()!!.done)
  }

  @Test fun lastPartialWindowIsZeroPadded() {
    val t = FakeTranscriber()
    job(FakeSource(95.0), t).run()
    assertEquals(80_000, t.valids[3])
    val w = t.windows[3]
    for (i in 80_000 until w.size) assertEquals(0f, w[i], 0f)
  }

  @Test fun advancesToTranscriberSeek() {
    val t = FakeTranscriber(seekUs = { call, _, v -> if (call == 0) 7_000_000 else v })
    job(FakeSource(70.0), t).run()
    assertEquals("no 10 s floor any more", 7f, t.starts[1], 0.001f)
  }

  @Test fun tinySeekStillAdvancesOneSecond() {
    val t = FakeTranscriber(seekUs = { call, _, v -> if (call == 0) 0 else v })
    job(FakeSource(70.0), t).run()
    assertEquals(1f, t.starts[1], 0.001f)
  }

  @Test fun emptyWindowAdvancesFullWindow() {
    val t = FakeTranscriber()
    job(FakeSource(65.0), t).run()
    assertEquals(listOf(0f, 30f, 60f), t.starts)
  }

  @Test fun resumesFromCheckpoint() {
    val t1 = oneSegmentPerWindow()
    assertEquals(JobResult.STOPPED, job(FakeSource(100.0), t1, stopAfter = 2).run())
    val t2 = oneSegmentPerWindow()
    assertEquals(JobResult.COMPLETED, job(FakeSource(100.0), t2).run())
    assertEquals(60f, t2.starts[0], 0f)
    val texts = TranscriptFile(transcriptFile).readPage(0, 100).map { it.text }
    assertEquals(listOf("w@0", "w@30", "w@60", "w@90"), texts)
  }

  @Test fun crashAfterAppendBeforeCheckpointHasNoDuplicates() {
    class Killed : RuntimeException()
    val crashing = object : CheckpointStore(tmp.root) {
      var saves = 0
      override fun save(cp: Checkpoint) { if (++saves == 2) throw Killed(); super.save(cp) }
    }
    try { job(FakeSource(100.0), oneSegmentPerWindow(), store = crashing).run() } catch (_: Killed) {}
    val t2 = oneSegmentPerWindow()
    job(FakeSource(100.0), t2).run()
    assertEquals(30f, t2.starts[0], 0f) // window 2 redone once
    val texts = TranscriptFile(transcriptFile).readPage(0, 100).map { it.text }
    assertEquals(listOf("w@0", "w@30", "w@60", "w@90"), texts)
  }

  @Test fun mismatchedFileKeyStartsFresh() {
    job(FakeSource(100.0), oneSegmentPerWindow(), fileKey = "other", stopAfter = 2).run()
    val t2 = oneSegmentPerWindow()
    job(FakeSource(100.0), t2, fileKey = "book").run()
    assertEquals(0f, t2.starts[0], 0f)
    assertEquals(listOf("w@0", "w@30", "w@60", "w@90"), TranscriptFile(transcriptFile).readPage(0, 100).map { it.text })
  }

  @Test fun writeFailureStopsWithoutAdvancingCheckpoint() {
    job(FakeSource(100.0), oneSegmentPerWindow(), stopAfter = 1).run()
    val before = CheckpointStore(tmp.root).load()
    val broken = TranscriptFile(tmp.newFolder("is-a-directory"))
    val j = job(FakeSource(100.0), oneSegmentPerWindow(), transcript = broken)
    assertEquals(JobResult.FAILED, j.run())
    assertTrue("the error reaches the user", !j.lastError.isNullOrBlank())
    assertEquals(before, CheckpointStore(tmp.root).load())
  }

  @Test fun reusesOneWindowBuffer() {
    val t = FakeTranscriber()
    job(FakeSource(95.0), t).run()
    for (w in t.windows) assertSame(t.windows[0], w)
  }

  @Test fun exactMultipleOfWindowCompletes() {
    val t = FakeTranscriber()
    assertEquals(JobResult.COMPLETED, job(FakeSource(60.0), t).run())
    assertEquals(listOf(0f, 30f), t.starts)
    assertTrue(CheckpointStore(tmp.root).load()!!.done)
  }

  @Test fun completedJobDoesNothing() {
    job(FakeSource(40.0), FakeTranscriber()).run()
    val t2 = FakeTranscriber()
    assertEquals(JobResult.COMPLETED, job(FakeSource(40.0), t2).run())
    assertFalse(t2.starts.isNotEmpty())
  }

  @Test fun fileKeyIsStable() {
    assertEquals(fileKey("a.m4a", 10), fileKey("a.m4a", 10))
    assertTrue(fileKey("a.m4a", 10) != fileKey("a.m4a", 11))
    assertEquals(64, fileKey("a.m4a", 10).length)
  }
}
