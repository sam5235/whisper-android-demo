package expo.modules.whispertranscriber.audio

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PcmStreamTest {
  private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
  private lateinit var uri: Uri

  @Before fun copyFixture() { uri = fixture("tone_stereo_44k.m4a") }

  private fun fixture(name: String): Uri {
    val testCtx = InstrumentationRegistry.getInstrumentation().context
    val f = File(ctx.cacheDir, name)
    testCtx.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
    return Uri.fromFile(f)
  }

  private fun drain(s: PcmStream): Long {
    val buf = FloatArray(4096)
    var total = 0L
    while (true) {
      val n = s.read(buf, 0, buf.size)
      if (n < 0) break
      total += n
    }
    return total
  }

  @Test fun decodesStereo44kToMono16k() {
    val total = PcmStream(ctx, uri).use { drain(it) }
    assertTrue("samples $total", abs(total - 65L * 16_000) <= 1_600)
  }

  @Test fun seekToStartsNearTarget() {
    val total = PcmStream(ctx, uri).use { it.seekTo(30_000_000); drain(it) }
    assertTrue("samples $total", abs(total - 35L * 16_000) <= 3_200)
  }

  /** HE-AAC: the file says 22.05 kHz, the decoder outputs 44.1 kHz. Made with
   *  `afconvert -f m4af -d aach -b 48000 tone.wav tone_he_aac_44k.m4a` from the same 65 s tone. */
  @Test fun heAacUsesTheDecodersSampleRate() {
    val total = PcmStream(ctx, fixture("tone_he_aac_44k.m4a")).use { drain(it) }
    assertTrue("samples $total", abs(total - 65L * 16_000) <= 1_600)
  }

  @Test fun durationIsReported() {
    val d = PcmStream(ctx, uri).use { it.durationUs }
    assertTrue("duration $d", abs(d - 65_000_000L) <= 100_000)
  }
}
