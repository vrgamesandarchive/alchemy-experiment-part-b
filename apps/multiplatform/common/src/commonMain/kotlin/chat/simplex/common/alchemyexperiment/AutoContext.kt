package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * ALCHEMY EXPERIMENT auto /context (M7b): one switch per agent, default OFF, shown only in that agent's chat screen.
 * When ON, a new incoming message from the agent makes the app send /context through the stock send path
 * ([AgentData.send]), at most once a minute per agent (a /context you send by hand counts too).
 * Never fires on: the agent's reply to any slash command (/context, /new, /stop, /goal, ...), text that looks
 * like a /context or /new reply, the agent's own slash text, old messages (first look after start, or older
 * than 2 minutes), or while chat is stopped. The /context it sends is a normal slash command, so the M6 filter
 * hides it and its reply under Important only, like any /context you send.
 */
object AutoContext {
  const val COOLDOWN_MS = 60_000L
  const val FRESH_MS = 2 * 60_000L
  val version = mutableStateOf(0)
  private val lastAuto = mutableMapOf<String, Long>()
  private val lastSeen = mutableMapOf<String, Long>()
  private val mutex = Mutex()

  private fun key(rhId: Long?, chatId: String): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperimentAutoContext_" + (rhId?.toString() ?: "local") + "_" + userId + "_" + chatId
  }

  fun isOn(rhId: Long?, chatId: String): Boolean = key(rhId, chatId)?.let { settings.getBoolean(it, false) } ?: false

  fun set(rhId: Long?, chatId: String, on: Boolean) {
    key(rhId, chatId)?.let { settings.putBoolean(it, on) }
    version.value++
  }

  data class Decision(val send: Boolean, val seenId: Long?)

  /** Ids of agent messages that answer one of your slash commands (the first non-heartbeat reply after it, M6 rule). */
  fun commandReplies(msgs: List<RawMsg>, parser: AgentReplyParser): Set<Long> {
    val out = HashSet<Long>()
    var pending = false
    for (r in msgs.sortedWith(compareBy({ it.ts }, { it.id }))) {
      if (r.sent) { if (r.text.trim().startsWith("/")) pending = true; continue }
      if (parser.parseWorking(r.text) != null) continue
      if (pending) { out += r.id; pending = false }
    }
    return out
  }

  /**
   * Pure rule, unit-tested. [lastSeenId] is the newest incoming id already handled; null means first look:
   * remember the newest and send nothing, so opening the app never fires on old messages.
   */
  fun decide(on: Boolean, running: Boolean, msgs: List<RawMsg>, parser: AgentReplyParser, lastSeenId: Long?, lastAutoTs: Long?, now: Long): Decision {
    val incoming = msgs.filter { !it.sent }
    val newest = incoming.maxOfOrNull { it.id }
    if (lastSeenId == null || newest == null || newest <= lastSeenId) return Decision(false, newest ?: lastSeenId)
    if (!on || !running) return Decision(false, newest)
    val replies = commandReplies(msgs, parser)
    val trigger = incoming.any { m ->
      val t = m.text.trim()
      m.id > lastSeenId && m.id !in replies && now - m.ts <= FRESH_MS &&
        !t.startsWith("/") && parser.parseNew(t) == null && !parser.looksLikeContext(t)
    }
    if (!trigger) return Decision(false, newest)
    val lastManual = msgs.filter { it.sent && it.text.trim().lowercase().startsWith("/context") }.maxOfOrNull { it.ts }
    val last = maxOf(lastAutoTs ?: 0L, lastManual ?: 0L)
    if (now - last < COOLDOWN_MS) return Decision(false, newest)
    return Decision(true, newest)
  }

  /** Called after every refresh of an agent chat. Never throws. */
  suspend fun onRefresh(chat: Chat, msgs: List<RawMsg>, parser: AgentReplyParser, now: Long) {
    try {
      val k = chat.id
      val send = mutex.withLock {
        val on = isOn(chat.remoteHostId, chat.id) && isAgentChat(chat, chat.remoteHostId)
        val dec = decide(on, ChatModel.chatRunning.value == true, msgs, parser, lastSeen[k], lastAuto[k], now)
        dec.seenId?.let { lastSeen[k] = it }
        if (dec.send) lastAuto[k] = now
        dec.send
      }
      if (!send) return
      val err = AgentData.send(chat.id, "/context")
      if (err != null) Log.e(TAG, "ALCHEMY EXPERIMENT auto /context not sent: $err")
    } catch (e: Throwable) { Log.e(TAG, "ALCHEMY EXPERIMENT auto /context: ${e.message}") }
  }
}
