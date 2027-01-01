package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatModel
import chat.simplex.common.platform.settings

/**
 * ALCHEMY EXPERIMENT: the chat list order set by hand, saved on the phone per chat profile.
 * Stock SimpleX moves a chat to the top on every new message; the list shown
 * to the user is sorted by this saved order instead, so rows never jump.
 * Chats that were never placed (new chats) go to the TOP once, then stay put.
 * The stock internal order (ChatModel.chats) is not changed.
 */
object ChatOrderStore {
  private const val PREF_PREFIX = "AlchemyExperimentChatOrder_"
  private const val SEP = "\n"

  // bumped on every change so Compose re-sorts the list
  val version = mutableStateOf(0)
  private val cache = mutableMapOf<String, List<String>>()

  private fun key(rhId: Long?): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return PREF_PREFIX + (rhId?.toString() ?: "local") + "_" + userId
  }

  private fun load(k: String): List<String> =
    cache.getOrPut(k) {
      settings.getString(k, "").split(SEP).filter { it.isNotEmpty() }
    }

  private fun save(k: String, order: List<String>) {
    cache[k] = order
    settings.putString(k, order.joinToString(SEP))
    version.value++
  }

  fun orderFor(rhId: Long?): List<String> = key(rhId)?.let { load(it) } ?: emptyList()

  /** Adds chats that are not in the saved order to its top, keeping their stock order. */
  fun registerNew(chats: List<Chat>) {
    val byHost = chats.groupBy { it.remoteHostId }
    for ((rhId, list) in byHost) {
      val k = key(rhId) ?: continue
      val order = load(k)
      val known = order.toHashSet()
      val unknown = list.map { it.id }.filter { it !in known }.distinct()
      if (unknown.isNotEmpty()) save(k, unknown + order)
    }
  }

  /** Sorts [chats] by the saved order. Chats not yet saved come first. */
  fun sorted(chats: List<Chat>): List<Chat> {
    if (chats.isEmpty()) return chats
    val indexes = HashMap<Pair<Long?, String>, Int>()
    for (rhId in chats.map { it.remoteHostId }.distinct()) {
      orderFor(rhId).forEachIndexed { i, id -> indexes[rhId to id] = i }
    }
    return chats.withIndex()
      .sortedWith(compareBy({ indexes[it.value.remoteHostId to it.value.id] ?: -1 }, { it.index }))
      .map { it.value }
  }

  /** Moves a chat to a new position, given the full list shown in the reorder screen. */
  fun saveOrder(rhId: Long?, orderedIds: List<String>) {
    val k = key(rhId) ?: return
    val shown = orderedIds.toHashSet()
    // keep ids that were not shown (for example chats hidden from the list) after the shown ones
    save(k, orderedIds + load(k).filter { it !in shown })
  }
}
