package expo.modules.whispertranscriber.audio

/**
 * Notices when a decoder stops producing audio. A lost buffer (seen on an emulator under
 * memory pressure) can wedge a codec silently or make it throw; both count here.
 * [strikes] counts stalls and errors in a row with no new audio in between.
 */
class StallWatch(private val limitMs: Long, private val now: () -> Long = System::currentTimeMillis) {
  private var since = now()
  var strikes = 0
    private set

  /** New audio arrived. */
  fun progressed() { since = now(); strikes = 0 }

  fun restartClock() { since = now() }

  /** The decoder threw. */
  fun failed() { strikes++; since = now() }

  /** True once per [limitMs] of no progress; each true adds a strike and restarts the clock. */
  fun stalled(): Boolean {
    if (now() - since < limitMs) return false
    strikes++
    since = now()
    return true
  }
}
