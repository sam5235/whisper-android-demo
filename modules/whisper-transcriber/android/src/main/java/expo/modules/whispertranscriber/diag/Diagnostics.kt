package expo.modules.whispertranscriber.diag

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug

object Diagnostics {
  /** The app process's total PSS in KB (same figure as `dumpsys meminfo` TOTAL PSS). */
  fun pssKb(): Long {
    val mi = Debug.MemoryInfo()
    Debug.getMemoryInfo(mi)
    return mi.totalPss.toLong()
  }

  /** Why Android ended this app's recent processes (API 30+). */
  fun exitReasons(context: Context, max: Int = 20): List<Map<String, Any>> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return am.getHistoricalProcessExitReasons(context.packageName, 0, max).map {
      mapOf(
        "timestamp" to it.timestamp.toDouble(),
        "reason" to reasonName(it.reason),
        "description" to (it.description ?: ""),
        "pssKb" to it.pss.toDouble(),
      )
    }
  }

  private fun reasonName(r: Int) = when (r) {
    1 -> "EXIT_SELF"; 2 -> "SIGNALED"; 3 -> "LOW_MEMORY"; 4 -> "CRASH"; 5 -> "CRASH_NATIVE"
    6 -> "ANR"; 7 -> "INITIALIZATION_FAILURE"; 8 -> "PERMISSION_CHANGE"; 9 -> "EXCESSIVE_RESOURCE_USAGE"
    10 -> "USER_REQUESTED"; 11 -> "USER_STOPPED"; 12 -> "DEPENDENCY_DIED"; 13 -> "OTHER"
    14 -> "FREEZER"; 15 -> "PACKAGE_STATE_CHANGE"; 16 -> "PACKAGE_UPDATED"
    else -> "UNKNOWN($r)"
  }
}
