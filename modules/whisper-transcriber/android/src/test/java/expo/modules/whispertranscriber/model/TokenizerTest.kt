package expo.modules.whispertranscriber.model

import expo.modules.whispertranscriber.Fixtures
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenizerTest {
  private val tok = Tokenizer(Fixtures.file("tokenizer.json"))

  @Test fun decodesReferenceCases() {
    val cases = JSONArray(String(Fixtures.bytes("tokenizer_cases.json"), Charsets.UTF_8))
    for (i in 0 until cases.length()) {
      val c = cases.getJSONObject(i)
      val arr = c.getJSONArray("ids")
      val ids = IntArray(arr.length()) { arr.getInt(it) }
      assertEquals(c.getString("text"), tok.decode(ids, ids.size))
    }
  }

  @Test fun specialIdsLookedUpByContent() {
    assertEquals(50258, tok.sot)
    assertEquals(50257, tok.eot)
    assertEquals(50259, tok.en)
    assertEquals(50359, tok.transcribe)
    assertEquals(50363, tok.noTimestamps)
  }

  @Test fun suppressedTokensMatchOpenaiNonSpeechTokens() {
    val expected = JSONArray(String(Fixtures.bytes("suppress_tokens.json"), Charsets.UTF_8))
    val want = (0 until expected.length()).map { expected.getInt(it) }.toSet()
    assertEquals(want, tok.nonSpeechTokens.toSet())
  }

  @Test fun noSpeechIdFallsBackToNocaptions() {
    assertEquals(50362, tok.noSpeech) // "<|nocaptions|>" in this vocab; newer ones call it "<|nospeech|>"
  }

  @Test fun timestampBeginIsZeroSeconds() {
    assertEquals(50364, tok.timestampBegin)
    assertTrue(tok.isTimestamp(tok.timestampBegin + 50))
    assertFalse(tok.isTimestamp(tok.eot))
    assertEquals(1_000_000L, tok.timestampUs(tok.timestampBegin + 50))
  }

  @Test fun decodeSkipsSpecialAndTimestampIds() {
    val hello = intArrayOf(15947, 1002) // "Hello world" in the multilingual vocab
    val plain = tok.decode(hello, hello.size)
    val withSpecials = intArrayOf(tok.sot, tok.en, tok.transcribe, tok.timestampBegin) + hello + intArrayOf(tok.timestampBegin + 25, tok.eot)
    assertEquals(plain, tok.decode(withSpecials, withSpecials.size))
  }

  @Test fun decodeRespectsLength() {
    val ids = intArrayOf(15947, 1002, 13)
    assertEquals(tok.decode(intArrayOf(15947), 1), tok.decode(ids, 1))
  }
}
