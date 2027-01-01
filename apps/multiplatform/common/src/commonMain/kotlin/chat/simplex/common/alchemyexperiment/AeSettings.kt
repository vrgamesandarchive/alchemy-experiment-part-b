package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.*
import chat.simplex.common.platform.settings
import kotlinx.datetime.Clock

/**
 * ALCHEMY EXPERIMENT settings and agent marks, saved on the phone. Nothing is sent anywhere.
 * Bot connections only: while "Allow friend and group chats" is OFF (default), groups, calls and
 * contact requests are hidden from ALCHEMY EXPERIMENT screens and make no notification or popup.
 * Nothing is deleted or rejected; the stock SimpleX screens stay complete.
 */
object AeSettings {
  private const val ALLOW_KEY = "AlchemyExperimentAllowFriendChats"
  val allowFriendChats = mutableStateOf(settings.getBoolean(ALLOW_KEY, false))
  fun setAllowFriendChats(on: Boolean) {
    settings.putBoolean(ALLOW_KEY, on)
    allowFriendChats.value = on
  }
  private const val IMPORTANT_KEY = "AlchemyExperimentImportantOnly"
  /** One global "Important only" switch for ALCHEMY EXPERIMENT chat views. Display only, never changes what is sent. Default ON. */
  val importantOnly = mutableStateOf(settings.getBoolean(IMPORTANT_KEY, true))
  fun setImportantOnly(on: Boolean) {
    settings.putBoolean(IMPORTANT_KEY, on)
    importantOnly.value = on
  }
  private const val SAVE_CAMERA_KEY = "AlchemyExperimentSaveCameraPhotos"
  /** Pre-alpha 417: save photos taken with the camera in an agent chat to the phone gallery. Default OFF. */
  val saveCameraPhotos = mutableStateOf(settings.getBoolean(SAVE_CAMERA_KEY, false))
  fun setSaveCameraPhotos(on: Boolean) {
    settings.putBoolean(SAVE_CAMERA_KEY, on)
    saveCameraPhotos.value = on
  }
  private const val SAVE_LOCALLY_KEY = "AlchemyExperimentSaveLocally"
  /** Pre-alpha 420: "Save locally" on the camera capture preview. Remembers the last choice. Default OFF. */
  val saveLocally = mutableStateOf(settings.getBoolean(SAVE_LOCALLY_KEY, false))
  fun setSaveLocally(on: Boolean) {
    settings.putBoolean(SAVE_LOCALLY_KEY, on)
    saveLocally.value = on
  }
  /** True while groups, calls and contact requests are locked. Safe to call from any thread. */
  val locked: Boolean get() = !allowFriendChats.value
}

/** Which chats are agents, per chat profile. */
object AgentStore {
  private const val SEP = "\n"
  val version = mutableStateOf(0)
  private val cache = mutableMapOf<String, Set<String>>()

  // "Add agent" watch: chats that appear shortly after connecting are marked as agents
  private var watchUntil = 0L
  private var watchBaseline: Set<String> = emptySet()

  private fun key(kind: String, rhId: Long?): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperiment" + kind + "_" + (rhId?.toString() ?: "local") + "_" + userId
  }
  private fun load(k: String): Set<String> = cache.getOrPut(k) { settings.getString(k, "").split(SEP).filter { it.isNotEmpty() }.toSet() }
  private fun save(k: String, v: Set<String>) { cache[k] = v; settings.putString(k, v.joinToString(SEP)); version.value++ }
  private fun get(kind: String, rhId: Long?) = key(kind, rhId)?.let { load(it) } ?: emptySet()
  private fun put(kind: String, rhId: Long?, v: Set<String>) { key(kind, rhId)?.let { save(it, v) } }

  fun isAgent(rhId: Long?, chatId: String) = chatId in get("Agents", rhId)

  /** The "Mark as agent" switch. Unmarking is remembered so it is not marked again automatically. */
  fun setAgent(rhId: Long?, chatId: String, on: Boolean) {
    val a = get("Agents", rhId); val n = get("NotAgents", rhId)
    if (on) { put("Agents", rhId, a + chatId); put("NotAgents", rhId, n - chatId) }
    else { put("Agents", rhId, a - chatId); put("NotAgents", rhId, n + chatId) }
  }

  /** Called before connecting with "Add agent". */
  fun startWatch(chats: List<Chat>) {
    watchBaseline = chats.map { it.id }.toSet()
    watchUntil = Clock.System.now().toEpochMilliseconds() + 3 * 60_000
  }

  fun isAgentConnection(rhId: Long?, connId: Long) = connId.toString() in get("AgentConns", rhId)

  /**
   * Marks agents automatically:
   * - while friend chats are locked, every direct contact (only agents can reach you then),
   * - new contacts or pending links that appear within 3 minutes of "Add agent",
   * - a contact whose connection was started with "Add agent".
   * Contacts unmarked by hand are left alone.
   */
  fun autoMark(chats: List<Chat>, rhId: Long?) {
    val a = get("Agents", rhId); val n = get("NotAgents", rhId); val conns = get("AgentConns", rhId)
    val watching = Clock.System.now().toEpochMilliseconds() < watchUntil
    val newAgents = mutableSetOf<String>(); val newConns = mutableSetOf<String>()
    for (c in chats) {
      if (c.remoteHostId != rhId) continue
      val ci = c.chatInfo
      val isNew = watching && c.id !in watchBaseline
      when (ci) {
        is ChatInfo.Direct -> {
          if (c.id in a || c.id in n || ci.chatDeleted || ci.contactCard) continue
          val viaAddAgent = ci.contact.activeConn?.connId?.toString()?.let { it in conns } == true
          if (AeSettings.locked || isNew || viaAddAgent) newAgents += c.id
        }
        is ChatInfo.ContactConnection -> {
          val id = ci.contactConnection.pccConnId.toString()
          if (isNew && id !in conns) newConns += id
        }
        else -> {}
      }
    }
    if (newConns.isNotEmpty()) put("AgentConns", rhId, conns + newConns)
    if (newAgents.isNotEmpty()) put("Agents", rhId, a + newAgents)
  }
}
