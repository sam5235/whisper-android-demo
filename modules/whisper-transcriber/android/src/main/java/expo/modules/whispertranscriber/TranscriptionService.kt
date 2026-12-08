package expo.modules.whispertranscriber

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import expo.modules.whispertranscriber.audio.PcmStream
import expo.modules.whispertranscriber.diag.Diagnostics
import expo.modules.whispertranscriber.model.WhisperModel
import expo.modules.whispertranscriber.store.CheckpointStore
import expo.modules.whispertranscriber.store.TranscriptFile
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs one [TranscriptionJob] in the foreground. Type mediaProcessing on Android 15+
 * (dataSync below); both get about 6 h a day there, so [onTimeout] stops cleanly and the
 * next start resumes from the checkpoint.
 */
class TranscriptionService : Service() {
  companion object {
    const val ACTION_START = "expo.modules.whispertranscriber.START"
    const val ACTION_STOP = "expo.modules.whispertranscriber.STOP"
    private const val CHANNEL = "transcription"
    private const val NOTIFICATION_ID = 4101
    private const val TAG = "WhisperService"
    private const val PSS_EVERY_MS = 30_000L
    /** One worker per process: a new start stops the old job and waits for it before running. */
    private val runner = SingleRunner()
    val running: Boolean get() = runner.isRunning
    private const val WAKE_MS = 10 * 60 * 1000L

    fun start(context: Context) =
      context.startForegroundService(Intent(context, TranscriptionService::class.java).setAction(ACTION_START))

    fun stop(context: Context) =
      context.startService(Intent(context, TranscriptionService::class.java).setAction(ACTION_STOP))
  }

  private val timedOut = AtomicBoolean(false)

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      runner.stop()
      if (!running) stopSelf(startId)
      return START_NOT_STICKY
    }
    startInForeground("Starting…")
    timedOut.set(false)
    runner.startNew { stopped -> runJob(stopped, startId) }
    return START_NOT_STICKY
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    // Android 15+: stop within seconds. The checkpoint is already on disk, so stopping now is safe.
    Log.w(TAG, "foreground service timeout (type $fgsType)")
    timedOut.set(true)
    runner.stop()
    JobBus.emit(JobEvent.State("timeout", "Android's daily limit for background work was reached. Open the app later to resume."))
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    runner.stop()
    super.onDestroy()
  }

  /** [startId] is this run's start: an old run finishing late must not stop the service a newer start owns. */
  private fun runJob(stopped: () -> Boolean, startId: Int) {
    val prefs = JobPrefs(this)
    // Not reference counted, renewed every window: held while windows keep finishing, and
    // released by itself within 10 minutes if the job hangs.
    val wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
      .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "whisperdemo:job")
      .apply { setReferenceCounted(false); acquire(WAKE_MS) }
    var model: WhisperModel? = null
    var stream: PcmStream? = null
    try {
      val fileUri = prefs.fileUri ?: error("no file chosen")
      val modelId = prefs.modelId ?: "base"
      JobBus.emit(JobEvent.State("loading"))
      val dir = modelDir(this, modelId)
      if (!File(dir, "encoder_model_quantized.onnx").exists()) error("model $modelId is not downloaded")
      model = WhisperModel(dir, File(cacheDir, "opt"), modelId, melFilters())
      Log.i(TAG, "model loaded in ${model.loadMillis} ms, pss=${Diagnostics.pssKb()} KB")
      val uri = Uri.parse(fileUri)
      stream = PcmStream(this, uri)
      val file = uri.path?.let { File(it) }
      val key = fileKey(file?.name ?: fileUri, file?.length() ?: -1)
      val out = jobDir(this)
      var lastPssAt = 0L
      var pss = Diagnostics.pssKb()
      JobBus.emit(JobEvent.State("running"))
      val job = TranscriptionJob(
        stream, model, TranscriptFile(File(out, "transcript.jsonl")), CheckpointStore(out), key, modelId,
        onProgress = { p ->
          wake.acquire(WAKE_MS)
          if (prefs.failures != 0) prefs.clearFailures()
          val now = System.currentTimeMillis()
          if (now - lastPssAt >= PSS_EVERY_MS) { pss = Diagnostics.pssKb(); lastPssAt = now }
          JobBus.emit(JobEvent.ProgressEvent(p, pss))
          updateNotification(p)
        },
        shouldStop = stopped,
      )
      val result = job.run()
      if (result == JobResult.FAILED) {
        val message = job.lastError ?: "the job stopped with an error"
        prefs.recordFailure(message)
        JobBus.emit(JobEvent.State("failed", message))
      } else {
        JobBus.emit(JobEvent.State(when {
          result == JobResult.COMPLETED -> "completed"
          timedOut.get() -> "timeout"
          else -> "stopped"
        }))
      }
    } catch (t: Throwable) {
      Log.e(TAG, "job failed", t)
      val message = t.message ?: t.javaClass.simpleName
      prefs.recordFailure(message)
      JobBus.emit(JobEvent.State("failed", message))
    } finally {
      runCatching { stream?.close() }
      runCatching { model?.close() }
      if (wake.isHeld) wake.release()
      if (stopSelfResult(startId)) stopForeground(STOP_FOREGROUND_REMOVE)
    }
  }

  private fun melFilters(): FloatArray {
    val bytes = assets.open("mel_filters_80x201.bin").use { it.readBytes() }
    val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    return FloatArray(fb.remaining()).also { fb.get(it) }
  }

  private fun startInForeground(text: String) {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CHANNEL, "Transcription", NotificationManager.IMPORTANCE_LOW))
    val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
      else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    startForeground(NOTIFICATION_ID, notification(text, 0), type)
  }

  private fun updateNotification(p: Progress) {
    val pct = if (p.durationUs > 0) (p.offsetUs * 100 / p.durationUs).toInt() else 0
    val text = "%d%% · %.1f of %.1f h".format(pct, p.offsetUs / 3.6e9, p.durationUs / 3.6e9)
    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text, pct))
  }

  private fun notification(text: String, pct: Int): Notification =
    Notification.Builder(this, CHANNEL)
      .setSmallIcon(applicationInfo.icon)
      .setContentTitle("Transcribing audiobook")
      .setContentText(text)
      .setProgress(100, pct, pct == 0)
      .setOngoing(true)
      .build()
}
