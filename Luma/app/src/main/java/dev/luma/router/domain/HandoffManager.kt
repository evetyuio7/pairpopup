package dev.luma.router.domain

data class Line(val role: String, val text: String)
object Redact {
    private val credential = Regex("""(?i)(?:bearer\s+|(?:api[_ -]?key|password|secret|access[_-]?token)\s*[:=]\s*["']?)[^\s"',}]+|(?:sk-|AIza|github_pat_|ghp_)[\w-]{10,}""")
    fun clean(text: String, secrets: Collection<String> = emptyList()): String =
        secrets.filter { it.isNotBlank() }.fold(text) { s,key -> s.replace(key, "[redacted]") }
            .replace(credential, "[redacted]")
}
class HandoffManager {
    // Pins and the original objective have priority. Refuse oversized pins instead of silently dropping them.
    fun build(goal: String, history: List<Line>, pins: String, budget: Int,
              previous: String = "", summary: String = ""): String {
        val size = budget.coerceIn(256,4096) * 4
        val fixed = "Pinned facts\n$pins\nGoal\n${goal.take(size/6)}\n"
        require(fixed.length <= size / 2) { "Shorten pinned facts or increase the summary budget." }
        val lines = history.flatMap { it.text.lines() }.filter { it.isNotBlank() }
        fun find(pattern: String) = lines.asReversed().filter { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .distinct().take(3).joinToString(" · ")
        val sections = linkedMapOf(
            "Summary" to summary.ifBlank { history.takeLast(8).joinToString(" ") { it.text.take(100) } },
            "Decisions" to find("choose|agreed|use |decided|selected"),
            "Facts" to find(" is | are | = |fact"),
            "Style" to find("tone|prefer|style|please|always"),
            "Files and state" to find("\\.[a-z]{1,6}\\b|created|edited|function|class "),
            "Next" to find("next|still|need|remaining|continue"),
            "Questions" to find("[?]"),
            "Exact wording" to find("[\"“”]|exact|unchanged"),
            "Avoid" to find("must|never|avoid|don't|do not"),
            "Earlier context" to previous
        ).filterValues { it.isNotBlank() }
        val room = size - fixed.length
        val per = (room / 2 / sections.size.coerceAtLeast(1) - 20).coerceAtLeast(8)
        val middle = sections.entries.joinToString("\n") { (k,v) -> "$k: ${v.take(per)}" }.take(room/2)
        val tail = history.takeLast(4).joinToString("\n") { "${it.role}: ${it.text}" }
        return Redact.clean(fixed + middle + "\nRecent\n" + tail.takeLast((room-middle.length-8).coerceAtLeast(0))).take(size)
    }
    fun conflicts(pins: String, answer: String): Boolean = pins.lines().any { pin ->
        val parts = pin.split(":", "=", limit=2).map { it.trim() }
        parts.size == 2 && parts.all { it.isNotEmpty() } &&
            answer.lines().any { line ->
                val lower = line.trim().trim('*', '-', ' ')
                Regex("^" + Regex.escape(parts[0]) + """\s*(?:is\s+|[:=])""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(lower) && !line.contains(parts[1], true)
            }
    }
}
