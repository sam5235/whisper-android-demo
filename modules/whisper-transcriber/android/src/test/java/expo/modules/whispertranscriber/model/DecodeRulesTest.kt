package expo.modules.whispertranscriber.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whisper's ApplyTimestampRules and no-speech rule (openai-whisper decoding.py / transcribe.py). */
class DecodeRulesTest {
  private val ts = 50364
  private val eot = 50257

  @Test fun firstTokenMustBeTimestamp() {
    val c = DecodeRules.constraints(IntArray(0), 0, ts)
    assertFalse(c.textAllowed); assertFalse(c.eotAllowed); assertTrue(c.tsAllowed)
    assertEquals(ts, c.minTs)
  }

  @Test fun afterLoneTimestampEotIsStillAllowed() {
    val toks = intArrayOf(ts, 100, ts + 36) // <|0.00|> text <|0.72|>
    val c = DecodeRules.constraints(toks, 3, ts)
    assertFalse(c.textAllowed)
    assertTrue("openai only suppresses [:eot] here", c.eotAllowed)
    assertTrue(c.tsAllowed)
    assertEquals(ts + 36, c.minTs) // may repeat the closing time
  }

  @Test fun afterTwoTimestampsNextMustBeText() {
    val toks = intArrayOf(ts, 100, ts + 36, ts + 36)
    val c = DecodeRules.constraints(toks, 4, ts)
    assertTrue(c.textAllowed); assertTrue(c.eotAllowed); assertFalse(c.tsAllowed)
  }

  @Test fun inTextTimestampsMustMoveForward() {
    val toks = intArrayOf(ts + 10, 100, 101)
    val c = DecodeRules.constraints(toks, 3, ts)
    assertTrue(c.textAllowed); assertTrue(c.eotAllowed); assertTrue(c.tsAllowed)
    assertEquals(ts + 11, c.minTs)
  }

  @Test fun noSpeechNeedsBothConditions() {
    assertTrue(DecodeRules.isNoSpeech(noSpeechProb = 0.9, avgLogprob = -1.5))
    assertFalse("confident speech is kept", DecodeRules.isNoSpeech(noSpeechProb = 0.9, avgLogprob = -0.3))
    assertFalse(DecodeRules.isNoSpeech(noSpeechProb = 0.4, avgLogprob = -1.5))
  }
}
