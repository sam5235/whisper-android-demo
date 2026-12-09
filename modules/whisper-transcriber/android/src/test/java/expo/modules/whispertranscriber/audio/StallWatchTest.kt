package expo.modules.whispertranscriber.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StallWatchTest {
  private var now = 0L
  private val watch = StallWatch(limitMs = 10_000, now = { now })

  @Test fun quietUnderTheLimitIsNotAStall() {
    now = 9_999
    assertFalse(watch.stalled())
  }

  @Test fun quietPastTheLimitIsAStall() {
    now = 10_000
    assertTrue(watch.stalled())
    assertEquals(1, watch.strikes)
  }

  @Test fun aStallRestartsTheClock() {
    now = 10_000
    assertTrue(watch.stalled())
    now = 15_000
    assertFalse(watch.stalled())
    now = 20_000
    assertTrue(watch.stalled())
    assertEquals(2, watch.strikes)
  }

  @Test fun progressRestartsTheClockAndClearsStrikes() {
    now = 10_000
    assertTrue(watch.stalled())
    now = 12_000
    watch.progressed()
    now = 21_999
    assertFalse(watch.stalled())
    assertEquals(0, watch.strikes)
  }

  @Test fun resetRestartsTheClockButKeepsStrikes() {
    now = 10_000
    assertTrue(watch.stalled())
    now = 30_000
    watch.restartClock()
    assertFalse(watch.stalled())
    assertEquals(1, watch.strikes)
  }

  @Test fun anErrorIsAStrikeThatOnlyNewAudioClears() {
    watch.failed()
    watch.failed()
    watch.restartClock() // output, but nothing past the point that failed
    assertEquals(2, watch.strikes)
    watch.progressed()
    assertEquals(0, watch.strikes)
  }

  @Test fun anErrorRestartsTheClock() {
    now = 9_000
    watch.failed()
    now = 18_000
    assertFalse(watch.stalled())
  }
}
