package me.rerere.rikkahub.data.ai.compaction

/** Mirrors dsh-compaction-weave 0.7.2 defaults; no user-facing settings. */
object NativeCompactionDefaults {
    const val THRESHOLD_RATIO = 0.8
    const val MINIMUM_REDUCTION_RATIO = 0.2
    const val HEADROOM_TOKENS = 33_000
    const val MIN_HEADROOM_TOKENS = 1_024
    const val RETAIN_RATIO = 0.16
    const val MIN_RETAIN_TOKENS = 8_192

    const val PRESERVE_RECENT_MESSAGES = 32
    const val PRESERVE_RECENT_USER_TOKENS = 4_096
    const val CACHE_MAX_CHECKPOINTS = 4

    const val SUMMARY_TARGET_CHARS = 4_000
    const val INTERMEDIATE_SUMMARY_TARGET_CHARS = 2_400
    const val SUMMARY_MAX_TOKENS = 8_192
    const val SUMMARY_RETRY_COUNT = 2
    const val SUMMARY_TIMEOUT_MS = 180_000L

    const val OBSERVATION_MASK_CHARS = 4_000
    const val OBSERVATION_HEAD_CHARS = 300
    const val OBSERVATION_TAIL_CHARS = 300

    const val PERSISTED_OUTPUT_CHARS = 32_768
    const val PERSISTED_HEAD_CHARS = 1_200
    const val PERSISTED_TAIL_CHARS = 1_200

    const val MICROCOMPACT_CHARS = 2_000
    const val MICROCOMPACT_HEAD_CHARS = 200
    const val MICROCOMPACT_TAIL_CHARS = 200
    const val MICROCOMPACT_KEEP_RECENT_TOOLS = 4

    const val SNIP_KEEP_RECENT_TURNS = 2
    const val SNIP_KEEP_RECENT_TOKENS = 8_192
    const val SNIP_MIN_SAVINGS_TOKENS = 1_024
    const val SNIP_MAX_SPANS = 4

    const val AUDIT_COVERAGE_THRESHOLD = 0.6

    val EXCLUDED_TOOLS = setOf(
        "search_web",
        "workspace_read_file",
        "show_image",
    )
}
