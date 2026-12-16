package dev.luma.router.domain

enum class Mode(val label: String, val help: String) {
    QUALITY("Quality first", "Follow your order and prefer quality when priorities tie."),
    PRESERVE("Preserve Pro", "Keep paid capacity in reserve after its switch point."),
    RUNTIME("Longest runtime", "Prefer the largest remaining request budget."),
    FAST("Fastest", "Prefer the highest configured speed tier."),
    CHEAP("Cheapest", "Prefer the lowest configured relative cost."),
    MANUAL("Manual", "Only use the selected model, even when a fallback exists.")
}
val tasks = listOf("General", "Coding", "Writing", "Maths", "Research", "Image", "Long document", "Fast chat")
val plans = listOf("Unknown", "Free", "Plus", "Pro", "Team", "API pay-as-you-go")
enum class Window(val hours: Int) { Hourly(1), Daily(24), Weekly(168), Monthly(0), Total(0) }

data class Needs(val vision: Boolean = false, val file: Boolean = false, val tokens: Int = 0,
                 val tools: Boolean = false, val stream: Boolean = true)
data class Route(
    val id: String, val connection: String, val provider: String, val name: String, val plan: String,
    val priority: Int, val quality: Int, val speed: Int, val cost: Int,
    val context: Int, val vision: Boolean, val files: Boolean, val tools: Boolean, val stream: Boolean,
    val used: Int, val cap: Int, val threshold: Int, val reset: Long,
    val blockedUntil: Long = 0, val connected: Boolean = true, val error: String = ""
) {
    val percent get() = ((100L * used) / cap.coerceAtLeast(1)).coerceIn(0,100).toInt()
    val near get() = percent >= (threshold - 10).coerceAtLeast(1)
    fun status(now: Long) = when {
        !connected -> "Disconnected"
        blockedUntil > now -> error.ifBlank { "Rate limited" }
        used >= cap -> "At limit"
        percent >= threshold -> "Threshold reached"
        near -> "Near limit"
        else -> "Available"
    }
    fun accepts(n: Needs) = (!n.vision || vision) && (!n.file || files) &&
        (!n.tools || tools) && (!n.stream || stream) && n.tokens <= context
}
data class Request(val routes: List<Route>, val main: String, val pin: String = "",
                   val mode: Mode = Mode.QUALITY, val taskOrder: List<String> = emptyList(),
                   val overflow: Boolean = false, val needs: Needs = Needs(),
                   val now: Long = System.currentTimeMillis(), val previous: String = "",
                   val goal: String = "", val message: String = "")
data class Decision(val first: Route?, val chosen: Route?, val fallback: List<Route>,
                    val reason: String, val handoff: String? = null)

class RouterEngine {
    fun default(routes: List<Route>) = if (routes.any { pro ->
        pro.plan == "Pro" && routes.any { it.provider == pro.provider && it.plan == "Free" }
    }) Mode.PRESERVE else Mode.QUALITY

    fun decide(r: Request, packet: () -> String = { "" }): Decision {
        val rank = r.taskOrder.withIndex().associate { it.value to it.index }
        val prefer = r.pin.ifBlank { r.taskOrder.firstOrNull() ?: r.main }
        val ordered = r.routes.sortedWith(compareBy<Route> { if (it.id == prefer) 0 else 1 }
            .thenBy { rank[it.id] ?: Int.MAX_VALUE }
            .thenBy { when (r.mode) {
                Mode.FAST -> -it.speed
                Mode.CHEAP -> it.cost
                Mode.RUNTIME -> it.used - it.cap
                else -> it.priority
            } }.thenBy { it.priority }.thenByDescending { it.quality })
        val manual = r.mode == Mode.MANUAL
        val first = ordered.firstOrNull { it.id == prefer } ?: ordered.firstOrNull()
        val ready = ordered.filter {
            it.connected && it.blockedUntil <= r.now && it.used < it.cap && it.accepts(r.needs) &&
                (!manual || it.id == prefer)
        }
        val (normal, reserve) = ready.partition { it.percent < it.threshold || it.id == r.pin || manual }
        val candidates = normal + if (r.overflow) reserve.sortedByDescending { it.quality } else emptyList()
        val pick = candidates.firstOrNull()
        val why = when {
            pick == null && manual -> "Select an available model for manual routing."
            pick == null && reserve.isNotEmpty() -> "All routes are in reserve. Change a threshold or enable overflow."
            pick == null -> "Waiting for an available model with enough context and compatible input."
            pick.percent >= pick.threshold && (pick.id == r.pin || manual) -> "Manual choice above the switch point."
            pick.percent >= pick.threshold -> "Preserve overflow · using the best remaining tier."
            pick.id == r.pin -> "Selected for this message."
            pick != first && first != null -> if (!first.accepts(r.needs)) "First choice cannot accept this input."
                else "First choice: ${first.status(r.now)} at ${first.percent}% (switch at ${first.threshold}%)."
            rank.containsKey(pick.id) -> "Preferred for this task."
            pick.id == r.main -> "Main AI is available and below its threshold."
            else -> r.mode.label
        }
        val warning = if (pick != null && first != null && pick.quality < first.quality)
            " Lower quality tier ${pick.quality} instead of ${first.quality}." else ""
        return Decision(first, pick, candidates.drop(1), why + warning,
            if (pick != null && r.previous.isNotEmpty() && r.previous != pick.id) packet() else null)
    }
}

object UsageTracker {
    fun estimate(text: String) = (text.length + 3) / 4
    fun next(window: Window, now: Long): Long = when (window) {
        Window.Total -> Long.MAX_VALUE
        Window.Monthly -> java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault())
            .plusMonths(1).toInstant().toEpochMilli()
        else -> now + window.hours * 3600000L
    }
    fun preset(name: String, plan: String, best: Boolean) = when (name) {
        "Preserve Pro" -> when (plan) { "Pro", "Plus", "Team" -> 50; "Free" -> 90; else -> 75 }
        "Max quality" -> if (best) 95 else 75
        "Use everything" -> 100
        else -> 75
    }
    fun retry(now: Long, failures: Int) = now + (5000L shl failures.coerceIn(0,6))
}
object Slots {
    const val full = "Two accounts maximum. This keeps routing predictable and respects provider rules."
    fun free(taken: Collection<Int>) = (1..2).firstOrNull { it !in taken }
}
