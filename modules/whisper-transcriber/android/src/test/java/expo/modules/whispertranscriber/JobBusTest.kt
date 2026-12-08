package expo.modules.whispertranscriber

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class JobBusTest {
  @After fun reset() = JobBus.reset()

  @Test fun listenerReceivesEmittedEvent() {
    val got = ArrayList<JobEvent>()
    JobBus.addListener { got.add(it) }
    val e = JobEvent.State("running")
    JobBus.emit(e)
    assertEquals(listOf<JobEvent>(e), got)
  }

  @Test fun unsubscribeStopsDelivery() {
    val got = ArrayList<JobEvent>()
    val off = JobBus.addListener { got.add(it) }
    off()
    JobBus.emit(JobEvent.State("running"))
    assertEquals(0, got.size)
  }

  @Test fun lastStatusTracksProgressAndState() {
    JobBus.emit(JobEvent.State("loading"))
    assertEquals("loading", JobBus.lastStatus.state)
    JobBus.emit(JobEvent.ProgressEvent(Progress(30_000_000, 90_000_000, 4, 1200), pssKb = 512_000))
    assertEquals(30_000_000L, JobBus.lastStatus.offsetUs)
    assertEquals(90_000_000L, JobBus.lastStatus.durationUs)
    assertEquals(4L, JobBus.lastStatus.segmentCount)
    assertEquals("loading", JobBus.lastStatus.state)
    JobBus.emit(JobEvent.State("completed"))
    assertEquals("completed", JobBus.lastStatus.state)
    assertEquals(30_000_000L, JobBus.lastStatus.offsetUs)
  }
}
