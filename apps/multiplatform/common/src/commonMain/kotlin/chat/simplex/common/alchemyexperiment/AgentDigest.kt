package chat.simplex.common.alchemyexperiment

/**
 * ALCHEMY EXPERIMENT: turns one agent chat's recent messages into card data and chat rows.
 * Pure functions (times are epoch milliseconds), no app state, unit-tested.
 */

/** Delivery state of your own message, read from the stock item status (same as the stock chat's ticks). M7b. */
enum class Receipt { NONE, SENDING, SENT, DELIVERED, WARNING, FAILED }

/** One text message, oldest first. */
data class RawMsg(
  val id: Long,
  val sent: Boolean,
  val text: String,
  val ts: Long,
  val failed: Boolean = false,
  val warning: Boolean = false,
  val pending: Boolean = false,
  val receipt: Receipt = Receipt.NONE,
  /** M8: this message carries an image, video or file (drawn with the stock views). */
  val attach: AttachKind? = null,
  /** Pre-alpha 417: a received message not read yet (stock status RcvNew). Used so status updates do not light the home row. */
  val unread: Boolean = false,
)

/** M8: what a message carries besides text. */
enum class AttachKind { IMAGE, VIDEO, FILE, VOICE }

/** [contextTraffic]: a /context you (or auto /context) sent, or the agent's reply to it. M7c: never shown in the ALCHEMY EXPERIMENT chat. */
data class AgentMsg(val raw: RawMsg, val kind: MsgKind, val contextTraffic: Boolean = false) {
  val id get() = raw.id
  val hidden get() = kind != MsgKind.IMPORTANT
}

data class AgentDigest(
  val msgs: List<AgentMsg> = emptyList(),
  val newInfo: NewInfo? = null,
  val newTs: Long? = null,
  val context: ContextInfo? = null,
  val contextTs: Long? = null,
  /** Newest heartbeat, only while the job still looks like it is running. */
  val working: WorkingInfo? = null,
  val lastImportant: AgentMsg? = null,
  val lastActivity: Long? = null,
  val busy: Boolean = false,
)

/** A row in the chat view: a message, or a run of hidden messages collapsed into one line. */
sealed class ChatRow {
  data class Msg(val m: AgentMsg) : ChatRow()
  data class Hidden(val firstId: Long, val count: Int, val expanded: Boolean = false) : ChatRow()
}

/** M7c: what the chat list does when its newest row changes. Pure, unit-tested. */
object ChatScroll {
  enum class Action { NONE, SCROLL, SHOW_BUTTON }
  /** The list is reversed (newest = index 0). After a new row is inserted, the old newest moves to index 1. */
  fun nearBottom(firstVisibleIndex: Int): Boolean = firstVisibleIndex <= 1
  /**
   * [prevKey] null = first load: go to the bottom. A new newest row scrolls down if you were at or near the bottom
   * or you sent it yourself; otherwise the "new messages" button shows.
   */
  fun onNewest(prevKey: String?, newKey: String?, nearBottom: Boolean, newestIsMine: Boolean): Action = when {
    newKey == null || newKey == prevKey -> Action.NONE
    prevKey == null -> Action.SCROLL
    nearBottom || newestIsMine -> Action.SCROLL
    else -> Action.SHOW_BUTTON
  }
}

object Digest {
  const val BUSY_RECENT_MS = 5 * 60_000L
  const val UNANSWERED_MAX_MS = 2 * 60 * 60_000L
  const val WORKING_STALE_MS = 15 * 60_000L

  fun build(items: List<RawMsg>, parser: AgentReplyParser, now: Long): AgentDigest {
    val sorted = items.sortedWith(compareBy({ it.ts }, { it.id }))
    val out = ArrayList<AgentMsg>(sorted.size)
    var pendingCmd: String? = null
    var pendingCmdFailed = false
    var newInfo: NewInfo? = null; var newTs: Long? = null
    var ctx: ContextInfo? = null; var ctxTs: Long? = null
    var working: WorkingInfo? = null; var workingTs: Long? = null
    var lastAgentNonStatusTs: Long? = null
    for (r in sorted) {
      val kind: MsgKind
      var ctxTraffic = false
      if (r.sent) {
        if (isContextCmd(r.text)) ctxTraffic = true
        kind = parser.classify(r.text, sent = true)
        if (kind == MsgKind.COMMAND) { pendingCmd = r.text.trim().lowercase(); pendingCmdFailed = r.failed }
      } else {
        val heartbeat = parser.parseWorking(r.text)
        if (heartbeat != null) {
          working = heartbeat; workingTs = r.ts
          kind = MsgKind.STATUS
        } else {
          // the first agent reply after your command (heartbeats excluded) answers it
          val after = pendingCmd != null
          kind = parser.classify(r.text, sent = false, afterCommand = after)
          parser.parseNew(r.text)?.let { newInfo = it; newTs = r.ts }
          val wasContextCmd = after && pendingCmd!!.startsWith("/context")
          // M7c: a real answer (code block, question, long text) is never read as /context stats
          if ((wasContextCmd && kind != MsgKind.IMPORTANT) || parser.looksLikeContext(r.text)) {
            val c = parser.parseContext(r.text)
            if (c.found) { ctx = c; ctxTs = r.ts }
            // a failed /context got no reply, and a long real answer is never hidden for it
            if (kind != MsgKind.IMPORTANT && ((wasContextCmd && !pendingCmdFailed) || c.found)) ctxTraffic = true
          }
          if (after) pendingCmd = null
          if (!parser.isStatus(r.text)) lastAgentNonStatusTs = r.ts
        }
      }
      out += AgentMsg(r, kind, ctxTraffic)
    }
    // the heartbeat counts only if nothing but status came after it and it is not stale
    val w = working
    val wTs = workingTs
    val runningWorking = if (w != null && wTs != null && (lastAgentNonStatusTs ?: 0) <= wTs && now - wTs < WORKING_STALE_MS) w else null
    val lastImportant = out.lastOrNull { !it.hidden }
    val lastActivity = sorted.lastOrNull()?.ts
    val lastSent = sorted.lastOrNull { it.sent && !it.failed }
    val lastRcv = sorted.lastOrNull { !it.sent }
    val unanswered = lastSent != null && (lastRcv == null || lastRcv.ts < lastSent.ts) && now - lastSent.ts < UNANSWERED_MAX_MS
    val recent = lastRcv != null && now - lastRcv.ts < BUSY_RECENT_MS
    return AgentDigest(out, newInfo, newTs, ctx, ctxTs, runningWorking, lastImportant, lastActivity, unanswered || recent || runningWorking != null)
  }

  /** "/context" (any case, with or without arguments), the command whose traffic M7c hides. */
  fun isContextCmd(text: String): Boolean {
    val t = text.trim().lowercase()
    return t == "/context" || t.startsWith("/context ")
  }

  /**
   * M8: one gate per message type the ALCHEMY EXPERIMENT chat never shows. To hide another type later, add one entry.
   * /context (M7c): /context commands and their replies are left out; a failed /context send still shows.
   */
  val chatGates: List<(AgentMsg) -> Boolean> = listOf(
    { m -> m.contextTraffic && !m.raw.failed },
  )

  /** Rows for the chat view: every message, except those a gate hides. M8 removed the Important only filter. */
  fun rows(all: List<AgentMsg>): List<ChatRow> =
    all.filter { m -> chatGates.none { gate -> gate(m) } }.map { ChatRow.Msg(it) }
}
