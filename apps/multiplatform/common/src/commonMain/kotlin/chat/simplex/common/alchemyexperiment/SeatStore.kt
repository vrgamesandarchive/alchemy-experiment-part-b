package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.ChatModel
import chat.simplex.common.platform.settings

/**
 * ALCHEMY EXPERIMENT: the agent seats shown as cards on home.
 * M8: five seats, in this order. Which chat sits in a seat is picked on the phone; no contact name is hard-coded.
 */
enum class Seat(val label: String) { AGENT1("AGENT 1"), AGENT2("AGENT 2"), AGENT3("AGENT 3"), AGENT4("AGENT 4"), AGENT5("AGENT 5") }

/**
 * M8: the seat migration as a pure rule. [old] maps the old seat names (AGENT1, AGENT4, OLDSEAT) to their chats,
 * [current] maps the new seat names. Returns the new seat values to save. Old AGENT1 goes to Agent 1 unless
 * Agent 1 already has a chat; AGENT4 keeps its name, so it stays; OLDSEAT is not used any more.
 */
object SeatMigration {
  fun plan(old: Map<String, String>, current: Map<String, String>): Map<Seat, String> {
    val out = LinkedHashMap<Seat, String>()
    val b = old["OLDSEAT_A"]?.takeIf { it.isNotEmpty() }
    if (b != null && current[Seat.AGENT1.name].isNullOrEmpty()) out[Seat.AGENT1] = b
    return out
  }
}

/**
 * ALCHEMY EXPERIMENT: which chat sits in which seat, saved on the phone per chat profile.
 * Stores the stock chat id (for example "@12"). Nothing is sent anywhere.
 */
object SeatStore {
  private const val PREF_PREFIX = "AlchemyExperimentSeat_"
  val version = mutableStateOf(0)

  private fun key(seat: Seat, rhId: Long?): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return PREF_PREFIX + seat.name + "_" + (rhId?.toString() ?: "local") + "_" + userId
  }

  private fun oldKey(name: String, rhId: Long?): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return PREF_PREFIX + name + "_" + (rhId?.toString() ?: "local") + "_" + userId
  }

  /**
   * M8: once per profile, copy the old seats into the new ones: old AGENT1 -> Agent 1, AGENT4 stays.
   * The old OLDSEAT seat is not used any more; its saved value is left as it is.
   */
  fun migrate(rhId: Long?) {
    val done = oldKey("M8Migrated", rhId) ?: return
    if (settings.getBoolean(done, false)) return
    val old = listOf("OLDSEAT_A", "AGENT 4", "OLDSEAT").associateWith { n -> oldKey(n, rhId)?.let { settings.getString(it, "") } ?: "" }
    val current = Seat.values().associate { it.name to (get(it, rhId) ?: "") }
    for ((seat, chatId) in SeatMigration.plan(old, current)) key(seat, rhId)?.let { settings.putString(it, chatId) }
    settings.putBoolean(done, true)
    version.value++
  }

  fun get(seat: Seat, rhId: Long?): String? =
    key(seat, rhId)?.let { settings.getString(it, "") }?.takeIf { it.isNotEmpty() }

  /** Puts [chatId] in [seat] (null clears it). A chat sits in one seat at most. */
  fun set(seat: Seat, rhId: Long?, chatId: String?) {
    if (chatId != null) {
      for (s in Seat.values()) if (s != seat && get(s, rhId) == chatId) key(s, rhId)?.let { settings.putString(it, "") }
    }
    val k = key(seat, rhId) ?: return
    settings.putString(k, chatId ?: "")
    version.value++
  }
}
