package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.ChatModel
import chat.simplex.common.platform.settings

/**
 * Pre-alpha 416 home redesign: the three fixed home rows. Each row sits on one seat, so the chat picked for that seat
 * in earlier builds stays on its row. Agent 3 is on top, then Agent 1 (Agent 1 seat), then Agent 2 (Agent 2 seat).
 */
enum class HomeSlot(val seat: Seat, val defaultName: String, val letter: String) {
  AGENT_C(Seat.AGENT3, "Agent 3", "3"),
  AGENT_A(Seat.AGENT1, "Agent 1", "1"),
  AGENT_B(Seat.AGENT2, "Agent 2", "2"),
}

/** Pure rules for the home rows: order and display names. */
object HomeRows {
  val DEFAULT_ORDER: List<HomeSlot> = listOf(HomeSlot.AGENT_C, HomeSlot.AGENT_A, HomeSlot.AGENT_B)

  /** Saved order text (slot names separated by commas) to a full order. Unknown, repeated or missing slots fall back safely. */
  fun parseOrder(saved: String?): List<HomeSlot> {
    val known = (saved ?: "").split(",").mapNotNull { s -> HomeSlot.values().firstOrNull { it.name == s.trim() } }.distinct()
    return known + DEFAULT_ORDER.filter { it !in known }
  }

  fun formatOrder(order: List<HomeSlot>): String = order.joinToString(",") { it.name }

  /** Moves [slot] one place up (delta -1) or down (delta +1). At the ends nothing changes. */
  fun move(order: List<HomeSlot>, slot: HomeSlot, delta: Int): List<HomeSlot> {
    val i = order.indexOf(slot)
    val j = i + delta
    if (i < 0 || j < 0 || j >= order.size) return order
    val out = order.toMutableList()
    out[i] = order[j]
    out[j] = slot
    return out
  }

  fun displayName(slot: HomeSlot, custom: String?): String = custom?.trim()?.takeIf { it.isNotEmpty() } ?: slot.defaultName

  /** "now", "2m", "18m", "1h", "3d". */
  fun shortAgo(ts: Long, now: Long): String {
    val s = (now - ts) / 1000
    return when {
      s < 60 -> "now"
      s < 3600 -> "${s / 60}m"
      s < 86400 -> "${s / 3600}h"
      else -> "${s / 86400}d"
    }
  }
}

/**
 * Home row order, custom names, avatar photos and notes, saved on the phone per chat profile. Nothing is sent anywhere.
 */
object HomeLayoutStore {
  val version = mutableStateOf(0)

  private fun key(kind: String, rhId: Long?, slot: HomeSlot? = null): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperimentHome" + kind + "_" + (slot?.name ?: "") + "_" + (rhId?.toString() ?: "local") + "_" + userId
  }

  private fun get(kind: String, rhId: Long?, slot: HomeSlot? = null): String =
    key(kind, rhId, slot)?.let { settings.getString(it, "") } ?: ""

  private fun put(kind: String, rhId: Long?, slot: HomeSlot?, value: String) {
    key(kind, rhId, slot)?.let { settings.putString(it, value) }
    version.value++
  }

  fun order(rhId: Long?): List<HomeSlot> = HomeRows.parseOrder(get("Order", rhId))
  fun setOrder(rhId: Long?, order: List<HomeSlot>) = put("Order", rhId, null, HomeRows.formatOrder(order))

  fun customName(rhId: Long?, slot: HomeSlot): String? = get("Name", rhId, slot).takeIf { it.isNotEmpty() }
  fun setCustomName(rhId: Long?, slot: HomeSlot, name: String?) = put("Name", rhId, slot, name?.trim() ?: "")

  /** Small square avatar photo as a base64 data string, or null for the letter. */
  fun photo(rhId: Long?, slot: HomeSlot): String? = get("Photo", rhId, slot).takeIf { it.isNotEmpty() }
  fun setPhoto(rhId: Long?, slot: HomeSlot, photo: String?) = put("Photo", rhId, slot, photo ?: "")

  fun notes(rhId: Long?, slot: HomeSlot): String = get("Notes", rhId, slot)
  fun setNotes(rhId: Long?, slot: HomeSlot, text: String) = put("Notes", rhId, slot, text)
}
