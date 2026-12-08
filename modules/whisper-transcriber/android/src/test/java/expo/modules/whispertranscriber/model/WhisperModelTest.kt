package expo.modules.whispertranscriber.model

import expo.modules.whispertranscriber.Fixtures
import expo.modules.whispertranscriber.features.LogMel
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Runs the real Whisper base model with desktop ONNX Runtime (same Java API as Android).
 * Needs scripts/download-models.sh base; skipped otherwise.
 */
class WhisperModelTest {
  companion object {
    private val modelDir = File("../../../scripts/.cache/whisper-base")
    private val tinyDir = File("../../../scripts/.cache/whisper-tiny")
    private val cacheDir = File("build/tmp/whisper-opt-cache")
    private var model: WhisperModel? = null

    @BeforeClass @JvmStatic fun load() {
      if (!File(modelDir, "encoder_model_quantized.onnx").exists()) return
      cacheDir.deleteRecursively(); cacheDir.mkdirs()
      model = WhisperModel(modelDir, cacheDir, "base", Fixtures.floats("mel_filters_80x201.bin"), useXnnpack = false)
    }

    @AfterClass @JvmStatic fun close() { model?.close() }

    fun wav16k(name: String): FloatArray {
      val b = ByteBuffer.wrap(Fixtures.bytes(name)).order(ByteOrder.LITTLE_ENDIAN)
      // find the "data" chunk
      var p = 12
      while (p + 8 <= b.limit()) {
        val id = String(Fixtures.bytes(name), p, 4, Charsets.US_ASCII)
        val size = b.getInt(p + 4)
        if (id == "data") {
          val n = size / 2
          return FloatArray(n) { b.getShort(p + 8 + it * 2) / 32768f }
        }
        p += 8 + size + (size and 1)
      }
      error("no data chunk")
    }
  }

  private fun window(samples: FloatArray) = FloatArray(LogMel.WINDOW_SAMPLES).also { samples.copyInto(it) }

  @Test fun transcribesQuickBrownFox() {
    val m = model; assumeTrue("model not downloaded", m != null)
    val audio = wav16k("quick_brown_fox_16k.wav")
    val text = m!!.transcribe(window(audio), audio.size).segments.joinToString(" ") { it.text }.lowercase()
    assertTrue("got: $text", text.contains("quick brown fox"))
  }

  @Test fun tinyModelWorks() {
    assumeTrue("tiny not downloaded", File(tinyDir, "encoder_model_quantized.onnx").exists())
    val dir = File("build/tmp/whisper-opt-cache-tiny").apply { deleteRecursively(); mkdirs() }
    val audio = wav16k("quick_brown_fox_16k.wav")
    val text = WhisperModel(tinyDir, dir, "tiny", Fixtures.floats("mel_filters_80x201.bin"), useXnnpack = false).use {
      it.transcribe(window(audio), audio.size).segments.joinToString(" ") { s -> s.text }.lowercase()
    }
    assertTrue("got: $text", text.contains("brown fox"))
  }

  @Test fun windowBoundaryDropsUnfinishedTailAndSeeksBack() {
    val m = model; assumeTrue("model not downloaded", m != null)
    val audio = wav16k("long_speech_16k.wav")
    assertTrue(audio.size > LogMel.WINDOW_SAMPLES)
    val first = m!!.transcribe(window(audio.copyOf(LogMel.WINDOW_SAMPLES)), LogMel.WINDOW_SAMPLES)
    assertTrue("seek ${first.seekUs}", first.seekUs in 1_000_000..30_000_000)
    for (s in first.segments) assertTrue("segment $s past seek ${first.seekUs}", s.endUs <= first.seekUs)
    val from = (first.seekUs * 16_000 / 1_000_000).toInt()
    val rest = audio.copyOfRange(from, audio.size)
    val second = m.transcribe(window(rest), rest.size)
    val text = (first.segments + second.segments).joinToString(" ") { it.text }.lowercase()
    assertTrue("start missing: $text", text.contains("clocks"))
    assertTrue("end missing: $text", text.contains("green water"))
    assertEquals("boundary words duplicated: $text", 1, Regex("reached the bridge").findAll(text).count())
  }

  @Test fun corruptOptimizedCacheIsReplaced() {
    assumeTrue("model not downloaded", model != null)
    val dir = File("build/tmp/whisper-opt-cache-corrupt").apply { deleteRecursively(); mkdirs() }
    File(dir, WhisperModel.optimizedName(File(modelDir, "encoder_model_quantized.onnx"), "base")).writeText("truncated")
    val audio = wav16k("quick_brown_fox_16k.wav")
    val text = WhisperModel(modelDir, dir, "base", Fixtures.floats("mel_filters_80x201.bin"), useXnnpack = false).use {
      it.transcribe(window(audio), audio.size).segments.joinToString(" ") { s -> s.text }.lowercase()
    }
    assertTrue("got: $text", text.contains("quick brown fox"))
    assertTrue("no temp files left", dir.listFiles()!!.none { it.name.endsWith(".tmp") })
  }

  @Test fun segmentsHaveOrderedTimes() {
    val m = model; assumeTrue("model not downloaded", m != null)
    val audio = wav16k("quick_brown_fox_16k.wav")
    val segs = m!!.transcribe(window(audio), audio.size).segments
    assertTrue(segs.isNotEmpty())
    var prevEnd = 0L
    for (s in segs) {
      assertTrue("bad segment $s", s.startUs in 0 until s.endUs && s.endUs <= 30_000_000 && s.startUs >= prevEnd)
      prevEnd = s.endUs
    }
  }

  @Test fun silenceGivesNoSegmentsAndReturns() {
    val m = model; assumeTrue("model not downloaded", m != null)
    val t0 = System.nanoTime()
    val segs = m!!.transcribe(FloatArray(LogMel.WINDOW_SAMPLES), 0).segments
    val secs = (System.nanoTime() - t0) / 1e9
    assertTrue("took $secs s", secs < 60)
    assertTrue("got $segs", segs.all { it.text.isBlank() })
  }

  @Test fun secondLoadUsesOptimizedCache() {
    assumeTrue("model not downloaded", model != null)
    assertTrue(File(cacheDir, WhisperModel.optimizedName(File(modelDir, "encoder_model_quantized.onnx"), "base")).exists())
    assertTrue(File(cacheDir, WhisperModel.optimizedName(File(modelDir, "decoder_model_merged_quantized.onnx"), "base")).exists())
    WhisperModel(modelDir, cacheDir, "base", Fixtures.floats("mel_filters_80x201.bin"), useXnnpack = false).use {
      println("cached load ms=${it.loadMillis} (first load ms=${model!!.loadMillis})")
    }
  }
}
