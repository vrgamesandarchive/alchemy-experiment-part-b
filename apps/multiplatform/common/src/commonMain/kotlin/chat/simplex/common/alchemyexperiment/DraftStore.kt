package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf
import chat.simplex.common.model.ChatModel
import chat.simplex.common.platform.settings

/**
 * Pre-alpha 417: unsent text of each agent chat, saved on the phone per chat profile, so it is still there
 * after leaving the chat and after an app restart. Cleared only when the text is sent. Nothing is sent anywhere.
 */
object DraftStore {
  val version = mutableStateOf(0)

  private fun key(rhId: Long?, chatId: String): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperimentDraft_" + (rhId?.toString() ?: "local") + "_" + userId + "_" + chatId
  }

  fun get(rhId: Long?, chatId: String): String = key(rhId, chatId)?.let { settings.getString(it, "") } ?: ""

  fun set(rhId: Long?, chatId: String, text: String) {
    val k = key(rhId, chatId) ?: return
    if (settings.getString(k, "") == text) return
    if (text.isEmpty()) settings.remove(k) else settings.putString(k, text)
    version.value++
  }

  /** Home row preview: "Draft: <text>" on one line, or null when there is no draft. Pure. */
  fun homePreview(draft: String?): String? {
    val d = draft?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return "Draft: " + Cards.oneLine(d, 140)
  }
}
