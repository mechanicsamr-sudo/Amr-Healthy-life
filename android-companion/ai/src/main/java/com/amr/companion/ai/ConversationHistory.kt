package com.amr.companion.ai

/**
 * Turns stored chat rows into a valid Messages API history: starts with a
 * user turn, alternates roles, has no empty turns, and keeps only the most
 * recent part when it is long.
 */
object ConversationHistory {
    data class Row(val role: ChatTurn.Role, val text: String, val usable: Boolean)

    fun build(rows: List<Row>, maxTurns: Int = 40, maxChars: Int = 60_000): List<ChatTurn> {
        val merged = ArrayList<ChatTurn>()
        for (r in rows) {
            if (!r.usable || r.text.isBlank()) continue
            val last = merged.lastOrNull()
            if (last != null && last.role == r.role) {
                merged[merged.size - 1] = ChatTurn(r.role, last.text + "\n\n" + r.text)
            } else merged += ChatTurn(r.role, r.text)
        }
        // Keep the most recent turns within both limits.
        val out = ArrayDeque<ChatTurn>()
        var chars = 0
        for (t in merged.asReversed()) {
            if (out.size >= maxTurns || chars + t.text.length > maxChars) break
            out.addFirst(t); chars += t.text.length
        }
        while (out.isNotEmpty() && out.first().role != ChatTurn.Role.USER) out.removeFirst()
        while (out.isNotEmpty() && out.last().role != ChatTurn.Role.USER) out.removeLast()
        return out.toList()
    }
}
