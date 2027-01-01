package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.launch
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import chat.simplex.common.views.chat.item.ClickableText
import androidx.compose.ui.platform.LocalUriHandler
import chat.simplex.common.views.chat.item.openBrowserAlert
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.Icon
import chat.simplex.common.model.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import chat.simplex.common.platform.*
import chat.simplex.common.views.chatlist.markChatRead
import chat.simplex.common.views.chatlist.openChat
import chat.simplex.common.views.helpers.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.*

val AeFail = Color(0xFFFF5A5A)

/**
 * ALCHEMY EXPERIMENT two-way agent chat. Reads the agent chat with [AgentData.refresh] whenever the stock chat list
 * shows a change for it, and sends with [AgentData.send] (the stock send path). Agent chats only.
 * Files, voice, calls and everything else stay in the stock chat screen ("OPEN IN SIMPLEX").
 */
@Composable
fun AgentChatView(chatId: String, seat: Seat?, close: () -> Unit) {
  val chat = ChatModel.chats.value.firstOrNull { it.id == chatId }
  val rhId = ChatModel.currentRemoteHost.value?.remoteHostId
  AgentStore.version.value
  // agent chats only (respects the bot-only lock): anything else closes this view
  if (chat == null || !isAgentChat(chat, rhId)) { LaunchedEffect(Unit) { close() }; return }
  val last = chat.chatItems.lastOrNull()
  val sig = listOf(last?.id, last?.meta?.itemStatus?.let { it::class.simpleName }, last?.meta?.updatedAt, last?.text?.hashCode(), chat.chatStats.unreadCount, AgentChanges.ticks[chatId])
  LaunchedEffect(chatId, sig) {
    AgentData.refresh(chat, seat)
    if (chat.chatStats.unreadCount > 0 || chat.chatStats.unreadChat) markChatRead(chat)
  }
  LaunchedEffect(chatId) { while (true) { delay(60_000); ChatModel.getChat(chatId)?.let { AgentData.refresh(it, seat) } } }
  DisposableEffect(chatId) {
    // opening the chat reads it: remember the newest message, so later status updates alone do not light the home row
    HomeSeen.markSeen(chat.remoteHostId, chatId, chat.chatItems.lastOrNull()?.id)
    AlchemyExperimentAgentNav.openChat.value = chatId
    onDispose { if (AlchemyExperimentAgentNav.openChat.value == chatId) AlchemyExperimentAgentNav.openChat.value = null }
  }
  val digest = AgentData.digests[chatId]
  val now = Clock.System.now().toEpochMilliseconds()
  val card = Cards.build(digest, AgentData.loadMemory(chat), chat.chatStats.unreadCount, now)
  // M8: no Important filter; every message shows except the gated types (/context)
  val rows = Digest.rows(digest?.msgs ?: emptyList())
  // Pre-alpha 417: the unsent text is a saved draft per chat (survives leaving the chat and app restart)
  val text = remember(chatId) { mutableStateOf(DraftStore.get(chat.remoteHostId, chatId)) }
  fun setText(t: String) { text.value = t; DraftStore.set(chat.remoteHostId, chatId, t) }
  val sending = remember { mutableStateOf(false) }
  val error = remember(chatId) { mutableStateOf<String?>(null) }
  val cantSend = (chat.chatInfo as? ChatInfo.Direct)?.userCantSendReason()?.first
  AutoContext.version.value
  val autoOn = AutoContext.isOn(chat.remoteHostId, chatId)

  // M8: attachments and the modelSwitch list
  val pending = remember(chatId) { mutableStateOf<AePending?>(null) }
  val attachMenu = remember { mutableStateOf(false) }
  val modelSwitchMenu = remember { mutableStateOf(false) }
  val modelSwitchConfirm = remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  fun picked(uri: java.net.URI?, asFile: Boolean) {
    attachMenu.value = false
    if (uri == null) return
    scope.launch {
      val (p, err) = withContext(Dispatchers.Default) { AgentData.prepareAttachment(chatId, uri, asFile) }
      if (p != null) pending.value = p
      error.value = err
    }
  }
  val photoPicker = rememberFileChooserLauncher(true) { picked(it, false) }
  // Pre-alpha 417: take a photo with the camera (SimpleX camera capture, into the app's private temp folder)
  fun cameraPicked(uri: java.net.URI?) {
    attachMenu.value = false
    if (uri == null) return
    AeDraw.reset()
    scope.launch {
      val (p, err) = withContext(Dispatchers.Default) { AgentData.prepareAttachment(chatId, uri, false) }
      if (p != null) pending.value = p.copy(fromCamera = true) else AeCamera.deleteTemp(uri)
      error.value = err
    }
  }
  val launchCamera = rememberAeCameraLauncher { cameraPicked(it) }
  val filePicker = rememberFileChooserLauncher(true) { picked(it, true) }
  fun sendPending(p: AePending) {
    if (sending.value) return
    sending.value = true
    error.value = null
    val caption = text.value
    withBGApi {
      // Pre-alpha 420: a marked-up camera photo is sent (and saved) as the flattened marked-up image
      val marked = if (p.fromCamera && p.kind == PendingKind.IMAGE) AeDraw.flatten(p.uri) else null
      val sp = if (marked != null) p.copy(uri = marked) else p
      val err = try { AgentData.sendAttachment(chatId, sp, caption) } catch (e: Throwable) { "Not sent: ${e.message}" }
      withContext(Dispatchers.Main) {
        sending.value = false
        error.value = err
        if (err == null) {
          pending.value = null; setText("")
          // Pre-alpha 417: a camera photo goes to the gallery only when the setting is on
          // Pre-alpha 420: or when "Save locally" is checked on the capture preview
          if (p.fromCamera && (AeSettings.saveCameraPhotos.value || (AeSettings.saveLocally.value && p.kind == PendingKind.IMAGE))) withBGApi { AeCamera.saveToGallery(sp.uri) }
          if (p.fromCamera) AeCamera.deleteTemp(p.uri)
          if (marked != null) AeDraw.deleteMarked(marked)
          AeDraw.reset()
        }
      }
    }
  }

  fun send(msg: String, fromBox: Boolean) {
    val p = pending.value
    if (p != null && fromBox) { sendPending(p); return }
    val t = msg.trim()
    if (t.isEmpty() || sending.value) return
    sending.value = true
    error.value = null
    withBGApi {
      val err = try { AgentData.send(chatId, t) } catch (e: Throwable) { "Not sent: ${e.message}" }
      withContext(Dispatchers.Main) {
        sending.value = false
        error.value = err
        if (err == null && fromBox) setText("")
      }
    }
  }

  AgentChatContent(
    name = chat.chatInfo.chatViewName,
    seatLabel = seat?.label,
    card = card,
    rows = rows,
    loaded = digest != null,
    onAttach = { attachMenu.value = true },
    pending = pending.value,
    onRemovePending = { pending.value?.let { if (it.fromCamera) AeCamera.deleteTemp(it.uri) }; pending.value = null; AeDraw.reset() },
    onModelSwitch = { modelSwitchConfirm.value = null; modelSwitchMenu.value = true },
    attachments = AgentData.attachments[chatId] ?: emptyMap(),
    attachmentRhId = chat.remoteHostId,
    attachMenu = attachMenu.value,
    onAttachPhoto = { scope.launch { photoPicker.launch("image/*") } },
    onAttachFile = { scope.launch { filePicker.launch("*/*") } },
    onAttachCamera = if (aeCameraAvailable) ({ launchCamera() }) else null,
    onAttachClose = { attachMenu.value = false },
    modelSwitchMenu = modelSwitchMenu.value,
    modelSwitchModels = run { ModelSwitchCommands.version.value; ModelSwitchCommands.list() },
    modelSwitchConfirm = modelSwitchConfirm.value,
    // Pre-alpha 417: any command in the saved list can be sent (no fixed allowlist). Status-type commands send right away.
    onModelSwitchPick = { c -> if (ModelSwitchCommands.isStatusCommand(c)) { modelSwitchMenu.value = false; send(c, false) } else modelSwitchConfirm.value = c },
    onModelSwitchConfirm = { c -> modelSwitchConfirm.value = null; modelSwitchMenu.value = false; send(c, false) },
    onModelSwitchAdd = { ModelSwitchCommands.addSaved(it) },
    onModelSwitchRemove = { ModelSwitchCommands.removeSaved(it) },
    onModelSwitchCancelConfirm = { modelSwitchConfirm.value = null },
    onModelSwitchClose = { modelSwitchConfirm.value = null; modelSwitchMenu.value = false },
    text = text.value,
    onText = { setText(it) },
    sending = sending.value,
    error = error.value,
    cantSend = cantSend,
    onSend = { send(text.value, true) },
    onCommand = { send(it, false) },
    onOpenSimplex = { withBGApi { openChat(secondaryChatsCtx = null, chat.remoteHostId, chat.chatInfo) } },
    onBack = close,
    autoContext = autoOn,
    onToggleAutoContext = { AutoContext.set(chat.remoteHostId, chatId, !autoOn) },
  )
  BackHandler(enabled = ChatModel.chatId.value == null && !ModalManager.start.hasModalsOpen(), onBack = close)
}

/** Pure UI for the agent chat, rendered in previews. [rows] are oldest first. */
@Composable
fun AgentChatContent(
  name: String,
  seatLabel: String?,
  card: CardUi,
  rows: List<ChatRow>,
  loaded: Boolean,
  text: String,
  onText: (String) -> Unit,
  sending: Boolean,
  error: String?,
  cantSend: String?,
  onSend: () -> Unit,
  onCommand: (String) -> Unit,
  onOpenSimplex: () -> Unit,
  onBack: () -> Unit,
  autoContext: Boolean = false,
  onToggleAutoContext: () -> Unit = {},
  onAttach: () -> Unit = {},
  pending: AePending? = null,
  onRemovePending: () -> Unit = {},
  onModelSwitch: () -> Unit = {},
  attachments: Map<Long, ChatItem> = emptyMap(),
  attachmentRhId: Long? = null,
  attachMenu: Boolean = false,
  onAttachPhoto: () -> Unit = {},
  onAttachFile: () -> Unit = {},
  onAttachCamera: (() -> Unit)? = null,
  onAttachClose: () -> Unit = {},
  modelSwitchMenu: Boolean = false,
  modelSwitchModels: List<String> = ModelSwitchCommands.DEFAULT,
  modelSwitchConfirm: String? = null,
  onModelSwitchPick: (String) -> Unit = {},
  onModelSwitchConfirm: (String) -> Unit = {},
  onModelSwitchCancelConfirm: () -> Unit = {},
  onModelSwitchClose: () -> Unit = {},
  onModelSwitchAdd: (String) -> Boolean = { false },
  onModelSwitchRemove: (String) -> Unit = {},
  modelSwitchStartAdding: Boolean = false,
  modelSwitchStartRemoving: Boolean = false,
) {
  // M7c: /new and /stop ask first ("new" or "stop")
  val confirm = remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  val focus = remember { FocusRequester() }
  // the text box keeps its cursor; when the text is changed from outside (sent, /goal) the cursor goes to the end
  val field = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
  if (field.value.text != text) field.value = TextFieldValue(text, TextRange(text.length))
  val clipboard = LocalClipboardManager.current
  val copy: (String) -> Unit = { t -> clipboard.setText(AnnotatedString(t)); try { showToast("Copied") } catch (e: Throwable) { } }
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
  Box(Modifier.fillMaxSize()) {
  Column(
    Modifier.fillMaxSize().background(Ae.Bg)
      .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
      .windowInsetsPadding(WindowInsets.systemBars).imePadding()
  ) {
    // header
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      AeButton("<", onBack)
      Spacer(Modifier.width(10.dp))
      Initial(name, 34.dp)
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        Text(name, color = Ae.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(seatLabel, if (card.busy) "BUSY" else "IDLE").joinToString(" · "), color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      // M7c: the two switches replace OPEN IN SIMPLEX
      Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AeToggle("Auto /context", autoContext, onToggleAutoContext)
      }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Line))
    // status strip
    Column(Modifier.fillMaxWidth().background(Ae.Card).padding(horizontal = 14.dp, vertical = 8.dp)) {
      // M9b: no model name line above the context bar
      // M9: the context bar (fixed size, headroom written inside)
      if (card.working != null) { Text(card.working, color = Ae.Text, fontSize = 11.sp, fontFamily = AeMono, maxLines = 1); Spacer(Modifier.height(6.dp)) }
      AeContextBar(card.context)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Faint))
    // messages, newest at the bottom
    val listState = rememberLazyListState()
    val reversed = rows.asReversed()
    // M7c: follow new messages when at or near the bottom, else offer a jump button
    val newestKey = reversed.firstOrNull()?.let { rowKey(it) }
    val newestMine = (rows.lastOrNull() as? ChatRow.Msg)?.m?.raw?.sent == true
    val prevKey = remember { mutableStateOf<String?>(null) }
    val showJump = remember { mutableStateOf(false) }
    LaunchedEffect(newestKey) {
      when (ChatScroll.onNewest(prevKey.value, newestKey, ChatScroll.nearBottom(listState.firstVisibleItemIndex), newestMine)) {
        ChatScroll.Action.SCROLL -> { showJump.value = false; listState.animateScrollToItem(0) }
        ChatScroll.Action.SHOW_BUTTON -> showJump.value = true
        ChatScroll.Action.NONE -> {}
      }
      if (newestKey != null) prevKey.value = newestKey
    }
    val atBottom = remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    LaunchedEffect(atBottom.value) { if (atBottom.value) showJump.value = false }
    Box(Modifier.weight(1f).fillMaxWidth()) {
      if (!loaded) Text("Loading...", Modifier.align(Alignment.Center), color = Ae.Dim, fontSize = 14.sp)
      else if (rows.isEmpty()) Text("No messages yet. Say hello, or tap /new.", Modifier.align(Alignment.Center).padding(24.dp), color = Ae.Dim, fontSize = 14.sp)
      // M7b: long-press a bubble copies it, so no text-selection wrapper (it would take the long-press)
      LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(12.dp)) {
        items(reversed, key = { r -> rowKey(r) }) { r ->
          when (r) {
            is ChatRow.Msg -> MsgBubble(r.m, copy, attachments[r.m.id]?.let { ci -> { AeAttachment(ci, attachments.values.sortedBy { it.id }, attachmentRhId) } })
            else -> {}
          }
        }
      }
      if (showJump.value) {
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).background(Ae.Bg)) {
          AeButton("NEW MESSAGES \u2193") { showJump.value = false; scope.launch { listState.animateScrollToItem(0) } }
        }
      }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Line))
    // errors and composer
    if (error != null) Text(error, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), color = AeFail, fontSize = 13.sp)
    confirm.value?.let { c ->
      Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (c == "stop") "Are you sure? This stops the agent's current job." else if (c == "approve") "Approve the agent's pending request?" else "Start a fresh session for this agent?", Modifier.weight(1f), color = Ae.Text, fontSize = 13.sp)
        AeButton("SEND /$c") { confirm.value = null; onCommand("/$c") }
        Spacer(Modifier.width(6.dp))
        AeButton("CANCEL") { confirm.value = null }
      }
    }
    if (cantSend != null) {
      Text("Can't send: $cantSend", Modifier.fillMaxWidth().padding(14.dp), color = Ae.Dim, fontSize = 13.sp)
    } else {
      if (pending != null) AePendingPreview(pending, onRemovePending)
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // M8: attach a photo or file; modelSwitch command list
        // M11: the attach button shows the stock SimpleX paperclip
        Box(
          Modifier.clip(RoundedCornerShape(2.dp)).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).clickable(onClick = onAttach)
            .padding(horizontal = 12.dp, vertical = 6.dp),
          contentAlignment = Alignment.Center
        ) { Icon(painterResource(MR.images.ic_attach_file_filled_500), "Attach", Modifier.size(18.dp), tint = Ae.Text) }
        AeButton("model switch", onModelSwitch)
        AeButton("/new") { confirm.value = "new" }
        // M9: /approve replaces the /context button (auto /context keeps running quietly)
        AeButton("/approve") { confirm.value = "approve" }
        // M7c: /goal fills the box (does not send), /stop asks first
        AeButton("/goal") { onText(goalText(text)); try { focus.requestFocus() } catch (e: Throwable) { } }
        AeButton("/stop") { confirm.value = "stop" }
        if (sending) Text("Sending...", Modifier.align(Alignment.CenterVertically), color = Ae.Dim, fontSize = 12.sp)
      }
      Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f).heightIn(min = 44.dp, max = 160.dp).clip(RoundedCornerShape(2.dp)).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).padding(horizontal = 12.dp, vertical = 11.dp)) {
          if (text.isEmpty()) Text("Message", color = Ae.Faint, fontSize = 15.sp)
          BasicTextField(field.value, { v -> field.value = v; if (v.text != text) onText(v.text) }, Modifier.fillMaxWidth().focusRequester(focus), textStyle = TextStyle(color = Ae.Text, fontSize = 15.sp, fontFamily = AeSerif), cursorBrush = SolidColor(Ae.Text))
        }
        Spacer(Modifier.width(8.dp))
        val canSend = (text.isNotBlank() || pending != null) && !sending
        Box(
          Modifier.height(44.dp).clip(RoundedCornerShape(2.dp)).background(if (canSend) Ae.Text else Ae.Bg).border(1.dp, if (canSend) Ae.Text else Ae.Faint, RoundedCornerShape(2.dp))
            .clickable(enabled = canSend, onClick = onSend).padding(horizontal = 14.dp),
          contentAlignment = Alignment.Center
        ) { Text("SEND", color = if (canSend) Ae.Bg else Ae.Faint, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold) }
      }
    }
  }
  }
  if (attachMenu) AeAttachMenu(onAttachPhoto, onAttachFile, onAttachClose, onAttachCamera)
  if (modelSwitchMenu) AeModelSwitchMenu(modelSwitchModels, modelSwitchConfirm, onModelSwitchPick, onModelSwitchConfirm, onModelSwitchCancelConfirm, onModelSwitchClose, onModelSwitchAdd, onModelSwitchRemove, modelSwitchStartAdding, modelSwitchStartRemoving)
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MsgBubble(m: AgentMsg, copy: (String) -> Unit, attachment: (@Composable () -> Unit)? = null) {
  val r = m.raw
  Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = if (r.sent) Alignment.End else Alignment.Start) {
    Column(
      Modifier.widthIn(max = 520.dp).fillMaxWidth(0.88f).wrapContentWidth(if (r.sent) Alignment.End else Alignment.Start)
        .clip(RoundedCornerShape(2.dp))
        .background(if (r.sent) Color(0xFF161616) else Ae.Card)
        .border(1.dp, if (r.failed) AeFail else if (r.sent) Ae.Line else Ae.Faint, RoundedCornerShape(2.dp))
        // M7b: long-press copies the full text
        .combinedClickable(onClick = {}, onLongClick = { if (r.text.isNotEmpty()) copy(r.text) })
        .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
      val mono = m.kind == MsgKind.STATUS || m.kind == MsgKind.COMMAND
      // Pre-alpha 417: status updates (heartbeats, compaction, session reset) are always grey
      val color = if (!r.sent && AgentReplyParser().isStatus(r.text)) Ae.Dim else Ae.Text
      attachment?.invoke()
      if (attachment != null && r.text.isEmpty()) {
        // no caption
      } else if (m.kind == MsgKind.COMMAND) {
        Text(r.text, color = color, fontSize = 13.sp, fontFamily = AeMono)
      } else {
        // M7b: code and prompt blocks get their own box with a COPY button (M7c: in every kind of reply)
        MsgParts.split(r.text).forEach { p ->
          when (p) {
            is MsgPart.Plain -> LinkText(inlineCode(p.text), color, if (mono) 13.sp else 15.sp, if (mono) AeMono else AeSerif) { if (r.text.isNotEmpty()) copy(r.text) }
            is MsgPart.Code -> CopyBlock("CODE", p.text, mono = true, copy = copy)
            is MsgPart.Prompt -> CopyBlock("PROMPT", p.text, mono = false, copy = copy, links = true)
          }
        }
      }
      Spacer(Modifier.height(3.dp))
      // M7b: ticks like the stock chat
      val rec = if (r.receipt != Receipt.NONE) r.receipt else if (r.failed) Receipt.FAILED else if (r.warning) Receipt.WARNING else if (r.pending) Receipt.SENDING else Receipt.NONE
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(clock(r.ts), color = Ae.Dim, fontSize = 10.sp, fontFamily = AeMono)
        if (r.sent) receiptText(rec)?.let { (t, c) -> Spacer(Modifier.width(6.dp)); Text(t, color = c, fontSize = 11.sp, fontFamily = AeMono) }
      }
    }
  }
}

private fun rowKey(r: ChatRow): String = when (r) { is ChatRow.Msg -> "m" + r.m.id; is ChatRow.Hidden -> "h" + r.firstId }

/** M7c: "/goal " in front of what is typed (once), so the goal can be typed before sending. Pure, unit-tested. */
fun goalText(current: String): String {
  val t = current.trimStart()
  return if (t.startsWith("/goal")) current else "/goal " + t
}

/** M7c: a small switch, "Label  ON/OFF". */
@Composable
private fun AeToggle(label: String, on: Boolean, onClick: () -> Unit) {
  Row(
    Modifier.clip(RoundedCornerShape(2.dp)).border(1.dp, if (on) Ae.Line else Ae.Faint, RoundedCornerShape(2.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, color = if (on) Ae.Text else Ae.Dim, fontSize = 11.sp, fontFamily = AeMono)
    Spacer(Modifier.width(6.dp))
    Text(if (on) "ON" else "OFF", color = if (on) Ae.Text else Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, fontWeight = FontWeight.Bold)
  }
}

/** Ticks like the stock chat: sending, one tick sent, two ticks delivered. M7b. */
internal fun receiptText(r: Receipt): Pair<String, Color>? = when (r) {
  Receipt.NONE -> null
  Receipt.SENDING -> "sending" to Ae.Dim
  Receipt.SENT -> "\u2713" to Ae.Dim
  Receipt.DELIVERED -> "\u2713\u2713" to Ae.Text
  Receipt.WARNING -> "! delivery warning" to Color(0xFFFFB347)
  Receipt.FAILED -> "NOT SENT" to AeFail
}

/** A code or prompt block inside a bubble: label and COPY at the top, then the text. COPY copies only this block. */
@Composable
private fun CopyBlock(label: String, text: String, mono: Boolean, copy: (String) -> Unit, links: Boolean = false) {
  Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp)).background(Ae.Bg).border(1.dp, Ae.Faint, RoundedCornerShape(2.dp))) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(label, Modifier.weight(1f), color = Ae.Dim, fontSize = 9.sp, fontFamily = AeMono, letterSpacing = 1.sp)
      Text("COPY", Modifier.clickable { copy(text) }.padding(horizontal = 10.dp, vertical = 6.dp), color = Ae.Text, fontSize = 10.sp, fontFamily = AeMono, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
    }
    if (mono) {
      Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        Text(text, color = Ae.Text, fontSize = 12.sp, fontFamily = AeMono, softWrap = false)
      }
    } else {
      if (links) Box(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) { LinkText(AnnotatedString(text), Ae.Text, 14.sp, AeSerif) { copy(text) } }
      else Text(text, Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), color = Ae.Text, fontSize = 14.sp, fontFamily = AeSerif)
    }
  }
}

/**
 * Pre-alpha 417: message text with links underlined and tappable. A tap on a link asks first (the stock SimpleX
 * "open link?" prompt), then opens it in the browser. Text without links is drawn as before. Long-press copies.
 */
@Composable
private fun LinkText(text: AnnotatedString, color: Color, size: androidx.compose.ui.unit.TextUnit, family: androidx.compose.ui.text.font.FontFamily, onLong: () -> Unit) {
  val links = MsgLinks.find(text.text)
  val style = TextStyle(color = color, fontSize = size, fontFamily = family)
  if (links.isEmpty()) { Text(text, style = style); return }
  val uriHandler = LocalUriHandler.current
  val annotated = buildAnnotatedString {
    append(text)
    links.forEach { l ->
      addStyle(SpanStyle(textDecoration = TextDecoration.Underline), l.range.first, l.range.last + 1)
      addStringAnnotation("ORO_URL", l.url, l.range.first, l.range.last + 1)
    }
  }
  ClickableText(annotated, style = style,
    onLongClick = { onLong() },
    onClick = { offset ->
      annotated.getStringAnnotations("ORO_URL", offset, offset).firstOrNull()?.let { openBrowserAlert(it.item, uriHandler) }
    },
    shouldConsumeEvent = { offset -> annotated.getStringAnnotations("ORO_URL", offset, offset).isNotEmpty() })
}

/** `inline code` inside a sentence: backticks removed, drawn in mono on black. */
private fun inlineCode(text: String): AnnotatedString {
  val (plain, ranges) = MsgParts.inlineCode(text)
  return buildAnnotatedString {
    append(plain)
    ranges.forEach { addStyle(SpanStyle(fontFamily = AeMono, background = Ae.Bg, fontSize = 13.sp), it.first, it.last + 1) }
  }
}

private fun clock(ts: Long): String {
  val tz = TimeZone.currentSystemDefault()
  val t = Instant.fromEpochMilliseconds(ts).toLocalDateTime(tz)
  val today = Clock.System.now().toLocalDateTime(tz).date
  val hm = t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
  return if (t.date == today) hm else "${t.date} $hm"
}
