package expo.modules.whispertranscriber

import android.content.Context
import android.util.Log
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import expo.modules.whispertranscriber.diag.Diagnostics
import expo.modules.whispertranscriber.store.CheckpointStore
import expo.modules.whispertranscriber.store.TranscriptFile
import java.io.File

class WhisperTranscriberModule : Module() {
  private var unsubscribe: (() -> Unit)? = null
  private val context: Context get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

  override fun definition() = ModuleDefinition {
    Name("WhisperTranscriber")

    Events("onProgress", "onState")

    OnCreate {
      unsubscribe = JobBus.addListener { e ->
        when (e) {
          is JobEvent.State -> sendEvent("onState", mapOf("state" to e.state, "message" to e.message))
          is JobEvent.ProgressEvent -> sendEvent("onProgress", mapOf(
            "offsetUs" to e.progress.offsetUs.toDouble(),
            "durationUs" to e.progress.durationUs.toDouble(),
            "segmentCount" to e.progress.segmentCount.toDouble(),
            "windowMillis" to e.progress.windowMillis.toDouble(),
            "pssKb" to e.pssKb.toDouble(),
          ))
        }
      }
      runCatching { Diagnostics.exitReasons(context, 5) }.getOrNull()?.forEach { Log.i("WhisperModule", "previous exit: $it") }
    }

    OnDestroy { unsubscribe?.invoke() }

    Function("ping") { "ok" }

    AsyncFunction("start") { fileUri: String, modelId: String, fromUser: Boolean ->
      val prefs = JobPrefs(context)
      if (fromUser) prefs.clearFailures()
      prefs.fileUri = fileUri
      prefs.modelId = modelId
      prefs.userStopped = false
      TranscriptionService.start(context)
      Unit // startForegroundService returns a ComponentName, which Expo can't send to JS
    }

    AsyncFunction("stop") {
      JobPrefs(context).userStopped = true
      TranscriptionService.stop(context)
      Unit
    }

    AsyncFunction("getStatus") {
      val prefs = JobPrefs(context)
      val live = JobBus.lastStatus
      val cp = CheckpointStore(jobDir(context)).load()
      val state = if (TranscriptionService.running) live.state else when {
        cp?.done == true -> "completed"; prefs.failures > 0 -> "failed"; cp == null -> "idle"; else -> "stopped"
      }
      mapOf(
        "state" to state,
        "offsetUs" to (if (TranscriptionService.running) live.offsetUs else cp?.offsetUs ?: 0L).toDouble(),
        "durationUs" to live.durationUs.toDouble(),
        "segmentCount" to (cp?.segmentCount ?: live.segmentCount).toDouble(),
        "done" to (cp?.done ?: false),
        "hasCheckpoint" to (cp != null),
        "userStopped" to prefs.userStopped,
        "fileUri" to prefs.fileUri,
        "modelId" to prefs.modelId,
        "failures" to prefs.failures,
        "lastError" to prefs.lastError,
      )
    }

    AsyncFunction("readPage") { page: Int, pageSize: Int ->
      TranscriptFile(File(jobDir(context), "transcript.jsonl")).readPage(page, pageSize).map {
        mapOf("s" to it.startUs.toDouble(), "e" to it.endUs.toDouble(), "t" to it.text)
      }
    }

    AsyncFunction("getExitReasons") { Diagnostics.exitReasons(context) }

    AsyncFunction("modelDir") { modelId: String -> modelDir(context, modelId).apply { mkdirs() }.absolutePath }

    AsyncFunction("reset") {
      CheckpointStore(jobDir(context)).clear()
      File(jobDir(context), "transcript.jsonl").delete()
      JobPrefs(context).apply { userStopped = false; clearFailures() }
    }
  }
}
