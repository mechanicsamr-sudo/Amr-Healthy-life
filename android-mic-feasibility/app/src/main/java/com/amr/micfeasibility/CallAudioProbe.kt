package com.amr.micfeasibility

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Asks Android, through the public API only, whether an ordinary app may open
 * the call-audio sources. VOICE_CALL / VOICE_DOWNLINK / VOICE_UPLINK require
 * the system-only CAPTURE_AUDIO_OUTPUT permission, so the expected answer for
 * this app is "refused". The probe records what really happens on the device;
 * it does not try to work around a refusal.
 */
object CallAudioProbe {
    private val sources = listOf(
        MediaRecorder.AudioSource.VOICE_CALL to "VOICE_CALL (both sides)",
        MediaRecorder.AudioSource.VOICE_DOWNLINK to "VOICE_DOWNLINK (other party)",
        MediaRecorder.AudioSource.VOICE_UPLINK to "VOICE_UPLINK (your side, as sent)",
        MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION (mic, echo-cancelled)",
    )

    @SuppressLint("MissingPermission") // only called from the running service, which checked RECORD_AUDIO
    fun run(ctx: Context) {
        val callActive = TestState.callState == "OFFHOOK" || TestState.audioMode == "IN_CALL"
        EventLog.log("PROBE", "Call-audio source probe started. Call active=$callActive (state=${TestState.callState}, mode=${TestState.audioMode})")
        val results = StringBuilder()
        results.append("Probe at ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}, call active=$callActive\n")
        val rate = 16_000
        for ((src, name) in sources) {
            val line = try {
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val r = AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, 8000))
                if (r.state != AudioRecord.STATE_INITIALIZED) {
                    r.release(); "REFUSED (AudioRecord not initialized)"
                } else {
                    r.startRecording()
                    val buf = ShortArray(rate / 10)
                    var total = 0; var nonZero = 0; var sum = 0.0; var err = 0
                    val end = System.currentTimeMillis() + 1500
                    while (System.currentTimeMillis() < end) {
                        val n = r.read(buf, 0, buf.size)
                        if (n < 0) { err = n; break }
                        for (i in 0 until n) { val s = buf[i].toInt(); if (s != 0) nonZero++; sum += s.toDouble() * s }
                        total += n
                    }
                    val state = r.recordingState
                    r.stop(); r.release()
                    val db = if (total == 0 || sum == 0.0) null else 20 * log10(sqrt(sum / total) / 32768.0)
                    when {
                        err < 0 -> "OPENED but read error $err"
                        total == 0 -> "OPENED but no data (recordingState=$state)"
                        nonZero == 0 -> "OPENED, $total samples, ALL SILENCE (digital zeros)"
                        else -> "OPENED, $total samples, ${100 * nonZero / total}% non-zero, level ${"%.1f".format(db)} dBFS"
                    }
                }
            } catch (e: Exception) {
                "REFUSED (${e.javaClass.simpleName}: ${e.message})"
            }
            EventLog.log("PROBE", "$name -> $line")
            results.append("  $name -> $line\n")
        }
        results.append("  Note: 'OPENED' with audio on a call source would still need listening to the saved WAV to confirm whose voice it holds.\n")
        val prev = TestState.text("probe")
        TestState.setText("probe", (prev + results).takeLast(6000))
        EventLog.log("PROBE", "Probe finished")
    }
}
