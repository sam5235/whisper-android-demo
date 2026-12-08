package expo.modules.whispertranscriber.store

import expo.modules.whispertranscriber.Segment
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Append-only transcript, one JSON object per line: {"s":startUs,"e":endUs,"t":"text"}.
 * Times are absolute (window offset + segment time). Never read whole into memory.
 */
class TranscriptFile(private val file: File) {

  /** Appends [segments] shifted by [offsetUs], fsyncs, and returns the new file length. */
  fun append(segments: List<Segment>, offsetUs: Long): Long {
    file.parentFile?.mkdirs()
    FileOutputStream(file, true).use { out ->
      val sb = StringBuilder()
      for (s in segments) {
        sb.append("{\"s\":").append(offsetUs + s.startUs)
          .append(",\"e\":").append(offsetUs + s.endUs)
          .append(",\"t\":").append(JSONObject.quote(s.text))
          .append("}\n")
      }
      out.write(sb.toString().toByteArray(Charsets.UTF_8))
      out.fd.sync()
    }
    return file.length()
  }

  fun truncateTo(bytes: Long) {
    if (!file.exists()) {
      if (bytes == 0L) return
      throw java.io.IOException("cannot truncate missing transcript to $bytes")
    }
    RandomAccessFile(file, "rw").use { raf ->
      raf.setLength(bytes)
      raf.fd.sync()
    }
  }

  fun length(): Long = if (file.exists()) file.length() else 0L

  fun readPage(page: Int, pageSize: Int): List<Segment> {
    if (!file.exists() || page < 0 || pageSize <= 0) return emptyList()
    val skip = page.toLong() * pageSize
    val result = ArrayList<Segment>(pageSize)
    file.bufferedReader(Charsets.UTF_8).use { r ->
      var i = 0L
      while (result.size < pageSize) {
        val line = r.readLine() ?: break
        if (line.isEmpty()) continue
        if (i++ < skip) continue
        val o = JSONObject(line)
        result.add(Segment(o.getLong("s"), o.getLong("e"), o.getString("t")))
      }
    }
    return result
  }
}
