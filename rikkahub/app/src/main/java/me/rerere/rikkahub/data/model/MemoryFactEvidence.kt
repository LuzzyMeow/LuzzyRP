package me.rerere.rikkahub.data.model

import java.security.MessageDigest

/** A model-proposed citation; every ID is validated against the live conversation before persistence. */
data class MemoryFactEvidence(
    val factText: String,
    val sources: List<MemoryFactSourceRef>,
)

data class MemoryFactSourceRef(
    val conversationId: String,
    val nodeId: String,
    val messageId: String,
)

fun memoryFactHash(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.trim().toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

fun memorySourceTextHash(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.trim().toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

fun memoryFactLines(content: String): Set<String> = content.lineSequence()
    .map { it.trim() }
    .filter { it.matches(Regex("^[-*+]\\s+\\[stated]\\s+.+$", RegexOption.IGNORE_CASE)) }
    .toSet()
