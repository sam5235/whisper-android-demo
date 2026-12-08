package expo.modules.whispertranscriber.model

/** Whisper's decoding rules, ported from openai-whisper (ApplyTimestampRules, no-speech check). */
object DecodeRules {
  const val NO_SPEECH_THRESHOLD = 0.6
  const val LOGPROB_THRESHOLD = -1.0

  data class Constraints(val textAllowed: Boolean, val eotAllowed: Boolean, val tsAllowed: Boolean, val minTs: Int)

  /** Which kinds of token may come next after the first [count] generated [tokens]. */
  fun constraints(tokens: IntArray, count: Int, timestampBegin: Int): Constraints {
    fun isTs(id: Int) = id >= timestampBegin
    if (count == 0) return Constraints(textAllowed = false, eotAllowed = false, tsAllowed = true, minTs = timestampBegin)
    val lastTs = isTs(tokens[count - 1])
    val penultTs = count < 2 || isTs(tokens[count - 2])
    var minTs = timestampBegin
    for (i in count - 1 downTo 0) if (isTs(tokens[i])) {
      minTs = if (lastTs && !penultTs) tokens[i] else tokens[i] + 1
      break
    }
    return when {
      lastTs && penultTs -> Constraints(textAllowed = true, eotAllowed = true, tsAllowed = false, minTs = minTs)
      lastTs -> Constraints(textAllowed = false, eotAllowed = true, tsAllowed = true, minTs = minTs)
      else -> Constraints(textAllowed = true, eotAllowed = true, tsAllowed = true, minTs = minTs)
    }
  }

  /** Whisper skips a window only when it looks silent AND the decoded text is low-confidence. */
  fun isNoSpeech(noSpeechProb: Double, avgLogprob: Double): Boolean =
    noSpeechProb > NO_SPEECH_THRESHOLD && avgLogprob < LOGPROB_THRESHOLD
}
