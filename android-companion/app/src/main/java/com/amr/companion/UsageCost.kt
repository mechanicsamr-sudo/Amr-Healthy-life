package com.amr.companion

/**
 * Published Anthropic per-million-token prices (USD) for the selectable models,
 * as listed in Anthropic's model table cached 2026-11-03. Used only for a
 * rough estimate; real billing is in the Anthropic console.
 */
object UsageCost {
    data class Price(val inPerM: Double, val outPerM: Double)
    val models = linkedMapOf(
        "claude-opus-5-5" to Price(4.0, 20.0),
        "claude-sonnet-5-5" to Price(2.0, 10.0),
        "claude-haiku-5-5" to Price(0.10, 0.50),
    )
    fun estimate(model: String, inTok: Long, outTok: Long): Double {
        val p = models[model] ?: models.getValue("claude-opus-5-5")
        return inTok / 1e6 * p.inPerM + outTok / 1e6 * p.outPerM
    }
}
