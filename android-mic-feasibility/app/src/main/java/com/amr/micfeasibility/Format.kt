package com.amr.micfeasibility

object Format {
    fun duration(ms: Long): String {
        val s = ms / 1000
        return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    }
    fun mb(bytes: Long) = "%.1f MB".format(bytes / 1024.0 / 1024.0)
    fun db(v: Float?) = v?.let { "%.1f dBFS".format(it) } ?: "n/a"
    fun pct(part: Long, whole: Long) = if (whole == 0L) "n/a" else "${100 * part / whole}%"
}
