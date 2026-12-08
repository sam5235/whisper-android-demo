package expo.modules.whispertranscriber.model

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Decode-only Whisper tokenizer, read from a Hugging Face tokenizer.json (byte-level BPE).
 * Special and timestamp tokens are looked up by their text, never hard-coded.
 */
class Tokenizer(tokenizerJson: File) {
  private val pieces: Array<String?>
  private val added: BooleanArray
  val sot: Int
  val eot: Int
  val en: Int
  val transcribe: Int
  val noTimestamps: Int
  val noSpeech: Int
  val timestampBegin: Int
  private val byteOf = IntArray(0x200) { -1 } // byte-level unicode char -> byte
  private val charOf = CharArray(256)            // byte -> byte-level unicode char

  /**
   * Tokens Whisper never emits during transcription: openai-whisper's non_speech_tokens
   * (brackets, music notes and other symbols that only appear in captions like "[BLANK_AUDIO]").
   */
  val nonSpeechTokens: IntArray

  init {
    val root = JSONObject(tokenizerJson.readText(Charsets.UTF_8))
    val vocab = root.getJSONObject("model").getJSONObject("vocab")
    val addedArr = root.getJSONArray("added_tokens")
    var maxId = 0
    for (k in vocab.keys()) maxId = maxOf(maxId, vocab.getInt(k))
    for (i in 0 until addedArr.length()) maxId = maxOf(maxId, addedArr.getJSONObject(i).getInt("id"))
    pieces = arrayOfNulls(maxId + 1)
    added = BooleanArray(maxId + 1)
    for (k in vocab.keys()) pieces[vocab.getInt(k)] = k
    val byContent = HashMap<String, Int>()
    for (i in 0 until addedArr.length()) {
      val t = addedArr.getJSONObject(i)
      val id = t.getInt("id")
      added[id] = true
      byContent[t.getString("content")] = id
    }
    fun id(s: String) = byContent[s] ?: error("tokenizer.json has no $s")
    sot = id("<|startoftranscript|>")
    eot = id("<|endoftext|>")
    en = id("<|en|>")
    transcribe = id("<|transcribe|>")
    noTimestamps = id("<|notimestamps|>")
    noSpeech = byContent["<|nospeech|>"] ?: id("<|nocaptions|>")
    timestampBegin = id("<|0.00|>")

    // Inverse of GPT-2's bytes_to_unicode.
    val printable = (('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)).toSet()
    var n = 0
    for (b in 0 until 256) {
      val c = if (b in printable) b else 256 + n++
      byteOf[c] = b
      charOf[b] = c.toChar()
    }

    nonSpeechTokens = buildNonSpeech(vocab, root.getJSONObject("model").getJSONArray("merges"))
  }

  /** Port of openai-whisper Tokenizer.non_speech_tokens, using a small BPE encoder for single pretokens. */
  private fun buildNonSpeech(vocab: JSONObject, mergesArr: org.json.JSONArray): IntArray {
    val ranks = HashMap<String, Int>(mergesArr.length() * 2)
    for (i in 0 until mergesArr.length()) ranks[mergesArr.getString(i)] = i
    fun encode(text: String): List<Int> {
      var parts = text.toByteArray(Charsets.UTF_8).map { charOf[it.toInt() and 0xff].toString() }.toMutableList()
      while (parts.size > 1) {
        var best = -1; var bestRank = Int.MAX_VALUE
        for (i in 0 until parts.size - 1) {
          val r = ranks["${parts[i]} ${parts[i + 1]}"] ?: continue
          if (r < bestRank) { bestRank = r; best = i }
        }
        if (best < 0) break
        parts[best] = parts[best] + parts[best + 1]
        parts.removeAt(best + 1)
      }
      return parts.map { vocab.getInt(it) }
    }
    val symbols = "\"#()*+/:;<=>@[\\]^_`{|}~「」『』".map { it.toString() } +
      "<< >> <<< >>> -- --- -( -[ (' (\" (( )) ((( ))) [[ ]] {{ }} ♪♪ ♪♪♪".split(" ")
    val misc = "♩♪♫♬♭♮♯".map { it.toString() }.toSet()
    val result = sortedSetOf(encode(" -")[0], encode(" '")[0])
    for (sym in symbols + misc) {
      for (toks in listOf(encode(sym), encode(" $sym"))) {
        if (toks.size == 1 || sym in misc) result.add(toks[0])
      }
    }
    return result.toIntArray()
  }

  fun isTimestamp(id: Int): Boolean = id >= timestampBegin
  fun timestampUs(id: Int): Long = (id - timestampBegin) * 20_000L

  fun decode(ids: IntArray, len: Int): String {
    val bytes = ByteArrayOutputStream()
    for (i in 0 until len) {
      val id = ids[i]
      if (id < 0 || id >= pieces.size || added[id]) continue
      val piece = pieces[id] ?: continue
      for (ch in piece) {
        val b = if (ch.code < byteOf.size) byteOf[ch.code] else -1
        if (b >= 0) bytes.write(b)
      }
    }
    return String(bytes.toByteArray(), Charsets.UTF_8)
  }
}
