package com.amr.companion

import com.amr.companion.ai.AiError
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageCostTest {
    @Test fun opusEstimate() = assertEquals(4.0 + 20.0, UsageCost.estimate("claude-opus-5-5", 1_000_000, 1_000_000), 1e-9)
    @Test fun unknownModelFallsBackToOpusPrice() = assertEquals(0.004, UsageCost.estimate("x", 1000, 0), 1e-9)
    @Test fun storedErrorIsParsed() {
        assertEquals(AiError.Kind.INVALID_KEY, ChatController.errorKind("INVALID_KEY\n401 detail"))
        assertEquals(null, ChatController.errorKind("normal text"))
    }
}
