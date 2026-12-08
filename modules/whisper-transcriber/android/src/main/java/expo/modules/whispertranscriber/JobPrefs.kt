package expo.modules.whispertranscriber

import android.content.Context

/** The current job's file, model and whether the user stopped it, kept across process death. */
class JobPrefs(context: Context) {
  private val p = context.getSharedPreferences("whisper_job", Context.MODE_PRIVATE)
  var fileUri: String? get() = p.getString("fileUri", null); set(v) { p.edit().putString("fileUri", v).apply() }
  var modelId: String? get() = p.getString("modelId", null); set(v) { p.edit().putString("modelId", v).apply() }
  var userStopped: Boolean get() = p.getBoolean("userStopped", false); set(v) { p.edit().putBoolean("userStopped", v).apply() }
  /** Failed runs in a row since the last window that finished, and why the last one failed. */
  val failures: Int get() = p.getInt("failures", 0)
  val lastError: String? get() = p.getString("lastError", null)
  fun recordFailure(message: String) { p.edit().putInt("failures", failures + 1).putString("lastError", message).commit() }
  fun clearFailures() { p.edit().putInt("failures", 0).remove("lastError").apply() }
}

/** Where the checkpoint and transcript live. */
fun jobDir(context: Context) = java.io.File(context.filesDir, "job").apply { mkdirs() }
fun modelDir(context: Context, modelId: String) = java.io.File(context.filesDir, "models/$modelId")
