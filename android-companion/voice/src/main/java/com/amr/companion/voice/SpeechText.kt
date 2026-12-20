package com.amr.companion.voice

/**
 * Splits a streamed reply into sentences, so each sentence can be spoken as
 * soon as it is complete instead of waiting for the whole reply.
 *
 * A sentence ends at a line break, or at . ! ? ؟ … ؛ ; followed by white
 * space (so "3.5", "10:30" and "file.pdf" are not split). Very long runs
 * without punctuation are cut at a comma or space to keep latency low.
 */
class SentenceChunker(private val maxPending: Int = 220) {
    private val buf = StringBuilder()

    /** Adds streamed text; returns the sentences that are now complete. */
    fun push(delta: String): List<String> {
        buf.append(delta)
        return drain(final = false)
    }

    /** End of the reply: returns everything still pending. */
    fun flush(): List<String> = drain(final = true)

    private fun drain(final: Boolean): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < buf.length) {
            val c = buf[i]
            if (c == '\n') {
                emit(buf.substring(start, i), out)
                start = i + 1
            } else if (c in TERMINATORS) {
                var j = i + 1
                while (j < buf.length && (buf[j] in TERMINATORS || buf[j] in CLOSERS)) j++
                if (j == buf.length && !final) break          // need the next character to decide
                if (j == buf.length || buf[j].isWhitespace()) {
                    val candidate = buf.substring(start, j)
                    if (!LIST_NUMBER.matches(candidate.trim())) {   // "1." of a numbered list is not a sentence
                        emit(candidate, out)
                        start = j
                    }
                }
                i = j - 1
            }
            i++
        }
        // Guard against long runs without punctuation.
        while (!final && buf.length - start > maxPending) {
            val window = buf.substring(start, start + maxPending)
            val cut = window.lastIndexOfAny(charArrayOf('،', ',', ' '))
            if (cut <= maxPending / 3) break
            emit(window.substring(0, cut + 1), out)
            start += cut + 1
        }
        if (final) {
            emit(buf.substring(start), out)
            start = buf.length
        }
        buf.delete(0, start)
        return out
    }

    private fun emit(s: String, out: MutableList<String>) {
        val t = s.trim()
        if (t.any { it.isLetterOrDigit() }) out += t
    }

    private companion object {
        const val TERMINATORS = ".!?؟…;؛"
        const val CLOSERS = "\"')»]"
        val LIST_NUMBER = Regex("""^\d{1,2}[.)]$""")
    }
}

/** Turns Markdown-ish reply text into plain text that reads well aloud. */
object TtsText {
    private val codeFence = Regex("```[\\s\\S]*?```")
    private val link = Regex("""\[([^\]]+)]\((?:[^)]+)\)""")
    private val url = Regex("""https?://\S+""")
    private val heading = Regex("""(?m)^\s{0,3}#{1,6}\s*""")
    private val bullet = Regex("""(?m)^\s*(?:[-*+•]|\d{1,2}[.)])\s+""")
    private val emphasis = Regex("""(\*\*|__|\*|_|~~|`)""")
    private val spaces = Regex("""\s+""")

    fun clean(s: String): String = s
        .replace(codeFence, " ")
        .replace(link, "$1")
        .replace(url, " ")
        .replace(heading, "")
        .replace(bullet, "")
        .replace(emphasis, "")
        .replace(spaces, " ")
        .trim()
}

/** Very small script detector used to choose an Arabic or English voice per sentence. */
object Script {
    fun isMostlyArabic(s: String): Boolean {
        var ar = 0; var lat = 0
        for (c in s) {
            when {
                c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF' -> ar++
                c in 'a'..'z' || c in 'A'..'Z' -> lat++
            }
        }
        return ar > 0 && ar >= lat / 2
    }
}

/** Speech-recognizer loudness (dB, roughly -2..10) to a 0..1 level for the avatar. */
fun rmsToLevel(rmsDb: Float): Float = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
