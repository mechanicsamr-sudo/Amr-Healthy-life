package com.amr.micfeasibility

import android.content.Context
import android.content.SharedPreferences

/**
 * Shared, persisted test state. The recorder thread, the service's broadcast
 * receivers and the UI all read and write here. Counters are saved to
 * SharedPreferences every few seconds so the evidence survives a process kill
 * or a device restart.
 */
object TestState {
    // ---- counter keys (all Long) ----
    const val SESSION_START = "session_start"
    const val REC_MS = "rec_ms"
    const val FG_MS = "fg_ms"; const val FG_BLOCKS = "fg_blocks"; const val FG_NZ = "fg_nz"; const val FG_DB = "fg_db"
    const val BG_MS = "bg_ms"; const val BG_BLOCKS = "bg_blocks"; const val BG_NZ = "bg_nz"; const val BG_DB = "bg_db"
    const val LOCK_MS = "lock_ms"; const val LOCK_BLOCKS = "lock_blocks"; const val LOCK_NZ = "lock_nz"; const val LOCK_DB = "lock_db"
    const val CALL_MS = "call_ms"; const val CALL_BLOCKS = "call_blocks"; const val CALL_NZ = "call_nz"; const val CALL_DB = "call_db"
    const val CALLS = "calls"; const val CALL_SILENCED = "call_silenced"
    const val INTERRUPTIONS = "interruptions"; const val RECOVERIES = "recoveries"
    const val SILENCED_EVENTS = "silenced_events"; const val ZERO_EPISODES = "zero_episodes"
    const val READ_ERRORS = "read_errors"; const val INIT_FAILURES = "init_failures"
    const val PROCESS_DEATHS = "process_deaths"; const val STICKY_RESTARTS = "sticky_restarts"
    const val SCREEN_OFF = "screen_off"; const val SCREEN_ON = "screen_on"; const val UNLOCKS = "unlocks"
    const val LONGEST_RUN_MS = "longest_run_ms"
    const val GAPS = "gaps"; const val GAP_MS = "gap_ms"
    const val BOOTS_DURING_TEST = "boots"; const val BOOT_RESUME_OK = "boot_resume_ok"
    const val FILES = "files"; const val BYTES = "bytes"
    const val FOCUS_LOSS = "focus_loss"

    private const val PREFS = "mic_test"
    private lateinit var prefs: SharedPreferences
    private val counters = HashMap<String, Long>()

    // ---- live (not persisted) ----
    @Volatile var running = false
    @Volatile var levelDb = -90f
    @Volatile var peakDb = -90f
    @Volatile var silencedNow = false
    @Volatile var zeroDataNow = false
    @Volatile var audioSource = "-"
    @Volatile var currentFile = "-"
    @Volatile var screenOn = true
    @Volatile var keyguardLocked = false
    @Volatile var appInForeground = false
    @Volatile var callState = "IDLE"          // from TelephonyCallback, if permitted
    @Volatile var audioMode = "NORMAL"        // from AudioManager
    @Volatile var wakeLockHeld = false
    @Volatile var focusState = "not requested"
    @Volatile var otherCaptureSessions = 0
    @Volatile var currentRunStartMs = 0L
    val levelHistory = FloatArray(150) { -90f }
    @Volatile var historyPos = 0

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this) {
            counters.clear()
            prefs.all.forEach { (k, v) -> if (k.startsWith("c_") && v is Long) counters[k.removePrefix("c_")] = v }
        }
    }

    // ---- counters ----
    @Synchronized fun get(key: String): Long = counters[key] ?: 0L
    @Synchronized fun add(key: String, delta: Long = 1) { counters[key] = (counters[key] ?: 0L) + delta }
    @Synchronized fun set(key: String, value: Long) { counters[key] = value }
    @Synchronized fun max(key: String, value: Long) { if (value > get(key)) counters[key] = value }

    @Synchronized
    fun persist() {
        val e = prefs.edit()
        counters.forEach { (k, v) -> e.putLong("c_$k", v) }
        e.apply()
    }

    @Synchronized
    fun resetSession() {
        counters.clear()
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith("c_") || it.startsWith("s_") }.forEach { e.remove(it) }
        e.apply()
        set(SESSION_START, System.currentTimeMillis())
        persist()
    }

    /** Average dBFS over non-silent blocks, stored as centi-dB sums. */
    fun avgDb(sumKey: String, nzKey: String): Float? {
        val nz = get(nzKey)
        return if (nz == 0L) null else get(sumKey) / 100f / nz
    }

    fun pushLevel(db: Float) {
        levelHistory[historyPos] = db
        historyPos = (historyPos + 1) % levelHistory.size
    }

    // ---- persisted flags and text ----
    /** True while a test should be running. Stays true if the process is killed. */
    var testActive: Boolean
        get() = prefs.getBoolean("test_active", false)
        set(v) { prefs.edit().putBoolean("test_active", v).apply() }

    var bootResumePending: Boolean
        get() = prefs.getBoolean("boot_resume_pending", false)
        set(v) { prefs.edit().putBoolean("boot_resume_pending", v).apply() }

    var holdAudioFocus: Boolean
        get() = prefs.getBoolean("hold_focus", false)
        set(v) { prefs.edit().putBoolean("hold_focus", v).apply() }

    fun text(key: String): String = prefs.getString("s_$key", "") ?: ""
    fun setText(key: String, value: String) { prefs.edit().putString("s_$key", value).apply() }

    // Tester verdicts survive session resets: key "v_<index>"
    fun verdict(i: Int): String = prefs.getString("v_$i", "NOT TESTED") ?: "NOT TESTED"
    fun setVerdict(i: Int, v: String) { prefs.edit().putString("v_$i", v).apply() }
}
