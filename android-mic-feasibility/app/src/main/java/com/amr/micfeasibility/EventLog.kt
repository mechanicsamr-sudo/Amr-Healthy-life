package com.amr.micfeasibility

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Timestamped event log. Every line goes to logcat, to an in-memory tail for
 * the UI, and to filesDir/events.log so it survives process death and reboot.
 */
object EventLog {
    private const val TAG = "MicFeasibility"
    private const val MAX_TAIL = 200
    private const val MAX_FILE_BYTES = 4L * 1024 * 1024

    private val tail = ArrayDeque<String>()
    private var file: File? = null
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "events.log")
        // Load the last lines so the UI shows history after a restart.
        file?.takeIf { it.exists() }?.readLines()?.takeLast(MAX_TAIL)?.forEach { tail.addLast(it) }
    }

    @Synchronized
    fun log(category: String, message: String) {
        val line = "${fmt.format(Date())} [$category] $message"
        Log.i(TAG, line)
        tail.addLast(line)
        while (tail.size > MAX_TAIL) tail.removeFirst()
        try {
            file?.let { f ->
                if (f.length() > MAX_FILE_BYTES) {
                    val keep = f.readLines().takeLast(5000)
                    f.writeText(keep.joinToString("\n", postfix = "\n"))
                }
                f.appendText(line + "\n")
            }
        } catch (_: Exception) {
            // Logging must never crash the recorder.
        }
    }

    @Synchronized
    fun tail(n: Int): List<String> = tail.toList().takeLast(n)

    @Synchronized
    fun fullText(maxLines: Int = 4000): String =
        file?.takeIf { it.exists() }?.readLines()?.takeLast(maxLines)?.joinToString("\n") ?: ""

    @Synchronized
    fun clear() {
        tail.clear()
        file?.delete()
    }
}
