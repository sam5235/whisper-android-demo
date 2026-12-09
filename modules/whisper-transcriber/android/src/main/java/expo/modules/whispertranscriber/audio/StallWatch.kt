package expo.modules.whispertranscriber.audio

/**
 * Notices when a decoder stops producing audio. A codec can wedge without throwing
 * (seen on an emulator under memory pressure: a lost buffer, then silence forever).
 * [strikes] counts stalls in a row with no progress in between.
 */
class StallWatch(private val limitMs: Long, private val now: () -> Long = System::currentTimeMillis) {
  private var since = now()
  var strikes = 0
    private set

  fun progressed() { since = now(); strikes = 0 }

  fun restartClock() { since = now() }

  /** True once per [limitMs] of no progress; each true adds a strike and restarts the clock. */
  fun stalled(): Boolean {
    if (now() - since < limitMs) return false
    strikes++
    since = now()
    return true
  }
}
