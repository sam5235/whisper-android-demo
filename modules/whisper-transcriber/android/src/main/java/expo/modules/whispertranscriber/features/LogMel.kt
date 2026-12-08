package expo.modules.whispertranscriber.features

import org.jtransforms.fft.DoubleFFT_1D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max

/**
 * Whisper's log-mel spectrogram for one 30 s window, matching openai-whisper's
 * log_mel_spectrogram: periodic Hann(400), hop 160, reflect padding (center=True),
 * power spectrum, 80 mel filters, log10, clamp to max-8, then (x+4)/4.
 * All working buffers are allocated once.
 */
class LogMel(private val filters: FloatArray) {
  companion object {
    const val SAMPLE_RATE = 16_000
    const val WINDOW_SAMPLES = 30 * SAMPLE_RATE
    const val N_FFT = 400
    const val HOP = 160
    const val N_MELS = 80
    const val N_FRAMES = WINDOW_SAMPLES / HOP // 3000; the STFT's 3001st frame is dropped
    const val N_BINS = N_FFT / 2 + 1          // 201
  }

  init {
    require(filters.size == N_MELS * N_BINS) { "expected ${N_MELS * N_BINS} filter values, got ${filters.size}" }
  }

  private val hann = DoubleArray(N_FFT) { 0.5 - 0.5 * cos(2 * PI * it / N_FFT) }
  private val fft = DoubleFFT_1D(N_FFT.toLong())
  private val frame = DoubleArray(N_FFT)
  private val power = DoubleArray(N_BINS)
  private val pad = N_FFT / 2

  /** [window] holds 480,000 samples (zero-padded past [validSamples]); [out] is 80×3000, mel-major. */
  @Suppress("UNUSED_PARAMETER")
  fun compute(window: FloatArray, validSamples: Int, out: FloatArray) {
    require(window.size >= WINDOW_SAMPLES && out.size >= N_MELS * N_FRAMES)
    val n = WINDOW_SAMPLES
    var maxLog = Double.NEGATIVE_INFINITY
    for (t in 0 until N_FRAMES) {
      val start = t * HOP - pad
      for (i in 0 until N_FFT) {
        var j = start + i
        if (j < 0) j = -j else if (j >= n) j = 2 * (n - 1) - j
        frame[i] = window[j] * hann[i]
      }
      fft.realForward(frame)
      power[0] = frame[0] * frame[0]
      power[N_BINS - 1] = frame[1] * frame[1]
      for (k in 1 until N_BINS - 1) {
        val re = frame[2 * k]; val im = frame[2 * k + 1]
        power[k] = re * re + im * im
      }
      for (m in 0 until N_MELS) {
        var acc = 0.0
        val row = m * N_BINS
        for (k in 0 until N_BINS) acc += filters[row + k] * power[k]
        val v = log10(max(acc, 1e-10))
        if (v > maxLog) maxLog = v
        out[m * N_FRAMES + t] = v.toFloat()
      }
    }
    val floor = (maxLog - 8.0).toFloat()
    for (i in 0 until N_MELS * N_FRAMES) {
      out[i] = (max(out[i], floor) + 4f) / 4f
    }
  }
}
