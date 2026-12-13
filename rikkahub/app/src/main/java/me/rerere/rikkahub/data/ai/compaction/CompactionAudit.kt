package me.rerere.rikkahub.data.ai.compaction

import java.util.Locale

data class AuditResult(
    val ok: Boolean,
    val issues: List<String>,
    val coverage: Double,
)

object CompactionAudit {
    private val requirementMarkers = Regex(
        """(必须|务必|不得|不要|不能|禁止|需要|要求|请|允许|保留|删除|修改|修复|实现|添加|移除|设置|输出|路径|文件|(?<![a-z])(?:must|should|need|never|only|keep|remove|add|fix|implement|require|use|set|output|path|file)(?![a-z]))""",
        RegexOption.IGNORE_CASE,
    )
    private val numericFact = Regex(
        """(-?\d+(?:\.\d+)?)\s*(%|ms|s|m|h|kb|mb|gb|k|m|b|分钟|小时|天|秒|个|条|次|字符|字节|token|万|亿|元|块|年|月|日)?""",
        RegexOption.IGNORE_CASE,
    )
    private val polarityPairs = listOf(
        "允许" to "禁止",
        "可以" to "不得",
        "必须" to "不要",
        "开启" to "关闭",
        "成功" to "失败",
        "增加" to "减少",
        "打开" to "关闭",
        "保留" to "删除",
    )
    private val approvalWords = Regex("""(已批准|已授权|用户同意|approved|authorized)""", RegexOption.IGNORE_CASE)

    fun audit(
        profile: CompactionProfile,
        sourceUserMessages: List<String>,
        summary: String,
        coverageThreshold: Double = NativeCompactionDefaults.AUDIT_COVERAGE_THRESHOLD,
    ): AuditResult {
        val issues = mutableListOf<String>()
        if (summary.isBlank()) return AuditResult(false, listOf("empty-summary"), 0.0)

        val expected = if (profile == CompactionProfile.NORMAL) 9 else 6
        val headings = (1..expected).map { "## $it." }
        var cursor = 0
        headings.forEach { heading ->
            val index = summary.indexOf(heading, cursor)
            if (index < 0) {
                issues += "missing-heading:$heading"
            } else {
                cursor = index + heading.length
            }
        }
        if (profile == CompactionProfile.NORMAL && summary.contains("```")) {
            issues += "code-fence"
        }

        val source = sourceUserMessages.joinToString("\n")
        val requirements = extractRequirements(sourceUserMessages)
        val coverage = if (requirements.isEmpty()) 1.0 else coverage(requirements.joinToString("\n"), summary)
        if (requirements.isNotEmpty() && coverage < coverageThreshold) {
            issues += "coverage:${"%.2f".format(coverage)}"
        }

        if (approvalWords.containsMatchIn(summary) && !approvalWords.containsMatchIn(source)) {
            issues += "provenance:approval-not-in-source"
        }

        if (profile == CompactionProfile.NORMAL) {
            val requirementText = requirements.joinToString("\n")
            numericIssues(requirementText, summary).forEach { issues += it }
            polarityIssues(requirementText, summary).forEach { issues += it }
        }
        return AuditResult(ok = issues.isEmpty(), issues = issues, coverage = coverage)
    }

    private fun extractRequirements(messages: List<String>): List<String> =
        messages.flatMap { message ->
            message.split(Regex("""\n|。|；|;""" ))
                .map { it.trim() }
                .filter { it.length >= 8 && requirementMarkers.containsMatchIn(it) }
        }

    private fun coverage(source: String, summary: String): Double {
        val sourceTokens = tokens(source)
        if (sourceTokens.isEmpty()) return 1.0
        val summaryTokens = tokens(summary)
        val hit = sourceTokens.count { it in summaryTokens }
        return hit.toDouble() / sourceTokens.size
    }

    private fun tokens(text: String): Set<String> {
        val normalized = normalize(text)
        val out = HashSet<String>()
        Regex("""[a-z0-9_]{3,}""").findAll(normalized).forEach { out += it.value }
        val cjk = Regex("""[\u4E00-\u9FFF\u3400-\u4DBF]""").findAll(normalized).map { it.value }.toList()
        for (index in 0 until cjk.size - 1) out += cjk[index] + cjk[index + 1]
        return out
    }

    private fun numericIssues(source: String, summary: String): List<String> {
        val sourceFacts = numericFacts(source)
        if (sourceFacts.isEmpty()) return emptyList()
        val summaryFacts = numericFacts(summary)
        val issues = mutableListOf<String>()
        sourceFacts.forEach { fact ->
            if (fact !in summaryFacts && fact.first !in summaryFacts.map { it.first }) {
                issues += "numeric-missing:${fact.first}${fact.second}"
            }
        }
        return issues
    }

    private fun numericFacts(text: String): List<Pair<String, String>> =
        numericFact.findAll(normalize(text))
            .map { match ->
                match.groupValues[1].trimEnd('.') to match.groupValues[2].lowercase(Locale.ROOT)
            }
            .filter { it.first.length > 0 && (it.second.isNotEmpty() || it.first.length >= 3) }
            .toList()

    private fun polarityIssues(source: String, summary: String): List<String> {
        val issues = mutableListOf<String>()
        val sourceNormalized = normalize(source)
        val summaryNormalized = normalize(summary)
        polarityPairs.forEach { (positive, negative) ->
            if (positive in sourceNormalized && negative in summaryNormalized && positive !in summaryNormalized) {
                issues += "polarity:$positive->$negative"
            }
            if (negative in sourceNormalized && positive in summaryNormalized && negative !in summaryNormalized) {
                issues += "polarity:$negative->$positive"
            }
        }
        return issues
    }

    private fun normalize(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace('\u3000', ' ')
        .replace(Regex("""\s+"""), " ")
}
