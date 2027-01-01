package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateMapOf
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.views.helpers.*
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Card facts kept on the phone so they survive when the /new or /context reply scrolls out of the loaded page. */
@Serializable
data class CardMemory(val newInfo: NewInfo? = null, val newTs: Long? = null, val context: ContextInfo? = null, val contextTs: Long? = null)

/**
 * ALCHEMY EXPERIMENT: agent chat data for cards and the chat view.
 * Reads the same local database the stock chat screen reads (core command APIGetChat, last page only),
 * and sends with the same calls the stock compose box uses (apiSendMessages + addSentChatItem).
 * No new network code, no core changes.
 */
object AgentData {
  const val PAGE = 200
  val digests = mutableStateMapOf<String, AgentDigest>()
  val memory = mutableStateMapOf<String, CardMemory>()
  private val locks = mutableMapOf<String, Mutex>()
  private val js = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false }

  private fun memKey(chat: Chat): String? {
    val userId = ChatModel.currentUser.value?.userId ?: return null
    return "AlchemyExperimentCard_" + (chat.remoteHostId?.toString() ?: "local") + "_" + userId + "_" + chat.id
  }

  fun loadMemory(chat: Chat): CardMemory {
    memory[chat.id]?.let { return it }
    val k = memKey(chat) ?: return CardMemory()
    val m = try { settings.getString(k, "").takeIf { it.isNotEmpty() }?.let { js.decodeFromString<CardMemory>(it) } } catch (e: Throwable) { null } ?: CardMemory()
    memory[chat.id] = m
    return m
  }

  private fun remember(chat: Chat, d: AgentDigest) {
    val old = loadMemory(chat)
    var m = old
    if (d.newInfo != null && (old.newTs == null || (d.newTs ?: 0) >= old.newTs)) m = m.copy(newInfo = d.newInfo, newTs = d.newTs)
    if (d.context != null && (old.contextTs == null || (d.contextTs ?: 0) >= old.contextTs)) m = m.copy(context = d.context.copy(raw = ""), contextTs = d.contextTs)
    if (m != old) {
      memory[chat.id] = m
      memKey(chat)?.let { settings.putString(it, js.encodeToString(m)) }
    }
  }

  /** M8: the stock chat items that carry an image, video or file, by chat id then item id. Memory only. */
  val attachments = mutableStateMapOf<String, Map<Long, ChatItem>>()

  fun attachKind(ci: ChatItem): AttachKind? {
    if (ci.file == null) return null
    return when (ci.content.msgContent) {
      is MsgContent.MCImage -> AttachKind.IMAGE
      is MsgContent.MCVideo -> AttachKind.VIDEO
      is MsgContent.MCFile -> AttachKind.FILE
      is MsgContent.MCVoice -> AttachKind.VOICE
      else -> null
    }
  }

  fun toRaw(ci: ChatItem): RawMsg? {
    if (ci.meta.itemDeleted != null) return null
    val mc = ci.content.msgContent ?: return null
    val st = ci.meta.itemStatus
    // the raw message text (markdown and ``` fences untouched), never the formatted version
    val attach = attachKind(ci)
    // M8: an image, video or file shows itself (M9: voice too); its caption (if any) is the text. Other attachments keep the old note.
    val text = mc.text.replace("\r\n", "\n").ifBlank { if (mc is MsgContent.MCText || attach != null) "" else "[file or voice message: open in [redacted]]" }
    return RawMsg(
      id = ci.id,
      sent = ci.chatDir.sent,
      text = text,
      ts = ci.meta.itemTs.toEpochMilliseconds(),
      failed = st is CIStatus.CISSndError || st is CIStatus.SndErrorAuth,
      warning = st is CIStatus.SndWarning,
      pending = st is CIStatus.SndNew,
      receipt = if (ci.chatDir.sent) receipt(st) else Receipt.NONE,
      attach = attach,
      unread = !ci.chatDir.sent && st is CIStatus.RcvNew,
    )
  }

  /** Same states the stock chat shows as ticks: clock, one tick (sent), two ticks (delivered), warning, error. M7b. */
  fun receipt(st: CIStatus): Receipt = when (st) {
    is CIStatus.SndNew -> Receipt.SENDING
    is CIStatus.SndSent -> Receipt.SENT
    is CIStatus.SndRcvd -> Receipt.DELIVERED
    is CIStatus.SndWarning -> Receipt.WARNING
    is CIStatus.CISSndError, is CIStatus.SndErrorAuth -> Receipt.FAILED
    else -> Receipt.NONE
  }

  /** Silent read of the last page of one agent chat (no alerts, not logged to the terminal). */
  suspend fun refresh(chat: Chat, seat: Seat?) {
    val ci = chat.chatInfo
    if (ci !is ChatInfo.Direct) return
    val lock = synchronized(locks) { locks.getOrPut(chat.id) { Mutex() } }
    val (items, parser) = lock.withLock {
      val r = try {
        ChatModel.controller.sendCmd(chat.remoteHostId, CC.ApiGetChat(ci.chatType, ci.apiId, null, null, ChatPagination.Last(PAGE)), log = false)
      } catch (e: Throwable) { Log.e(TAG, "ALCHEMY EXPERIMENT refresh: ${e.message}"); return }
      if (r !is API.Result || r.res !is CR.ApiChat) { Log.e(TAG, "ALCHEMY EXPERIMENT refresh bad response: ${r.responseType}"); return }
      val items = r.res.chat.chatItems.mapNotNull { toRaw(it) }
      val atts = r.res.chat.chatItems.filter { attachKind(it) != null }.associateBy { it.id }
      val parser = AgentParsers.forAgent(seat, ci.chatViewName)
      val d = Digest.build(items, parser, Clock.System.now().toEpochMilliseconds())
      withContext(Dispatchers.Main) {
        digests[chat.id] = d
        attachments[chat.id] = atts
        remember(chat, d)
      }
      items to parser
    }
    // M7b: auto /context (off unless switched on in this agent's chat)
    AutoContext.onRefresh(chat, items, parser, Clock.System.now().toEpochMilliseconds())
  }

  /**
   * Sends one text message exactly like the stock compose box: apiSendMessages, then addSentChatItem.
   * Returns null when sent, or a short reason when not. The stock error alert also shows on failure.
   */
  suspend fun send(chatId: String, text: String): String? {
    val chat = ChatModel.getChat(chatId) ?: return "Chat not found."
    val ci = chat.chatInfo
    if (ci !is ChatInfo.Direct) return "Only agent chats can be used here."
    if (!AgentStore.isAgent(chat.remoteHostId, chat.id)) return "This chat is not marked as an agent."
    ci.userCantSendReason()?.let { return it.first }
    val items = ChatModel.controller.apiSendMessages(
      rh = chat.remoteHostId,
      type = ci.chatType,
      id = ci.apiId,
      scope = ci.groupChatScope(),
      composedMessages = listOf(ComposedMessage(null, null, MsgContent.MCText(text), emptyMap()))
    )
    if (items.isNullOrEmpty()) return "Not sent. Your text is still in the box."
    items.forEach { a ->
      withContext(Dispatchers.Main) { ChatModel.addSentChatItem(ChatModel.chatsContext, chat.remoteHostId, a.chatInfo, a.chatItem) }
    }
    return null
  }

  /** M8: prepare one picked photo, video or file the same way the stock compose box does (processPickedMedia / processPickedFile). */
  suspend fun prepareAttachment(chatId: String, uri: java.net.URI, asFile: Boolean): Pair<AePending?, String?> {
    val chat = ChatModel.getChat(chatId) ?: return null to "Chat not found."
    val ci = chat.chatInfo as? ChatInfo.Direct ?: return null to "Only agent chats can be used here."
    val max = getMaxFileSize(FileProtocol.XFTP, ChatModel.currentUser.value?.profile)
    if ((getFileSize(uri) ?: 0) > max) return null to "That file is too large to send."
    val name = getFileName(uri)
    val lower = name?.lowercase() ?: ""
    val video = lower.endsWith(".mov") || lower.endsWith(".avi") || lower.endsWith(".mp4") || lower.endsWith(".mpg") || lower.endsWith(".mpeg") || lower.endsWith(".mkv") || lower.endsWith(".webm")
    val p = when {
      !asFile && isImage(uri) -> {
        val gif = (getBitmapFromUri(uri, false)?.hasAlpha() == true) && isAnimImage(uri, getDrawableFromUri(uri, false))
        AePending(uri, if (gif) PendingKind.GIF else PendingKind.IMAGE, resizeImageFileToStrSize(uri, 14000) ?: getBitmapFromUri(uri, false)?.let { resizeImageToStrSize(it, 14000) }, name, gif)
      }
      !asFile && video -> {
        val pd = getBitmapFromVideo(uri)
        AePending(uri, PendingKind.VIDEO, pd.preview?.let { resizeImageToStrSize(it, 14000) }, name, false, pd.duration?.div(1000)?.toInt() ?: 0)
      }
      else -> AePending(uri, PendingKind.FILE, null, name, false)
    }
    return p to null
  }

  /**
   * M8: sends one attachment with the typed text as its caption, the same steps as the stock compose box
   * (save the file, apiSendMessages, addSentChatItem). Returns null when sent, or a short reason when not.
   */
  suspend fun sendAttachment(chatId: String, p: AePending, text: String): String? {
    val chat = ChatModel.getChat(chatId) ?: return "Chat not found."
    val ci = chat.chatInfo
    if (ci !is ChatInfo.Direct) return "Only agent chats can be used here."
    if (!AgentStore.isAgent(chat.remoteHostId, chat.id)) return "This chat is not marked as an agent."
    ci.userCantSendReason()?.let { return it.first }
    val caption = text.trim()
    val mc: MsgContent
    val cf: CryptoFile
    when (p.kind) {
      PendingKind.IMAGE, PendingKind.GIF -> {
        cf = (if (p.kind == PendingKind.GIF) saveAnimImage(p.uri) else saveImage(p.uri)) ?: return "Could not read that image."
        mc = MsgContent.MCImage(caption, p.preview ?: "")
      }
      PendingKind.VIDEO -> {
        cf = saveFileFromUri(p.uri, getMaxFileSize(FileProtocol.XFTP, ChatModel.currentUser.value?.profile)) ?: return "Could not read that video."
        mc = MsgContent.MCVideo(caption, p.preview ?: "", p.duration)
      }
      PendingKind.FILE -> {
        cf = saveFileFromUri(p.uri, getMaxFileSize(FileProtocol.XFTP, ChatModel.currentUser.value?.profile)) ?: return "Could not read that file."
        mc = MsgContent.MCFile(caption)
      }
    }
    val items = ChatModel.controller.apiSendMessages(
      rh = chat.remoteHostId,
      type = ci.chatType,
      id = ci.apiId,
      scope = ci.groupChatScope(),
      composedMessages = listOf(ComposedMessage(cf, null, mc, emptyMap())),
      live = false,
    )
    if (items.isNullOrEmpty()) return "Not sent. The attachment is still there."
    items.forEach { a ->
      withContext(Dispatchers.Main) { ChatModel.addSentChatItem(ChatModel.chatsContext, chat.remoteHostId, a.chatInfo, a.chatItem) }
    }
    return null
  }
}

enum class PendingKind { IMAGE, GIF, VIDEO, FILE }

/** M8: one attachment picked with "+", waiting above the input to be sent. */
data class AePending(val uri: java.net.URI, val kind: PendingKind, val preview: String?, val name: String?, val gif: Boolean, val duration: Int = 0, val fromCamera: Boolean = false)

/**
 * ALCHEMY EXPERIMENT (M7b): counts delivery-status changes per chat, bumped from the stock event handler.
 * The chat list preview only changes for the last item; this also catches ticks on older items.
 */
object AgentChanges {
  val ticks = mutableStateMapOf<String, Int>()
  fun bump(chatId: String) {
    try { ticks[chatId] = (ticks[chatId] ?: 0) + 1 } catch (e: Throwable) { }
  }
}

/** ALCHEMY EXPERIMENT notification rules for agent chats. Never throws. */
object AeNtf {
  /**
   * True to skip a message notification: a heartbeat, compaction or session-reset line from an agent,
   * or any agent message while its ALCHEMY EXPERIMENT chat view is open and the app is on screen.
   */
  fun suppress(rhId: Long?, cInfo: ChatInfo, cItem: ChatItem, appOnScreen: Boolean): Boolean = try {
    if (cInfo !is ChatInfo.Direct || cItem.chatDir.sent || !AgentStore.isAgent(rhId, cInfo.id)) false
    else if (appOnScreen && AlchemyExperimentAgentNav.openChat.value == cInfo.id) true
    else AgentParsers.forAgent(null, cInfo.chatViewName).isStatus(cItem.text)
  } catch (e: Throwable) { false }
}
