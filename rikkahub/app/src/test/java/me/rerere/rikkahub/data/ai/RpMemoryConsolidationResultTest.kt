package me.rerere.rikkahub.data.ai

import org.junit.Assert.assertFalse
import org.junit.Test

class RpMemoryConsolidationResultTest {
    @Test
    fun secondaryCompressionFailurePreventsWatermarkAdvance() {
        val result = RpMemorySummaryResult(
            entries = emptyList(),
            secondaryError = "summary failed",
        )

        assertFalse(result.canAdvanceWatermark())
    }
}
