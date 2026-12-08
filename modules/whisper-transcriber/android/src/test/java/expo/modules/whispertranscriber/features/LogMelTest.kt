package expo.modules.whispertranscriber.features

import expo.modules.whispertranscriber.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LogMelTest {
  private val mel = LogMel(Fixtures.floats("mel_filters_80x201.bin"))

  @Test fun matchesWhisperReference() {
    val input = Fixtures.floats("mel_input.bin")
    val window = FloatArray(LogMel.WINDOW_SAMPLES)
    input.copyInto(window)
    val out = FloatArray(LogMel.N_MELS * LogMel.N_FRAMES)
    mel.compute(window, input.size, out)
    val golden = Fixtures.floats("mel_golden.bin")
    assertEquals(golden.size, out.size)
    var maxDiff = 0f
    for (i in golden.indices) maxDiff = maxOf(maxDiff, abs(golden[i] - out[i]))
    assertTrue("max diff $maxDiff", maxDiff < 2e-3f)
  }

  @Test fun silenceIsFlatAtFloor() {
    val out = FloatArray(LogMel.N_MELS * LogMel.N_FRAMES)
    mel.compute(FloatArray(LogMel.WINDOW_SAMPLES), 0, out)
    val first = out[0]
    for (v in out) assertEquals(first, v, 0f)
  }

  @Test fun noAllocationPerCall() {
    val window = FloatArray(LogMel.WINDOW_SAMPLES) { (it % 100) / 100f }
    val out = FloatArray(LogMel.N_MELS * LogMel.N_FRAMES)
    mel.compute(window, window.size, out) // warm up
    val rt = Runtime.getRuntime()
    System.gc(); Thread.sleep(100)
    val before = rt.totalMemory() - rt.freeMemory()
    repeat(50) { mel.compute(window, window.size, out) }
    System.gc(); Thread.sleep(100)
    val after = rt.totalMemory() - rt.freeMemory()
    assertTrue("retained ${(after - before) / 1024} KB", after - before < 1_000_000)
  }
}
