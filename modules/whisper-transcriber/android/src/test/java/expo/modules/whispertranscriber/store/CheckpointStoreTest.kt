package expo.modules.whispertranscriber.store

import expo.modules.whispertranscriber.Checkpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CheckpointStoreTest {
  @get:Rule val tmp = TemporaryFolder()
  private val cp = Checkpoint("key", "base", 30_000_000, 4, 512, false)

  @Test fun saveThenLoadRoundTrips() {
    val store = CheckpointStore(tmp.root)
    store.save(cp)
    assertEquals(cp, store.load())
  }

  @Test fun loadReturnsNullWhenMissing() {
    assertNull(CheckpointStore(tmp.root).load())
  }

  @Test fun loadReturnsNullWhenCorrupt() {
    File(tmp.root, "checkpoint.json").writeText("{not json")
    assertNull(CheckpointStore(tmp.root).load())
  }

  @Test fun saveIsAtomic() {
    val store = CheckpointStore(tmp.root)
    store.save(cp)
    store.save(cp.copy(offsetUs = 60_000_000))
    assertFalse(File(tmp.root, "checkpoint.json.tmp").exists())
    assertEquals(60_000_000L, store.load()!!.offsetUs)
  }

  @Test fun clearRemovesCheckpoint() {
    val store = CheckpointStore(tmp.root)
    store.save(cp)
    store.clear()
    assertNull(store.load())
  }
}
