package io.nekohasekai.sagernet

import android.os.SystemClock
import android.util.Log

/**
 * Coarse cold-start marks. The splash keeps the window for seconds on mid-range phones, and the
 * only way to know which phase owns them is to timestamp them:
 *
 *     adb logcat -s Startup
 */
object StartupTrace {

    private val origin = SystemClock.elapsedRealtime()

    fun mark(label: String) {
        Log.i("Startup", "+${SystemClock.elapsedRealtime() - origin}ms $label")
    }
}
