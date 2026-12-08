package expo.modules.whispertranscriber.store

import expo.modules.whispertranscriber.Checkpoint
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Stores one [Checkpoint] as checkpoint.json, replaced atomically on every save. */
open class CheckpointStore(private val dir: File) {
  private val file = File(dir, "checkpoint.json")
  private val tmp = File(dir, "checkpoint.json.tmp")

  fun load(): Checkpoint? = try {
    if (!file.exists()) null else {
      val o = JSONObject(file.readText())
      Checkpoint(
        fileKey = o.getString("fileKey"),
        modelId = o.getString("modelId"),
        offsetUs = o.getLong("offsetUs"),
        segmentCount = o.getLong("segmentCount"),
        transcriptBytes = o.getLong("transcriptBytes"),
        done = o.getBoolean("done"),
      )
    }
  } catch (e: Exception) {
    null
  }

  open fun save(cp: Checkpoint) {
    dir.mkdirs()
    val json = JSONObject()
      .put("fileKey", cp.fileKey)
      .put("modelId", cp.modelId)
      .put("offsetUs", cp.offsetUs)
      .put("segmentCount", cp.segmentCount)
      .put("transcriptBytes", cp.transcriptBytes)
      .put("done", cp.done)
      .toString()
    FileOutputStream(tmp).use { out ->
      out.write(json.toByteArray(Charsets.UTF_8))
      out.fd.sync()
    }
    if (!tmp.renameTo(file)) throw java.io.IOException("could not replace ${file.name}")
  }

  fun clear() {
    file.delete()
    tmp.delete()
  }
}
