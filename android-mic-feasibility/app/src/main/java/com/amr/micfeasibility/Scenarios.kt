package com.amr.micfeasibility

import com.amr.micfeasibility.TestState as S

/**
 * Automatic evidence for each test scenario. The app never marks a scenario
 * PASSED by itself: it only reports what it measured. The tester records the
 * verdict after checking the phone (and, for calls, listening to the WAV).
 */
object Scenarios {
    enum class Status(val label: String) { NO_DATA("NO DATA"), CAPTURED("DATA CAPTURED"), ANOMALY("ANOMALY – CHECK") }
    data class Evidence(val status: Status, val text: String)

    val titles = listOf(
        "1. Recording, app in foreground",
        "2. Recording, screen locked",
        "3. Recording while using other apps",
        "4. Continuous recording ≥ 60 min",
        "5. Interruption and recovery",
        "6. Screen off / on",
        "7. Restart + user-authorized resume",
        "8. Microphone during a cellular call",
        "9. Other party's voice during a call",
    )

    val verdicts = listOf("NOT TESTED", "PASS", "FAIL", "PARTIAL")

    private fun bucket(ms: String, blocks: String, nz: String, db: String, minMs: Long): Evidence {
        val t = S.get(ms); val b = S.get(blocks); val n = S.get(nz)
        val text = "${Format.duration(t)} recorded · non-silent ${Format.pct(n, b)} · avg ${Format.db(S.avgDb(db, nz))}"
        val st = when {
            t < minMs -> Status.NO_DATA
            b > 0 && n * 100 / b < 90 -> Status.ANOMALY
            else -> Status.CAPTURED
        }
        return Evidence(st, text)
    }

    fun evidence(i: Int): Evidence = when (i) {
        0 -> bucket(S.FG_MS, S.FG_BLOCKS, S.FG_NZ, S.FG_DB, 60_000)
        1 -> bucket(S.LOCK_MS, S.LOCK_BLOCKS, S.LOCK_NZ, S.LOCK_DB, 60_000)
        2 -> bucket(S.BG_MS, S.BG_BLOCKS, S.BG_NZ, S.BG_DB, 60_000)
        3 -> {
            val run = S.get(S.LONGEST_RUN_MS); val total = S.get(S.REC_MS)
            val text = "Longest uninterrupted run ${Format.duration(run)} · total ${Format.duration(total)} · gaps ${S.get(S.GAPS)} (${S.get(S.GAP_MS)} ms)"
            Evidence(when {
                run >= RecorderService.CONTINUOUS_TARGET_MS && S.get(S.GAPS) == 0L -> Status.CAPTURED
                run >= RecorderService.CONTINUOUS_TARGET_MS -> Status.ANOMALY
                else -> Status.NO_DATA
            }, text)
        }
        4 -> {
            val text = "Interruptions ${S.get(S.INTERRUPTIONS)} (silenced ${S.get(S.SILENCED_EVENTS)}, zero-data ${S.get(S.ZERO_EPISODES)}, read errors ${S.get(S.READ_ERRORS)}, mic busy/failed ${S.get(S.INIT_FAILURES)}, process deaths ${S.get(S.PROCESS_DEATHS)}) · recoveries ${S.get(S.RECOVERIES)}"
            Evidence(when {
                S.get(S.INTERRUPTIONS) == 0L -> Status.NO_DATA
                S.get(S.RECOVERIES) == 0L -> Status.ANOMALY
                else -> Status.CAPTURED
            }, text)
        }
        5 -> {
            val text = "Screen off ${S.get(S.SCREEN_OFF)}× · on ${S.get(S.SCREEN_ON)}× · unlocks ${S.get(S.UNLOCKS)} · locked audio non-silent ${Format.pct(S.get(S.LOCK_NZ), S.get(S.LOCK_BLOCKS))}"
            val lockOk = S.get(S.LOCK_BLOCKS) > 0 && S.get(S.LOCK_NZ) * 100 / S.get(S.LOCK_BLOCKS) >= 90
            Evidence(when {
                S.get(S.SCREEN_OFF) == 0L || S.get(S.SCREEN_ON) == 0L -> Status.NO_DATA
                !lockOk -> Status.ANOMALY
                else -> Status.CAPTURED
            }, text)
        }
        6 -> {
            val text = "Restarts during test ${S.get(S.BOOTS_DURING_TEST)} · resumed after restart ${S.get(S.BOOT_RESUME_OK)}" +
                if (S.bootResumePending) " · WAITING for you to resume" else ""
            Evidence(when {
                S.get(S.BOOTS_DURING_TEST) == 0L -> Status.NO_DATA
                S.get(S.BOOT_RESUME_OK) == 0L -> Status.ANOMALY
                else -> Status.CAPTURED
            }, text)
        }
        7 -> {
            val b = S.get(S.CALL_BLOCKS); val n = S.get(S.CALL_NZ)
            val text = "Calls ${S.get(S.CALLS)} · in-call audio ${Format.duration(S.get(S.CALL_MS))} · non-silent ${Format.pct(n, b)} · avg ${Format.db(S.avgDb(S.CALL_DB, S.CALL_NZ))} · silenced by Android ${S.get(S.CALL_SILENCED)}×"
            Evidence(if (S.get(S.CALLS) == 0L) Status.NO_DATA else Status.CAPTURED, text)
        }
        else -> {
            val probe = S.text("probe")
            val text = if (probe.isBlank()) "Run 'Probe call-audio sources' during a call, then listen to the *_CALL.wav files."
                       else probe.trim().lines().takeLast(6).joinToString("\n")
            Evidence(if (probe.isBlank()) Status.NO_DATA else Status.CAPTURED, text)
        }
    }
}
