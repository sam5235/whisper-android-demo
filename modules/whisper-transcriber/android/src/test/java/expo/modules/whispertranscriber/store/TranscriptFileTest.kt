package expo.modules.whispertranscriber.store

import expo.modules.whispertranscriber.Segment
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TranscriptFileTest {
  @get:Rule val tmp = TemporaryFolder()
  private fun file() = TranscriptFile(File(tmp.root, "transcript.jsonl"))

  @Test fun appendWritesAbsoluteTimesAndReturnsLength() {
    val tf = file()
    val len = tf.append(listOf(Segment(1_000_000, 2_000_000, "hi")), offsetUs = 30_000_000)
    val f = File(tmp.root, "transcript.jsonl")
    assertEquals("""{"s":31000000,"e":32000000,"t":"hi"}""" + "\n", f.readText())
    assertEquals(f.length(), len)
    assertEquals(f.length(), tf.length())
  }

  @Test fun truncateDropsPartialTail() {
    val tf = file()
    val a = Segment(0, 1_000_000, "a")
    val len = tf.append(listOf(a), 0)
    tf.append(listOf(Segment(0, 1_000_000, "b")), 30_000_000)
    tf.truncateTo(len)
    assertEquals(listOf(a), tf.readPage(0, 10))
  }

  @Test fun readPageIsBoundedAndOrdered() {
    val tf = file()
    val segs = (0 until 25).map { Segment(it * 1_000_000L, it * 1_000_000L + 500_000, "s$it") }
    tf.append(segs, 0)
    assertEquals(segs.subList(10, 20), tf.readPage(1, 10))
    assertEquals(segs.subList(20, 25), tf.readPage(2, 10))
    assertEquals(emptyList<Segment>(), tf.readPage(3, 10))
  }

  @Test fun textWithQuotesAndNewlinesRoundTrips() {
    val tf = file()
    val s = Segment(0, 1, "He said \"no\",\nthen \\left.")
    tf.append(listOf(s), 0)
    assertEquals(listOf(s), tf.readPage(0, 10))
  }

  @Test fun readPageOnMissingFileIsEmpty() {
    assertEquals(emptyList<Segment>(), file().readPage(0, 10))
  }
}
