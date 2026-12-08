package expo.modules.whispertranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SingleRunnerTest {
  @Test fun neverRunsTwoJobsAtOnce() {
    val runner = SingleRunner()
    val active = AtomicInteger(0)
    val maxActive = AtomicInteger(0)
    val firstStarted = CountDownLatch(1)
    val done = CountDownLatch(2)
    val body: (() -> Boolean) -> Unit = { stopped ->
      maxActive.accumulateAndGet(active.incrementAndGet(), ::maxOf)
      firstStarted.countDown()
      while (!stopped()) Thread.sleep(5)
      active.decrementAndGet()
      done.countDown()
    }
    runner.startNew(body)
    assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
    runner.startNew(body)           // must stop and wait for the first one
    Thread.sleep(100)
    runner.stop()
    assertTrue(done.await(2, TimeUnit.SECONDS))
    assertEquals(1, maxActive.get())
  }

  @Test fun stopThenStartRunsTheNewJob() {
    val runner = SingleRunner()
    val ran = CountDownLatch(1)
    runner.startNew { stopped -> while (!stopped()) Thread.sleep(5) }
    runner.stop()
    runner.startNew { _ -> ran.countDown() }
    assertTrue("second start was ignored", ran.await(2, TimeUnit.SECONDS))
  }
}
