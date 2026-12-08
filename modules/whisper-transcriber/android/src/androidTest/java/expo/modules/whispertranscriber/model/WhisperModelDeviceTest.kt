package expo.modules.whispertranscriber.model

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import expo.modules.whispertranscriber.features.LogMel
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Same checks as the JVM WhisperModelTest, on a real phone with XNNPACK on.
 * Before running: adb push scripts/.cache/whisper-base /data/local/tmp/whisper-base
 */
@RunWith(AndroidJUnit4::class)
class WhisperModelDeviceTest {
  private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
  private val testCtx = InstrumentationRegistry.getInstrumentation().context

  private fun modelDir(): File? {
    val src = File("/data/local/tmp/whisper-base")
    if (!src.exists()) return null
    val dst = File(ctx.filesDir, "models/base").apply { mkdirs() }
    src.listFiles()!!.forEach { f -> val d = File(dst, f.name); if (!d.exists()) f.copyTo(d) }
    return dst
  }

  private fun melFilters(): FloatArray {
    val bytes = ctx.assets.open("mel_filters_80x201.bin").use { it.readBytes() }
    val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    return FloatArray(fb.remaining()).also { fb.get(it) }
  }

  private fun foxWindow(): Pair<FloatArray, Int> {
    val bytes = testCtx.assets.open("quick_brown_fox_16k.wav").use { it.readBytes() }
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var p = 12
    while (true) {
      val id = String(bytes, p, 4, Charsets.US_ASCII); val size = b.getInt(p + 4)
      if (id == "data") {
        val n = size / 2
        val w = FloatArray(LogMel.WINDOW_SAMPLES)
        for (i in 0 until n) w[i] = b.getShort(p + 8 + i * 2) / 32768f
        return w to n
      }
      p += 8 + size + (size and 1)
    }
  }

  @Test fun transcribesQuickBrownFoxOnDevice() {
    val dir = modelDir(); assumeTrue("push the model first", dir != null)
    val cache = File(ctx.cacheDir, "opt").apply { deleteRecursively(); mkdirs() }
    val first = WhisperModel(dir!!, cache, "base", melFilters())
    val (w, n) = foxWindow()
    val text = first.use { it.transcribe(w, n).segments.joinToString(" ") { s -> s.text }.lowercase() }
    assertTrue("got: $text", text.contains("quick brown fox"))
    val cached = WhisperModel(dir, cache, "base", melFilters())
    cached.close()
    Log.i("WhisperModelDeviceTest", "load ms first=${first.loadMillis} cached=${cached.loadMillis}")
    val saved = WhisperModel.optimizedName(File(dir, "encoder_model_quantized.onnx"), "base")
    assertTrue("missing $saved in ${cache.list()?.toList()}", File(cache, saved).exists())
  }

  @Test fun silenceGivesNoSegmentsOnDevice() {
    val dir = modelDir(); assumeTrue("push the model first", dir != null)
    val segs = WhisperModel(dir!!, File(ctx.cacheDir, "opt"), "base", melFilters()).use {
      it.transcribe(FloatArray(LogMel.WINDOW_SAMPLES), 0).segments
    }
    assertTrue("got $segs", segs.isEmpty())
  }
}
