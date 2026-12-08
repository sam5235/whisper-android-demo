package expo.modules.whispertranscriber.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ResamplerTest {
  private fun sine(rate: Int, hz: Double, seconds: Double) =
    FloatArray((rate * seconds).toInt()) { sin(2 * PI * hz * it / rate).toFloat() }

  private fun run(rate: Int, input: FloatArray): FloatArray {
    val out = FloatArrayBuilder()
    Resampler(rate).process(input, input.size, out)
    return out.toArray()
  }

  private fun zeroCrossings(x: FloatArray): Int {
    var n = 0
    for (i in 1 until x.size) if ((x[i - 1] < 0f) != (x[i] < 0f)) n++
    return n
  }

  @Test fun downsample44100To16000KeepsLengthRatio() {
    val out = run(44_100, FloatArray(44_100))
    assertTrue("got ${out.size}", abs(out.size - 16_000) <= 1)
  }

  @Test fun downsample48000KeepsFrequency() {
    val zc = zeroCrossings(run(48_000, sine(48_000, 1000.0, 1.0)))
    assertTrue("zero crossings $zc", abs(zc - 2000) <= 10)
  }

  @Test fun upsample22050KeepsFrequency() {
    val zc = zeroCrossings(run(22_050, sine(22_050, 1000.0, 1.0)))
    assertTrue("zero crossings $zc", abs(zc - 2000) <= 10)
  }

  @Test fun chunkedEqualsWhole() {
    val input = sine(44_100, 440.0, 1.0)
    val whole = run(44_100, input)
    val r = Resampler(44_100)
    val out = FloatArrayBuilder()
    val cuts = intArrayOf(0, 1, 997, 5000, 12_345, 30_000, 44_000, input.size)
    for (i in 0 until cuts.size - 1) {
      val chunk = input.copyOfRange(cuts[i], cuts[i + 1])
      r.process(chunk, chunk.size, out)
    }
    val chunked = out.toArray()
    assertEquals(whole.size, chunked.size)
    for (i in whole.indices) assertTrue("diff at $i", abs(whole[i] - chunked[i]) < 1e-6f)
  }

  @Test fun passThroughAt16000() {
    val input = sine(16_000, 300.0, 0.5)
    assertArrayEquals(input, run(16_000, input), 0f)
  }

  @Test fun resetClearsState() {
    val r = Resampler(44_100)
    val a = FloatArrayBuilder(); val b = FloatArrayBuilder()
    val input = sine(44_100, 440.0, 0.25)
    r.process(input, input.size, a)
    r.reset()
    r.process(input, input.size, b)
    assertArrayEquals(a.toArray(), b.toArray(), 0f)
  }
}
