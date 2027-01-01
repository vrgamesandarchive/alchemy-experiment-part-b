package chat.simplex.common.alchemyexperiment

/**
 * ALCHEMY EXPERIMENT: reads agent replies. Pure text functions, no app state, unit-tested.
 * Per agent: agent and oldseat use [AgentReplyParser]; agent4 (Qwen, narrates every step) uses [QwenStepParser].
 * Everything is tolerant: unknown text is never hidden by guesswork and never breaks a card.
 * Samples: /workspace/alchemyexperiment-apk/samples/README.md
 */

/** From the reply to /new. */
@kotlinx.serialization.Serializable
data class NewInfo(val model: String?, val provider: String?, val context: String?)

/** From the reply to /context (top section and the compress lines only). */
@kotlinx.serialization.Serializable
data class ContextInfo(
  val model: String? = null,
  val window: String? = null,
  val inUse: String? = null,
  val percent: String? = null,
  val headroom: String? = null,
  val compressAt: String? = null,
  val untilCompress: String? = null,
  val compressions: String? = null,
  val lastFreed: String? = null,
  val raw: String = "",
) {
  val found: Boolean get() = listOf(window, inUse, percent, headroom, compressAt, untilCompress, compressions, lastFreed).any { it != null }
}

/** The newest "Working" heartbeat. */
data class WorkingInfo(val minutes: String?, val iteration: String?, val text: String)

enum class MsgKind {
  /** Always shown. */
  IMPORTANT,
  /** Status replies and heartbeats: hidden under Important only, feed the cards. */
  STATUS,
  /** Step-by-step narration: hidden under Important only. */
  NARRATION,
  /** Your own slash commands: hidden under Important only. */
  COMMAND,
}

open class AgentReplyParser {
  private val modelRe = Regex("""(?im)^[^\p{L}\p{N}\n]*model\s*[:=]\s*`?([^`\n]+?)`?\s*$""")
  private val providerRe = Regex("""(?im)^[^\p{L}\p{N}\n]*provider\s*[:=]\s*`?([^`\n]+?)`?\s*$""")
  private val contextRe = Regex("""(?im)^[^\p{L}\p{N}\n]*context\s*[:=]\s*([^\n]+?)\s*$""")
  private val workingRe = Regex("""(?i)^[^\p{L}\p{N}]{0,4}working\b""")
  private val iterRe = Regex("""(?i)iteration\s*(\d+\s*/\s*\d+)""")
  private val minRe = Regex("""(?i)(\d+)\s*min""")

  /** Reply to /new: "Session reset!" with "◆ Model: `x`" lines. */
  open fun parseNew(text: String): NewInfo? {
    if (!text.contains("session reset", true) && !modelRe.containsMatchIn(text)) return null
    val model = modelRe.find(text)?.groupValues?.get(1)?.trim()
    if (model == null && !text.contains("session reset", true)) return null
    return NewInfo(model, providerRe.find(text)?.groupValues?.get(1)?.trim(), contextRe.find(text)?.groupValues?.get(1)?.trim())
  }

  /** True if the text looks like a /context reply even without knowing the command before it. */
  open fun looksLikeContext(text: String): Boolean {
    val t = text.lowercase()
    if (!t.contains("context") || t.contains("session reset")) return false
    // M7c: a reply with a code block is never a /context reply; it needs at least two "Label: value" stat lines
    if (t.contains("```")) return false
    return t.lines().count { contextLabelRe.containsMatchIn(it) } >= 2
  }
  private val contextLabelRe = Regex("""(?i)^[^\p{L}\n]{0,6}[\p{L} /*()-]{0,30}?(window|in use|used|headroom|remaining|until|tokens)[^:\n]{0,20}:""")

  /** The number right before "to go" ("693,151 to go"). Not a clock time (04:35) or a duration (10m 4s). */
  private val toGoRe = Regex("""(?i)(?<![\d:.,\p{L}\p{N}-])(\d{1,3}(?:,\d{3})+|\d+)(?:\s+tokens)?\s+to go\b""")
  /** The dedicated "Window: 921,600 tokens" line. */
  private val windowLabelRe = Regex("""(?i)^[^\p{L}\p{N}]*window[*_\s]*[:=]\s*[*_`]*\d""")

  /**
   * Reply to /context. Label based, first match wins, so session totals further down are not picked up
   * for fields that appear in the top section. Checked against a real agent /context reply (Fixes418Test).
   * Pre-alpha 418: lines about the prompt cache feed no field.
   */
  open fun parseContext(text: String): ContextInfo {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.contains("cache", ignoreCase = true) }
    fun value(line: String): String = line.substringAfter(':', line).replace("`", "").replace("*", "").trim()
    fun first(vararg labels: String, exclude: List<String> = emptyList()): String? =
      lines.firstOrNull { l -> val low = l.lowercase(); labels.any { low.contains(it) } && exclude.none { low.contains(it) } }
    val pctRe = Regex("""(\d+(?:\.\d+)?)\s*%""")

    val modelLine = first("model")
    // the "Context Window" heading has no number, and the lower "Context window: used / size" line is not the size alone
    val windowLines = lines.filter { l -> val low = l.lowercase(); listOf("window", "context size", "max context").any { low.contains(it) } && !low.contains("compress") && value(l).any(Char::isDigit) }
    val windowLine = windowLines.firstOrNull { windowLabelRe.containsMatchIn(it) } ?: windowLines.firstOrNull()
    val window = windowLine?.let { l ->
      val v = value(l)
      val ratio = Regex("""^\d[\d,]*\s*/\s*(\d[\d,]*(?:\s*[kKmM]\b)?(?:\s+tokens)?)""").find(v)
      ratio?.groupValues?.get(1) ?: v
    }
    val inUseLine = first("in use", "used", "current", exclude = listOf("session", "total", "compress", "freed"))
    val headroomLine = first("headroom", "remaining", "free", exclude = listOf("freed", "compress"))
    val compressLine = first("auto-compress", "auto compress", "autocompress", "compress at", "compaction at", "threshold")
    val countLine = first("compressions", "compactions", "times compressed")
    val freedLine = first("freed", "last compress", "last compaction")

    val percent = inUseLine?.let { pctRe.find(it)?.groupValues?.get(1)?.plus("%") }
      ?: lines.firstOrNull { pctRe.containsMatchIn(it) && !it.contains("compress", true) }?.let { pctRe.find(it)?.groupValues?.get(1)?.plus("%") }
    return ContextInfo(
      model = modelLine?.let { value(it) },
      window = window,
      inUse = inUseLine?.let { value(it) },
      percent = percent,
      headroom = headroomLine?.let { value(it) },
      compressAt = compressLine?.let { pctRe.find(it)?.groupValues?.get(1)?.plus("%") ?: value(it) },
      // Pre-alpha 418: only from the auto-compress line, "Auto-compresses at: 783,360 (85%) — 693,151 to go"
      untilCompress = compressLine?.let { toGoRe.find(it)?.groupValues?.get(1) },
      compressions = countLine?.let { value(it) },
      lastFreed = freedLine?.let { value(it) },
      raw = text,
    )
  }

  /** "⏳ Working — 3 min — iteration 7/200, receiving stream response" */
  open fun parseWorking(text: String): WorkingInfo? {
    val t = text.trim()
    if (!workingRe.containsMatchIn(t) || !iterRe.containsMatchIn(t)) return null
    return WorkingInfo(minRe.find(t)?.groupValues?.get(1), iterRe.find(t)?.groupValues?.get(1)?.replace(" ", ""), t)
  }

  /** Status lines every agent sends. */
  open fun isStatus(text: String): Boolean {
    val t = text.trim()
    if (parseWorking(t) != null) return true
    val low = t.lowercase()
    if (low.length < 200 && (low.contains("context compaction complete") || low.contains("compaction complete") || low.contains("compression complete"))) return true
    if (low.startsWith("✨ session reset") || low.startsWith("session reset")) return true
    return false
  }

  /** Narration is only recognised for agents whose parser knows it (agent4). */
  open fun isNarration(text: String): Boolean = false

  /**
   * Kind of one message.
   * @param sent true for your own messages.
   * @param afterCommand true if this agent message is the first reply after one of your slash commands.
   */
  fun classify(text: String, sent: Boolean, afterCommand: Boolean = false): MsgKind {
    val t = text.trim()
    if (sent) return if (t.startsWith("/") || t.lowercase().startsWith("hswap ")) MsgKind.COMMAND else MsgKind.IMPORTANT
    if (isStatus(t)) return MsgKind.STATUS
    // M7c: a reply with a code block, or a question to you, always shows
    if (t.contains("```") || t.contains('?')) return MsgKind.IMPORTANT
    if (afterCommand && (parseNew(t) != null || looksLikeContext(t) || t.length < 600)) return MsgKind.STATUS
    if (looksLikeContext(t) && parseContext(t).found) return MsgKind.STATUS
    if (isNarration(t)) return MsgKind.NARRATION
    return MsgKind.IMPORTANT
  }
}

/** Agent4 (Qwen): also hides its step-by-step narration. When unsure, shows. */
class QwenStepParser : AgentReplyParser() {
  private val openers = listOf("let me", "now ", "now,", "running ", "next", "one more thing", "i'll ", "i will ", "checking", "moving on", "first, ", "then ")
  private val keepWords = listOf(
    "i've confirmed", "i have confirmed", "confirmed that", "verdict", "final report", "audit report", "summary:", "## ",
    "pass:", "fail:", "passed", "failed", "error", "exception", "blocked", "cannot ", "can't ", "unable", "❌", "✅",
    "recommend", "found a", "found an", "found one", "found two", "issue:", "problem:", "bug"
  )

  override fun isNarration(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty() || t.length > 320) return false
    val low = t.lowercase()
    if (t.contains('?')) return false
    if (keepWords.any { low.contains(it) }) return false
    val sentences = low.split(Regex("""(?<=[.!])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
    // the first or second sentence opens with a narration word ("Let me ...", "... check out. Now ...")
    return sentences.take(2).any { s -> openers.any { s.startsWith(it) } }
  }
}

object AgentParsers {
  private val defaultParser = AgentReplyParser()
  private val agent4 = QwenStepParser()
  fun forSeat(seat: Seat?): AgentReplyParser = if (seat == Seat.AGENT4) agent4 else defaultParser
  /** Agent4 parser if the agent sits in the agent4 seat or its contact name says agent4. */
  fun forAgent(seat: Seat?, name: String?): AgentReplyParser =
    if (seat == Seat.AGENT4 || (seat == null && name?.contains("agent4", ignoreCase = true) == true)) agent4 else defaultParser
}
