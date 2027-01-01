package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.ChatModel
import chat.simplex.common.platform.settings

/**
 * Pre-alpha 417: the home row lights up (white preview) only for new messages, never for status updates alone.
 * For each agent chat the phone remembers the newest message id seen when the chat was opened (read).
 * Pure rule in [unseen], unit-tested.
 */
object HomeSeen {
  val version = mutableStateOf(0)

  private fun key(rhId: Long?, chatId: String): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperimentHomeSeen_" + (rhId?.toString() ?: "local") + "_" + userId + "_" + chatId
  }

  fun seenId(rhId: Long?, chatId: String): Long? =
    key(rhId, chatId)?.let { if (settings.hasKey(it)) settings.getLong(it, 0L) else null }

  fun markSeen(rhId: Long?, chatId: String, lastId: Long?) {
    val k = key(rhId, chatId) ?: return
    if (lastId == null) return
    val old = if (settings.hasKey(k)) settings.getLong(k, 0L) else -1L
    if (lastId > old) { settings.putLong(k, lastId); version.value++ }
  }

  /**
   * True when the row should look unseen.
   * - The chat was marked unread by hand: unseen.
   * - Nothing unread: not unseen.
   * - Otherwise: unseen only if a received message that is not a status update is unread and newer than the
   *   last message seen when the chat was opened.
   * [msgs] is the loaded page of the chat, or null if not loaded yet; then [lastItem] (the chat list's last item) is used.
   */
  fun unseen(unreadChat: Boolean, unreadCount: Int, msgs: List<AgentMsg>?, lastItem: RawMsg?, seenId: Long?, parser: AgentReplyParser): Boolean {
    if (unreadChat) return true
    if (unreadCount <= 0) return false
    fun counts(m: RawMsg) = !m.sent && !parser.isStatus(m.text) && (seenId == null || m.id > seenId)
    if (msgs != null) return msgs.any { it.raw.unread && counts(it.raw) }
    return lastItem != null && counts(lastItem)
  }
}
