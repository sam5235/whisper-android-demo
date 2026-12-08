package expo.modules.whispertranscriber.audio

/** A growable float buffer whose backing array is reused after [clear]. */
class FloatArrayBuilder(initialCapacity: Int = 4096) {
  var array = FloatArray(initialCapacity)
    private set
  var size = 0
    private set

  fun add(v: Float) {
    if (size == array.size) array = array.copyOf(array.size * 2)
    array[size++] = v
  }

  /** Removes the first [n] values, keeping the rest at the start. */
  fun dropFirst(n: Int) {
    val k = n.coerceAtMost(size)
    System.arraycopy(array, k, array, 0, size - k)
    size -= k
  }

  fun clear() { size = 0 }
  fun toArray(): FloatArray = array.copyOf(size)
}

/**
 * Streaming resampler: linear interpolation, with a 2-tap average as a light
 * anti-alias filter when downsampling. State carries across [process] calls,
 * so chunked input gives the same output as one call.
 */
class Resampler(private val inRate: Int, private val outRate: Int = 16_000) {
  private val step = inRate.toDouble() / outRate
  private val downsampling = inRate > outRate
  private var pos = 0.0            // read position; -1 refers to the previous chunk's last sample
  private var prevFiltered = 0f
  private var prevRaw = 0f
  private var havePrev = false

  fun reset() {
    pos = 0.0; prevFiltered = 0f; prevRaw = 0f; havePrev = false
  }

  fun process(input: FloatArray, len: Int, out: FloatArrayBuilder) {
    if (len <= 0) return
    if (inRate == outRate) {
      for (i in 0 until len) out.add(input[i])
      return
    }
    fun filtered(i: Int): Float = when {
      i < 0 -> prevFiltered
      !downsampling -> input[i]
      else -> 0.5f * (input[i] + (if (i > 0) input[i - 1] else if (havePrev) prevRaw else input[0]))
    }
    while (true) {
      val i0 = kotlin.math.floor(pos).toInt()
      if (i0 + 1 > len - 1) break
      val frac = (pos - i0).toFloat()
      val a = filtered(i0)
      val b = filtered(i0 + 1)
      out.add(a + (b - a) * frac)
      pos += step
    }
    prevFiltered = filtered(len - 1)
    prevRaw = input[len - 1]
    havePrev = true
    pos -= len
  }
}
