package chat.simplex.common.alchemyexperiment

/** What one agent card shows. Built from [AgentDigest] + saved [CardMemory]; pure, so previews and tests can make one. */
data class CardUi(
  val model: String? = null,
  val provider: String? = null,
  val contextSize: String? = null,
  val context: ContextInfo? = null,
  val working: String? = null,
  val lastMessage: String? = null,
  val unread: Int = 0,
  val lastActive: String? = null,
  val busy: Boolean = false,
)

object Cards {
  fun build(d: AgentDigest?, mem: CardMemory?, unread: Int, now: Long): CardUi {
    // newest of the loaded page and the saved memory wins
    val newInfo = listOfNotNull(d?.newInfo?.let { it to (d.newTs ?: 0) }, mem?.newInfo?.let { it to (mem.newTs ?: 0) }).maxByOrNull { it.second }?.first
    val newTs = maxOf(d?.newTs ?: 0, mem?.newTs ?: 0)
    val ctxPair = listOfNotNull(d?.context?.let { it to (d.contextTs ?: 0) }, mem?.context?.let { it to (mem.contextTs ?: 0) }).maxByOrNull { it.second }
    val ctx = ctxPair?.first
    // after a newer /new, an older /context reply no longer describes the session
    val ctxValid = ctx != null && (ctxPair.second >= newTs)
    return CardUi(
      // M9: show the modelSwitch name when the reported model matches one, else the reported text
      model = AeModelSwitch.displayName((if (ctxValid) ctx?.model else null) ?: newInfo?.model),
      provider = newInfo?.provider,
      contextSize = newInfo?.context,
      context = if (ctxValid) ctx else null,
      working = d?.working?.let { workingLine(it) },
      lastMessage = d?.lastImportant?.raw?.text?.let { oneLine(it, 140) },
      unread = unread,
      lastActive = d?.lastActivity?.let { ago(it, now) },
      busy = d?.busy == true,
    )
  }

  fun workingLine(w: WorkingInfo): String = listOfNotNull(
    w.minutes?.let { "Working $it min" } ?: "Working",
    w.iteration?.let { "iteration $it" }
  ).joinToString(", ")

  fun oneLine(s: String, max: Int): String {
    val t = s.replace(Regex("""\s+"""), " ").trim()
    return if (t.length <= max) t else t.take(max - 1).trimEnd() + "…"
  }

  fun ago(ts: Long, now: Long): String {
    val s = (now - ts) / 1000
    return when {
      s < 60 -> "just now"
      s < 3600 -> "${s / 60} min ago"
      s < 86400 -> "${s / 3600} h ago"
      else -> "${s / 86400} d ago"
    }
  }

  /** "41,200 tokens (18%)" without repeating the percent when the in-use text already has it. */
  fun inUse(c: ContextInfo): String? {
    val u = c.inUse ?: return c.percent
    return if (c.percent == null || u.contains(c.percent)) u else "$u (${c.percent})"
  }

  /**
   * M7b: how full the context is, 0..1, for the bar that replaces the in-use / window / percent numbers.
   * From the percent, or else in use divided by window ("41,200 tokens", "225K"). Null when unknown.
   */
  fun usedFraction(c: ContextInfo): Float? {
    val pct = (c.percent ?: c.inUse)?.let { Regex("""(\d+(?:\.\d+)?)\s*%""").find(it)?.groupValues?.get(1)?.toFloatOrNull() }
    if (pct != null) return (pct / 100f).coerceIn(0f, 1f)
    val used = c.inUse?.let { tokens(it) } ?: return null
    val win = c.window?.let { tokens(it) } ?: return null
    if (win <= 0.0) return null
    return (used / win).toFloat().coerceIn(0f, 1f)
  }

  /** "41,200 tokens" -> 41200, "225K" -> 225000, "1.2M" -> 1200000. */
  fun tokens(s: String): Double? {
    val m = Regex("""(?i)(\d[\d,]*(?:\.\d+)?)\s*([km])?""").find(s) ?: return null
    val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
    return when (m.groupValues[2].lowercase()) { "k" -> n * 1_000; "m" -> n * 1_000_000; else -> n }
  }

  fun compress(c: ContextInfo): String? {
    val at = c.compressAt?.let { if (it.endsWith("%")) "at $it" else it }
    val until = c.untilCompress?.let { "$it left" }
    return listOfNotNull(at, until).joinToString(", ").ifEmpty { null }
  }

  fun compressions(c: ContextInfo): String? {
    val n = c.compressions
    val f = c.lastFreed?.let { "last freed $it" }
    return listOfNotNull(n, f).joinToString(", ").ifEmpty { null }
  }
}
