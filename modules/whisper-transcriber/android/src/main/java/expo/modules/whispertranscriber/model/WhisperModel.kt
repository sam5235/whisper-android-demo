package expo.modules.whispertranscriber.model

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import expo.modules.whispertranscriber.Segment
import expo.modules.whispertranscriber.TranscribeResult
import expo.modules.whispertranscriber.Transcriber
import expo.modules.whispertranscriber.features.LogMel
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Whisper encoder + merged decoder (with KV cache) on ONNX Runtime, greedy decoding with
 * Whisper's timestamp and no-speech rules ([DecodeRules]). Sessions are created once and reused.
 *
 * Memory settings: CPU arena off, memory patterns off. The optimized model is written to a
 * temp file on first load, renamed into place, and loaded from that path afterwards; a
 * corrupt cached file is deleted and rebuilt.
 */
class WhisperModel(
  modelDir: File,
  cacheDir: File,
  private val modelId: String,
  melFilters: FloatArray,
  useXnnpack: Boolean = true,
) : Transcriber, AutoCloseable {

  companion object {
    const val MAX_TOKENS = 224
    private const val MAX_INITIAL_TIMESTAMP_US = 1_000_000L
    private const val WINDOW_US = 30_000_000L

    /** Cache file name: changes when the model file or the ONNX Runtime version changes. */
    fun optimizedName(model: File, modelId: String): String =
      "$modelId-${model.nameWithoutExtension}-${model.length()}-ort${OrtEnvironment.getEnvironment().version}.opt.onnx"
  }

  private val env = OrtEnvironment.getEnvironment()
  private val tokenizer = Tokenizer(File(modelDir, "tokenizer.json"))
  private val logMel = LogMel(melFilters)
  private val melBuf = FloatArray(LogMel.N_MELS * LogMel.N_FRAMES)
  private val encoder: OrtSession
  private val decoder: OrtSession
  private val pastNames: List<String>
  private val pastShape: Map<String, LongArray>
  private val tokens = IntArray(MAX_TOKENS + 4)
  private val suppressed = BooleanArray(tokenizer.eot).also { m -> tokenizer.nonSpeechTokens.forEach { if (it < m.size) m[it] = true } }
  val loadMillis: Long

  init {
    val t0 = System.nanoTime()
    cacheDir.mkdirs()
    encoder = open(File(modelDir, "encoder_model_quantized.onnx"), cacheDir, useXnnpack)
    decoder = open(File(modelDir, "decoder_model_merged_quantized.onnx"), cacheDir, useXnnpack)
    pastNames = decoder.inputNames.filter { it.startsWith("past_key_values.") }
    // Empty past tensors: [batch=1, heads, 0, head_dim], with heads and head_dim read from the model.
    pastShape = pastNames.associateWith { name ->
      val dims = (decoder.inputInfo[name]!!.info as TensorInfo).shape
      longArrayOf(1, dims[1], 0, dims[3])
    }
    loadMillis = (System.nanoTime() - t0) / 1_000_000
  }

  private fun options(useXnnpack: Boolean) = OrtSession.SessionOptions().apply {
    setCPUArenaAllocator(false)
    setMemoryPatternOptimization(false)
    val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
    setIntraOpNumThreads(threads)
    if (useXnnpack) addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
  }

  private fun open(model: File, cacheDir: File, useXnnpack: Boolean): OrtSession {
    val cached = File(cacheDir, optimizedName(model, modelId))
    if (cached.exists()) {
      try {
        return env.createSession(cached.path, options(useXnnpack).apply {
          setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
        })
      } catch (e: Exception) {
        cached.delete() // truncated by a kill during the first load, or otherwise unreadable
      }
    }
    val tmp = File(cacheDir, cached.name + ".tmp")
    tmp.delete()
    val session = env.createSession(model.path, options(useXnnpack).apply {
      setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT)
      setOptimizedModelFilePath(tmp.path)
    })
    if (!tmp.renameTo(cached)) tmp.delete()
    return session
  }

  override fun transcribe(window: FloatArray, validSamples: Int): TranscribeResult {
    val validUs = validSamples * 1_000_000L / LogMel.SAMPLE_RATE
    logMel.compute(window, validSamples, melBuf)
    val mel = OnnxTensor.createTensor(env, FloatBuffer.wrap(melBuf), longArrayOf(1, LogMel.N_MELS.toLong(), LogMel.N_FRAMES.toLong()))
    val enc = mel.use { encoder.run(mapOf("input_features" to it)) }
    enc.use {
      val d = decode(enc.get(0) as OnnxTensor)
      val avgLogprob = if (d.count > 0) d.sumLogprob / d.count else 0.0
      if (DecodeRules.isNoSpeech(d.noSpeechProb, avgLogprob)) return TranscribeResult(emptyList(), validUs)
      val finalWindow = validSamples < LogMel.WINDOW_SAMPLES
      return toResult(d.count, validUs, finalWindow)
    }
  }

  private class Decoded(val count: Int, val sumLogprob: Double, val noSpeechProb: Double)

  /** Greedy decoding into [tokens]. */
  private fun decode(hidden: OnnxTensor): Decoded {
    val prompt = intArrayOf(tokenizer.sot, tokenizer.en, tokenizer.transcribe)
    var step0: OrtSession.Result? = null
    var prev: OrtSession.Result? = null
    var count = 0
    var sumLogprob = 0.0
    var noSpeech = 0.0
    val empty = ArrayList<OnnxTensor>()
    try {
      while (count < MAX_TOKENS) {
        val first = step0 == null
        val ids = if (first) LongArray(prompt.size) { prompt[it].toLong() } else longArrayOf(tokens[count - 1].toLong())
        val idsT = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong()))
        val cacheT = OnnxTensor.createTensor(env, booleanArrayOf(!first))
        val feeds = HashMap<String, OnnxTensor>()
        feeds["input_ids"] = idsT
        feeds["encoder_hidden_states"] = hidden
        feeds["use_cache_branch"] = cacheT
        for (name in pastNames) {
          feeds[name] = if (first) {
            OnnxTensor.createTensor(env, FloatBuffer.allocate(0), pastShape[name]).also { empty.add(it) }
          } else {
            val present = name.replace("past_key_values.", "present.")
            val src = if (name.endsWith(".encoder.key") || name.endsWith(".encoder.value")) step0!! else prev!!
            src.get(present).get() as OnnxTensor
          }
        }
        val result = try { decoder.run(feeds) } finally { idsT.close(); cacheT.close() }
        val logits = result.get(0) as OnnxTensor
        if (first) noSpeech = noSpeechProb(logits)
        val (next, logprob) = pickNext(logits, count)
        if (first) step0 = result else if (prev !== step0) prev?.close()
        prev = result
        if (next == tokenizer.eot) break
        sumLogprob += logprob
        tokens[count++] = next
      }
    } finally {
      if (prev !== step0) prev?.close()
      step0?.close()
      empty.forEach { it.close() }
    }
    return Decoded(count, sumLogprob, noSpeech)
  }

  /** Softmax probability of the no-speech token at the start-of-transcript position. */
  private fun noSpeechProb(logitsT: OnnxTensor): Double {
    val vocab = logitsT.info.shape[2].toInt()
    val buf = logitsT.floatBuffer
    var max = Float.NEGATIVE_INFINITY
    for (id in 0 until vocab) max = maxOf(max, buf.get(id))
    var sum = 0.0
    for (id in 0 until vocab) sum += Math.exp((buf.get(id) - max).toDouble())
    return Math.exp((buf.get(tokenizer.noSpeech) - max).toDouble()) / sum
  }

  /** Argmax over the last position under Whisper's rules; returns the token and its log-probability. */
  private fun pickNext(logitsT: OnnxTensor, count: Int): Pair<Int, Double> {
    val shape = logitsT.info.shape // [1, seq, vocab]
    val vocab = shape[2].toInt()
    val buf = logitsT.floatBuffer
    val base = (shape[1].toInt() - 1) * vocab
    val c = DecodeRules.constraints(tokens, count, tokenizer.timestampBegin)
    val maxInitialTs = tokenizer.timestampBegin + (MAX_INITIAL_TIMESTAMP_US / 20_000L).toInt()

    // log-softmax normaliser over the full vocabulary, for the chosen token's log-probability
    var all = Float.NEGATIVE_INFINITY
    for (id in 0 until vocab) all = maxOf(all, buf.get(base + id))
    var allSum = 0.0
    for (id in 0 until vocab) allSum += Math.exp((buf.get(base + id) - all).toDouble())
    val logZ = all + Math.log(allSum)
    fun lp(id: Int) = buf.get(base + id) - logZ

    var bestText = -1; var bestTextV = Float.NEGATIVE_INFINITY
    if (c.textAllowed) for (id in 0 until tokenizer.eot) {
      if (suppressed[id]) continue
      val v = buf.get(base + id); if (v > bestTextV) { bestTextV = v; bestText = id }
    }
    val eotV = if (c.eotAllowed) buf.get(base + tokenizer.eot) else Float.NEGATIVE_INFINITY
    var bestTs = -1; var bestTsV = Float.NEGATIVE_INFINITY
    val tsEnd = if (count == 0) minOf(vocab, maxInitialTs + 1) else vocab
    if (c.tsAllowed) for (id in c.minTs until tsEnd) {
      val v = buf.get(base + id); if (v > bestTsV) { bestTsV = v; bestTs = id }
    }
    if (bestTs >= 0) {
      // Whisper rule: if the total probability of timestamps beats any single other token, take a timestamp.
      var sum = 0.0
      for (id in c.minTs until tsEnd) sum += Math.exp((buf.get(base + id) - bestTsV).toDouble())
      val tsLogSum = bestTsV + Math.log(sum).toFloat()
      if (tsLogSum > maxOf(bestTextV, eotV)) return bestTs to lp(bestTs)
    }
    return when {
      eotV > Float.NEGATIVE_INFINITY && eotV >= bestTextV -> tokenizer.eot to lp(tokenizer.eot)
      bestText >= 0 -> bestText to lp(bestText)
      bestTs >= 0 -> bestTs to lp(bestTs)
      else -> tokenizer.eot to 0.0
    }
  }

  /**
   * Builds segments from the generated tokens. Like openai-whisper: when the window ends inside
   * an unfinished segment, that tail is dropped and the next window starts at the end of the
   * last finished segment. In the file's final window the tail is kept.
   */
  private fun toResult(n: Int, validUs: Long, finalWindow: Boolean): TranscribeResult {
    val out = ArrayList<Segment>()
    var start = -1L
    var textStart = -1
    var lastClosedEnd = 0L
    var i = 0
    while (i < n) {
      val t = tokens[i]
      if (tokenizer.isTimestamp(t)) {
        val us = tokenizer.timestampUs(t).coerceAtMost(WINDOW_US)
        if (start < 0) { start = us; textStart = i + 1 }
        else {
          val text = tokenizer.decode(tokens.copyOfRange(textStart, i), i - textStart)
          if (us > start && text.isNotBlank()) out.add(Segment(start, us, text.trim()))
          lastClosedEnd = maxOf(lastClosedEnd, us)
          start = -1
        }
      } else if (start < 0) { start = 0; textStart = i }
      i++
    }
    if (start < 0) return TranscribeResult(out, validUs) // ended on a closing timestamp: window complete
    val tailText = if (textStart in 0 until n) tokenizer.decode(tokens.copyOfRange(textStart, n), n - textStart) else ""
    return when {
      tailText.isBlank() -> TranscribeResult(out, if (start > 0) start else validUs)
      finalWindow || lastClosedEnd == 0L -> {
        out.add(Segment(start, validUs.coerceIn(start + 20_000, WINDOW_US), tailText.trim()))
        TranscribeResult(out, validUs)
      }
      else -> TranscribeResult(out, lastClosedEnd) // drop the unfinished tail; it is redone next window
    }
  }

  override fun close() {
    encoder.close()
    decoder.close()
  }
}
