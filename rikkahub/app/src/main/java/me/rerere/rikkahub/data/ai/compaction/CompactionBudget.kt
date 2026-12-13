package me.rerere.rikkahub.data.ai.compaction

import kotlin.math.max
import kotlin.math.min

data class CompactionBudget(
    val window: Int,
    val headroom: Int,
    val threshold: Int,
    val hardLimit: Int,
    val retainTokens: Int,
)

object CompactionBudgetCalculator {
    fun compute(contextLength: Int): CompactionBudget {
        val window = if (contextLength > 0) contextLength else 200_000
        val headroom = min(
            NativeCompactionDefaults.HEADROOM_TOKENS,
            max(NativeCompactionDefaults.MIN_HEADROOM_TOKENS, (window * 0.15).toInt()),
        )
        val threshold = min(
            (window * NativeCompactionDefaults.THRESHOLD_RATIO).toInt(),
            window - headroom,
        )
        val hardLimit = window - headroom
        val retain = max(
            NativeCompactionDefaults.MIN_RETAIN_TOKENS,
            (window * NativeCompactionDefaults.RETAIN_RATIO).toInt(),
        )
        return CompactionBudget(
            window = window,
            headroom = headroom,
            threshold = threshold.coerceAtLeast(1),
            hardLimit = hardLimit.coerceAtLeast(1),
            retainTokens = retain,
        )
    }

    fun shouldCompact(usedTokens: Int, budget: CompactionBudget): Boolean =
        usedTokens >= budget.threshold

    fun needsSnip(usedTokens: Int, budget: CompactionBudget): Boolean =
        usedTokens >= budget.hardLimit
}
