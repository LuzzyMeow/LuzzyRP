package me.rerere.rikkahub.data.ai.rtk

/**
 * Command-aware output filters.
 *
 * The DSH rtk plugin rewrites commands and lets the rtk binary filter at the
 * source. Native LuzzyRi deliberately runs the original command and filters
 * only its output, so no command semantics can change.
 */
object CommandFilters {
    private val PASS_LINE = Regex(
        """^\s*(?:PASS\b|ok\s+\d+\b|[✓✔]\s+\S|---\s*PASS:|.*\.\.\.\s*ok\s*$|.*\bPASSED\b|TAP version \d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val FAIL_LINE = Regex(
        """(?:FAIL|FAILED|AssertionError|Traceback|panicked|panic:|error\s+TS\d+|npm\s+ERR!|[1-9]\d*\s+failed|failed\s*[:=]\s*[1-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val SUMMARY_LINE = Regex(
        """(?:test result:|Tests:|Test Suites:|passed|failed|duration|Finished|BUILD SUCCESSFUL|BUILD FAILED|elapsed|ok\s+\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val BUILD_LINE = Regex(
        """^\s*(?:Compiling|Building|Bundling|Transforming|Rendering|Linking|Downloading|Installing|Copying|Cleaning|Generating|\[\d+/\d+\]|added\s+\d+\s+packages|.*\b(?:webpack|vite|esbuild|tsc|rollup|gradle)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val DIAGNOSTIC_LINE = Regex(
        """(?:error|warning|failed|failure|fatal|exception|panic|ERR!)""",
        RegexOption.IGNORE_CASE,
    )
    private val GREP_HIT = Regex("""^([^:\r\n]{1,240}):(\d+)(?::(\d+))?:(.*)$""")

    fun apply(command: String?, text: String, exitCode: Int?): String {
        if (command.isNullOrBlank() || text.length < 512) return text
        if (exitCode != null && exitCode != 0) return text
        val verb = verbOf(command) ?: return text
        val filtered = when {
            verb in TEST_VERBS -> filterTestOutput(text)
            verb in BUILD_VERBS -> filterBuildOutput(text)
            verb in GREP_VERBS -> groupGrepOutput(text)
            else -> text
        }
        return if (filtered.length < text.length) filtered else text
    }

    private val TEST_VERBS = setOf("test", "pytest", "cargo-test", "gradle-test", "mvn-test")
    private val BUILD_VERBS = setOf("build", "compile", "tsc", "cargo-build", "gradle-build", "mvn-package")
    private val GREP_VERBS = setOf("grep", "rg", "ag", "ack")

    private fun verbOf(command: String): String? {
        val tokens = command.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            if (token == "sudo" || token == "env" || token == "time" || token == "nohup" ||
                token == "nice" || token == "command" || token == "builtin" || token == "exec"
            ) {
                index++
                continue
            }
            if (token.contains('=') && !token.startsWith("-")) {
                index++
                continue
            }
            break
        }
        if (index >= tokens.size) return null
        val first = tokens[index]
        val second = tokens.getOrNull(index + 1).orEmpty()
        return when {
            first.endsWith("pytest") -> "pytest"
            first == "cargo" && second == "test" -> "cargo-test"
            first == "cargo" && second == "build" -> "cargo-build"
            first in setOf("npm", "pnpm", "yarn", "bun") && second == "test" -> "test"
            first in setOf("npm", "pnpm", "yarn", "bun") && second == "run" && tokens.getOrNull(index + 2) == "build" -> "build"
            first in setOf("npm", "pnpm", "yarn", "bun") && second == "run" && tokens.getOrNull(index + 2) == "test" -> "test"
            first.endsWith("gradlew") && second == "test" -> "gradle-test"
            first.endsWith("gradlew") && second in setOf("build", "assembleDebug", "assembleRelease") -> "gradle-build"
            first == "gradle" && second == "test" -> "gradle-test"
            first == "gradle" && second in setOf("build", "assembleDebug", "assembleRelease") -> "gradle-build"
            first == "mvn" && second == "test" -> "mvn-test"
            first == "mvn" && second in setOf("package", "install") -> "mvn-package"
            first.endsWith("tsc") -> "tsc"
            first in setOf("grep", "rg", "ag", "ack") -> "grep"
            first in setOf("build", "compile") -> "build"
            else -> null
        }
    }

    private fun filterTestOutput(text: String): String {
        val lines = text.split('\n')
        if (lines.size < 12) return text
        val pass = lines.count { PASS_LINE.containsMatchIn(it) }
        val fail = lines.count { FAIL_LINE.containsMatchIn(it) }
        if (pass < 8 || fail > 0) return text
        val kept = mutableListOf<String>()
        var omitted = 0
        lines.forEachIndexed { index, line ->
            val keep = index < 4 || index >= lines.size - 8 || SUMMARY_LINE.containsMatchIn(line)
            if (keep) kept += line else omitted++
        }
        if (omitted < 8) return text
        return kept.joinToString("\n") + "\n[rtk] omitted $omitted passing lines"
    }

    private fun filterBuildOutput(text: String): String {
        val lines = text.split('\n')
        if (lines.size < 12) return text
        val buildLines = lines.count { BUILD_LINE.containsMatchIn(it) }
        if (buildLines < 8) return text
        if (lines.any { FAIL_LINE.containsMatchIn(it) }) return text
        val kept = mutableListOf<String>()
        var omitted = 0
        lines.forEachIndexed { index, line ->
            val keep = index >= lines.size - 15 ||
                DIAGNOSTIC_LINE.containsMatchIn(line) ||
                SUMMARY_LINE.containsMatchIn(line)
            if (keep) kept += line else omitted++
        }
        if (omitted < 8) return text
        return kept.joinToString("\n") + "\n[rtk] omitted $omitted build lines"
    }

    private fun groupGrepOutput(text: String): String {
        val lines = text.split('\n')
        if (lines.size < 20) return text
        val hits = lines.mapNotNull { line ->
            val match = GREP_HIT.matchEntire(line) ?: return@mapNotNull null
            val path = match.groupValues[1]
            val lineNo = match.groupValues[2]
            val column = match.groupValues[3]
            val content = match.groupValues[4]
            Triple(path, if (column.isEmpty()) lineNo else "$lineNo:$column", content)
        }
        if (hits.size < lines.size - 2) return text
        val files = hits.map { it.first }.distinct()
        if (files.size < 3) return text
        val grouped = buildString {
            files.forEach { path ->
                val entries = hits.filter { it.first == path }
                append(path).append(" (").append(entries.size).append(')').append('\n')
                entries.forEach { (_, lineNo, content) ->
                    append("  ").append(lineNo).append(": ").append(content).append('\n')
                }
            }
        }.trimEnd()
        return if (grouped.length < text.length) grouped else text
    }
}
