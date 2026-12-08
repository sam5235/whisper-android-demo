package expo.modules.whispertranscriber

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs at most one job at a time in this process. Starting a new one stops the previous one
 * and waits for it to finish (on the new job's thread, never the caller's) before running.
 */
class SingleRunner {
  private class Run(val thread: Thread, val stop: AtomicBoolean)

  @Volatile private var current: Run? = null

  val isRunning: Boolean get() = current?.thread?.isAlive == true

  @Synchronized
  fun startNew(body: (stopped: () -> Boolean) -> Unit) {
    val previous = current
    previous?.stop?.set(true)
    val stop = AtomicBoolean(false)
    val thread = Thread({
      previous?.thread?.join()
      if (!stop.get()) body { stop.get() }
    }, "whisper-job")
    current = Run(thread, stop)
    thread.start()
  }

  @Synchronized
  fun stop() { current?.stop?.set(true) }
}
