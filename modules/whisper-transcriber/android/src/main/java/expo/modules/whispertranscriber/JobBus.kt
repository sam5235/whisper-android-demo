package expo.modules.whispertranscriber

import java.util.concurrent.CopyOnWriteArrayList

sealed class JobEvent {
  /** state: idle | loading | running | stopped | completed | failed | timeout */
  data class State(val state: String, val message: String? = null) : JobEvent()
  data class ProgressEvent(val progress: Progress, val pssKb: Long) : JobEvent()
}

data class Status(
  val state: String = "idle",
  val offsetUs: Long = 0,
  val durationUs: Long = 0,
  val segmentCount: Long = 0,
  val pssKb: Long = 0,
)

/** In-process hub between the foreground service and the JS module. */
object JobBus {
  private val listeners = CopyOnWriteArrayList<(JobEvent) -> Unit>()

  @Volatile var lastStatus = Status()
    private set

  fun addListener(l: (JobEvent) -> Unit): () -> Unit {
    listeners.add(l)
    return { listeners.remove(l) }
  }

  fun emit(e: JobEvent) {
    lastStatus = when (e) {
      is JobEvent.State -> lastStatus.copy(state = e.state)
      is JobEvent.ProgressEvent -> lastStatus.copy(
        offsetUs = e.progress.offsetUs, durationUs = e.progress.durationUs,
        segmentCount = e.progress.segmentCount, pssKb = e.pssKb,
      )
    }
    for (l in listeners) l(e)
  }

  internal fun reset() {
    listeners.clear()
    lastStatus = Status()
  }
}
