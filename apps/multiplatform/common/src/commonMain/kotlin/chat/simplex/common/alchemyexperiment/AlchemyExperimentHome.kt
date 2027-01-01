package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.CurrentColors
import chat.simplex.common.views.chatlist.openChat
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.onboarding.SetNotificationsModeAdditions
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import kotlinx.coroutines.launch

/** ALCHEMY EXPERIMENT black-and-white palette. Fixed, it does not follow the stock theme. */
object Ae {
  val Bg = Color(0xFF000000)
  val Card = Color(0xFF0B0B0B)
  val Line = Color(0xFFFFFFFF)
  val Dim = Color(0xFF8A8A8A)
  val Faint = Color(0xFF3A3A3A)
  val Text = Color(0xFFFFFFFF)
}

/** One seat card on home. */
data class SeatUi(val seat: Seat, val agentName: String?, val chatKey: String?, val card: CardUi? = null)

/** One row of the AGENTS list. */
data class AgentUi(val chatKey: String, val name: String, val card: CardUi? = null)

/**
 * ALCHEMY EXPERIMENT: the start screen. Reads the chat list already loaded in ChatModel.
 * M4: header, seat cards (placeholders for model and context), Coming soon, agents list.
 */
@Composable
fun AlchemyExperimentHome(stopped: Boolean) {
  val rhId = ChatModel.currentRemoteHost.value?.remoteHostId
  ChatOrderStore.version.value
  SeatStore.version.value
  AgentStore.version.value
  LaunchedEffect(rhId, ChatModel.currentUser.value?.userId) { SeatStore.migrate(rhId) }
  val allow = AeSettings.allowFriendChats.value
  val allChats = ChatModel.chats.value
  LaunchedEffect(allChats, allow) { ChatOrderStore.registerNew(allChats); AgentStore.autoMark(allChats, rhId) }
  val agentChats = ChatOrderStore.sorted(allChats.filter { isAgentChat(it, rhId) })
  val byId = agentChats.associateBy { it.id }
  val seatOf = Seat.values().mapNotNull { s -> SeatStore.get(s, rhId)?.let { it to s } }.toMap()
  // M6: read each agent chat again whenever the stock chat list shows a change for it (no new network code)
  agentChats.forEach { c ->
    key(c.id) {
      val last = c.chatItems.lastOrNull()
      val sig = listOf(last?.id, last?.meta?.itemStatus?.let { it::class.simpleName }, last?.meta?.updatedAt, last?.text?.hashCode())
      LaunchedEffect(sig, seatOf[c.id]) { AgentData.refresh(c, seatOf[c.id]) }
    }
  }
  // relative times and busy/idle age even when nothing arrives
  val tick = remember { mutableStateOf(0) }
  LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); tick.value++; ChatModel.chats.value.filter { isAgentChat(it, rhId) }.forEach { AgentData.refresh(it, seatOf[it.id]) } } }
  tick.value
  val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
  fun cardOf(c: Chat) = Cards.build(AgentData.digests[c.id], AgentData.loadMemory(c), c.chatStats.unreadCount, now)
  val seats = PreAlphaSeats.map { s ->
    val c = SeatStore.get(s, rhId)?.let { byId[it] }
    SeatUi(s, c?.chatInfo?.chatViewName, c?.id, c?.let { cardOf(it) })
  }
  val agents = agentChats.map { AgentUi(it.id, it.chatInfo.chatViewName, cardOf(it)) }
  val agentChatOpen = AlchemyExperimentAgentNav.openChat.value
  // links started with "Add agent" that are still connecting
  val pendingChats = allChats.filter { c -> val ci = c.chatInfo; c.remoteHostId == rhId && ci is ChatInfo.ContactConnection && AgentStore.isAgentConnection(rhId, ci.contactConnection.pccConnId) }
  val pending = pendingChats.map { AgentUi(it.id, it.chatInfo.chatViewName) }
  // contact requests and group invites wait hidden; counted on home only once friend chats are allowed
  val waiting = if (!allow) 0 else allChats.count { c -> val ci = c.chatInfo
    c.remoteHostId == rhId && (ci is ChatInfo.ContactRequest || (ci is ChatInfo.Group && ci.groupInfo.membership.memberStatus == GroupMemberStatus.MemInvited)) }
  val overlay = remember { mutableStateOf(HomeOverlay.NONE) }
  val loading = ChatModel.chatRunning.value == null || (ChatModel.chatRunning.value == true && ChatModel.currentUser.value == null)
  val picking = remember { mutableStateOf<Seat?>(null) }
  val scope = rememberCoroutineScope()

  // Light status bar icons over the black home; give back the theme look when a chat or a stock screen covers it.
  val homeVisible = ChatModel.chatId.value == null && !ModalManager.start.hasModalsOpen() && !AlchemyExperimentNav.showStock.value && !ModalManager.fullscreen.hasModalsOpen()
  DisposableEffect(homeVisible) {
    if (homeVisible) platform.androidSetStatusAndNavigationBarAppearance(false, false)
    else { val c = CurrentColors.value.colors; platform.androidSetStatusAndNavigationBarAppearance(c.isLight, c.isLight) }
    onDispose { val c = CurrentColors.value.colors; platform.androidSetStatusAndNavigationBarAppearance(c.isLight, c.isLight) }
  }

  fun open(chatKey: String) {
    // M6: agent chats open in the ALCHEMY EXPERIMENT chat view; "OPEN IN SIMPLEX" there opens the stock chat
    if (agentChats.any { it.id == chatKey }) { AlchemyExperimentAgentNav.openChat.value = chatKey; return }
    val chat = pendingChats.firstOrNull { it.id == chatKey } ?: return
    scope.launch { openChat(secondaryChatsCtx = null, chat.remoteHostId, chat.chatInfo) }
  }

  // Pre-alpha 416: redesigned home, three fixed rows (Agent 3, Agent 1, Agent 2) in the saved order.
  HomeLayoutStore.version.value
  val screen = remember { mutableStateOf<HomeScreenOverlay>(HomeScreenOverlay.None) }
  val updateShown = remember { mutableStateOf(false) }
  val checking = remember { mutableStateOf(false) }
  val updateResult = remember { mutableStateOf<UpdateResult?>(null) }
  val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
  fun rowOf(slot: HomeSlot): HomeRowUi {
    val c = SeatStore.get(slot.seat, rhId)?.let { byId[it] }
    val d = c?.let { AgentData.digests[it.id] }
    val last = d?.lastImportant?.raw
    // Pre-alpha 417: the time is the last real message's time; status updates never set it
    val ts = last?.ts
    val preview = last?.let { m -> m.text.ifBlank { if (m.attach != null) "Attachment" else "" } }?.let { Cards.oneLine(it, 140) }?.takeIf { it.isNotEmpty() }
    DraftStore.version.value
    HomeSeen.version.value
    val draft = c?.let { DraftStore.homePreview(DraftStore.get(it.remoteHostId, it.id)) }
    val unseen = c != null && HomeSeen.unseen(
      unreadChat = c.chatStats.unreadChat,
      unreadCount = c.chatStats.unreadCount,
      msgs = d?.msgs,
      lastItem = c.chatItems.lastOrNull()?.let { AgentData.toRaw(it) },
      seenId = HomeSeen.seenId(c.remoteHostId, c.id),
      parser = AgentParsers.forAgent(slot.seat, c.chatInfo.chatViewName),
    )
    return HomeRowUi(
      slot = slot,
      name = HomeRows.displayName(slot, HomeLayoutStore.customName(rhId, slot)),
      chatKey = c?.id,
      agentName = c?.chatInfo?.chatViewName,
      lastMessage = preview,
      time = ts?.let { HomeRows.shortAgo(it, now) },
      unseen = unseen,
      draft = draft,
      context = c?.let { cardOf(it).context },
      photo = HomeLayoutStore.photo(rhId, slot),
    )
  }
  val order = HomeLayoutStore.order(rhId)
  val rows = order.map { rowOf(it) }

  HomeScreenContent(
    rows = rows,
    loading = loading,
    stopped = stopped,
    onOpenChat = ::open,
    onSettings = { overlay.value = HomeOverlay.SETTINGS },
    onRowSettings = { screen.value = HomeScreenOverlay.ChatSettings(it) },
    onRowNotes = { screen.value = HomeScreenOverlay.Notes(it) },
    onPickSeat = { picking.value = it.seat },
    onGithub = { runCatching { uriHandler.openUri(UpdateCheck.RELEASES_PAGE) } },
    onCheckUpdates = {
      updateShown.value = true
      checking.value = true
      updateResult.value = null
      scope.launch { updateResult.value = UpdateCheck.check(); checking.value = false }
    },
  )
  if (agentChatOpen != null) AgentChatView(agentChatOpen, seatOf[agentChatOpen]) { AlchemyExperimentAgentNav.openChat.value = null }
  when (overlay.value) {
    HomeOverlay.SETTINGS -> AeSettingsPanel(rhId, allChats, close = { overlay.value = HomeOverlay.NONE }, onOpenSimplex = { overlay.value = HomeOverlay.NONE; AlchemyExperimentNav.showStock.value = true }, onAddChat = { overlay.value = HomeOverlay.ADD_AGENT })
    HomeOverlay.ADD_AGENT -> AddAgentPanel(rhId) { overlay.value = HomeOverlay.NONE }
    HomeOverlay.NONE -> {}
  }
  when (val sc = screen.value) {
    is HomeScreenOverlay.ChatSettings -> {
      val row = rowOf(sc.slot)
      val idx = order.indexOf(sc.slot)
      val chatPicker = remember { mutableStateOf(false) }
      HomeChatSettings(
        row = row,
        canMoveUp = idx > 0,
        canMoveDown = idx < order.size - 1,
        onRename = { HomeLayoutStore.setCustomName(rhId, sc.slot, it) },
        onMove = { delta -> HomeLayoutStore.setOrder(rhId, HomeRows.move(HomeLayoutStore.order(rhId), sc.slot, delta)) },
        onPhotoPicked = { HomeLayoutStore.setPhoto(rhId, sc.slot, it) },
        onPhotoReset = { HomeLayoutStore.setPhoto(rhId, sc.slot, null) },
        onChooseChat = { chatPicker.value = true },
        close = { screen.value = HomeScreenOverlay.None },
      )
      if (chatPicker.value) {
        SeatPicker(sc.slot.seat, agents, seats, onChosen = { seat, key -> SeatStore.set(seat, rhId, key); chatPicker.value = false }, onClose = { chatPicker.value = false })
        BackHandler { chatPicker.value = false }
      }
    }
    is HomeScreenOverlay.Notes -> HomeNotes(
      title = HomeRows.displayName(sc.slot, HomeLayoutStore.customName(rhId, sc.slot)) + " notes",
      initial = HomeLayoutStore.notes(rhId, sc.slot),
      onSave = { HomeLayoutStore.setNotes(rhId, sc.slot, it) },
      close = { screen.value = HomeScreenOverlay.None },
    )
    HomeScreenOverlay.None -> {}
  }
  if (updateShown.value) {
    UpdateResultDialog(updateResult.value, checking.value) { updateShown.value = false }
    BackHandler { updateShown.value = false }
  }
  if (overlay.value != HomeOverlay.NONE) BackHandler { overlay.value = HomeOverlay.NONE }
  picking.value?.let { seat ->
    SeatPicker(seat, agents, seats, onChosen = { st, key -> SeatStore.set(st, rhId, key); picking.value = null }, onClose = { picking.value = null })
  }
  if (picking.value != null) BackHandler { picking.value = null }
  if (appPlatform.isAndroid && ChatModel.chatRunning.value == true) SetNotificationsModeAdditions()
}

enum class HomeOverlay { NONE, SETTINGS, ADD_AGENT }

/** Pre-alpha: home shows only these two seat cards. The other seats stay in the code and in saved settings. */
val PreAlphaSeats: List<Seat> = listOf(Seat.AGENT1, Seat.AGENT3)

/** Bot connections only: home shows direct contacts marked as agents. Groups, requests and friends stay off home. */
fun isAgentChat(chat: Chat, rhId: Long?): Boolean {
  val ci = chat.chatInfo
  return chat.remoteHostId == rhId && ci is ChatInfo.Direct && !ci.chatDeleted && !ci.contactCard && AgentStore.isAgent(rhId, chat.id)
}

/** Pure UI, no app state, so it can be rendered as a preview. */
@Composable
fun AlchemyExperimentHomeContent(
  seats: List<SeatUi>,
  agents: List<AgentUi>,
  loading: Boolean,
  stopped: Boolean,
  onOpenSimplex: () -> Unit,
  onOpenChat: (String) -> Unit,
  onPickSeat: (Seat) -> Unit,
  onReorder: () -> Unit,
  picking: Seat? = null,
  onSeatChosen: (Seat, String?) -> Unit = { _, _ -> },
  onPickerClose: () -> Unit = {},
  pending: List<AgentUi> = emptyList(),
  waiting: Int = 0,
  onSettings: () -> Unit = {},
  onAddAgent: () -> Unit = {},
  onOpenWaiting: () -> Unit = {},
) {
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
  Box(Modifier.fillMaxSize().background(Ae.Bg)) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
      AeHeader(onOpenSimplex, onSettings)
      Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Line))
      if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AlchemyExperimentSpinner(Modifier.size(96.dp)) }
      } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 32.dp)) {
          if (stopped) item { AeNotice("Chat is stopped. Tap [redacted], then open settings to start it.") }
          item { AeSection("AGENTS") }
          items(seats, key = { "seat_" + it.seat.name }) { s ->
            SeatCard(s, onOpen = { s.chatKey?.let(onOpenChat) ?: onPickSeat(s.seat) }, onChange = { onPickSeat(s.seat) })
            Spacer(Modifier.height(10.dp))
          }
          item {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(Modifier.weight(1f)) { AeSection("Chats") }
              if (agents.size > 1) { AeButton("REORDER", onReorder); Spacer(Modifier.width(8.dp)) }
              AeButton("+ ADD CHAT", onAddAgent)
            }
            Spacer(Modifier.height(8.dp))
          }
          if (waiting > 0) {
            item { AeBox(Modifier.padding(bottom = 12.dp), border = Ae.Faint, onClick = onOpenWaiting) {
              Text("$waiting request" + (if (waiting == 1) "" else "s") + " or invite" + (if (waiting == 1) "" else "s") + " waiting in [redacted]. Tap to open.", color = Ae.Dim, fontSize = 14.sp)
            } }
          }
          if (agents.isEmpty() && pending.isEmpty()) {
            item { AeNotice("No agents yet. Tap + ADD AGENT and paste the agent's invite link, or scan its QR code.") }
          }
          items(pending, key = { "pending_" + it.chatKey }) { a ->
            AgentRow(a.copy(name = a.name.ifBlank { "New agent" }), status = "CONNECTING", onClick = onOpenWaiting)
          }
          items(agents, key = { "agent_" + it.chatKey }) { a ->
            AgentRow(a, status = a.card?.let { c -> (if (c.unread > 0) "\${c.unread} NEW  " else "") + (if (c.busy) "BUSY" else "IDLE") }) { onOpenChat(a.chatKey) }
          }
        }
      }
    }
    if (picking != null) SeatPicker(picking, agents, seats, onSeatChosen, onPickerClose)
  }
  }
}

@Composable
private fun AeHeader(onOpenSimplex: () -> Unit, onSettings: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Image(painterResource(MR.images.alchemy_experiment_logo), null, Modifier.size(40.dp).clip(CircleShape))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text("ALCHEMY", color = Ae.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp, maxLines = 1)
      Text("EXPERIMENT", color = Ae.Dim, fontSize = 11.sp, letterSpacing = 4.sp)
    }
    Box(
      Modifier.size(38.dp).clip(RoundedCornerShape(2.dp)).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).clickable(onClick = onSettings),
      contentAlignment = Alignment.Center
    ) {
      Icon(painterResource(MR.images.ic_settings), "Settings", Modifier.size(20.dp), tint = Ae.Text)
    }
    Spacer(Modifier.width(8.dp))
    AeButton("[redacted]", onOpenSimplex)
  }
}

@Composable
internal fun AeSection(title: String) {
  Text(title, Modifier.padding(bottom = 8.dp), color = Ae.Dim, fontSize = 12.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
}

@Composable
internal fun AeButton(label: String, onClick: () -> Unit) {
  Box(
    Modifier.clip(RoundedCornerShape(2.dp)).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 8.dp)
  ) {
    Text(label, color = Ae.Text, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
internal fun AeBox(modifier: Modifier = Modifier, border: Color = Ae.Line, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)).background(Ae.Card).border(1.dp, border, RoundedCornerShape(2.dp))
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(14.dp),
    content = content
  )
}

@Composable
internal fun AeNotice(text: String) {
  AeBox(Modifier.padding(bottom = 12.dp), border = Ae.Faint) { Text(text, color = Ae.Dim, fontSize = 14.sp) }
}

@Composable
private fun SeatCard(s: SeatUi, onOpen: () -> Unit, onChange: () -> Unit) {
  AeBox(onClick = onOpen) {
    val card = s.card
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(s.seat.label, Modifier.weight(1f), color = Ae.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
      if (card != null && card.unread > 0) { Text("${card.unread} NEW", color = Ae.Text, fontSize = 11.sp, fontFamily = AeMono, letterSpacing = 2.sp); Spacer(Modifier.width(10.dp)) }
      Text(if (s.agentName == null) "EMPTY" else if (card?.busy == true) "BUSY" else "IDLE", color = if (card?.busy == true) Ae.Text else Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, letterSpacing = 2.sp)
    }
    Spacer(Modifier.height(6.dp))
    if (s.agentName == null) {
      Text("No agent in this seat. Tap to pick one.", color = Ae.Dim, fontSize = 14.sp)
    } else {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(s.agentName, Modifier.weight(1f), color = Ae.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("CHANGE", Modifier.clickable(onClick = onChange).padding(4.dp), color = Ae.Dim, fontSize = 11.sp, letterSpacing = 2.sp)
      }
      Spacer(Modifier.height(8.dp))
      Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Faint))
      Spacer(Modifier.height(8.dp))
      CardFields(card ?: CardUi())
    }
  }
}

@Composable
private fun AeField(name: String, value: String, bright: Boolean = false) {
  Row(Modifier.padding(vertical = 2.dp)) {
    Text(name, Modifier.width(96.dp), color = Ae.Dim, fontSize = 12.sp, fontFamily = AeMono, letterSpacing = 1.sp)
    Text(value, color = if (bright) Ae.Text else Ae.Dim, fontSize = 12.sp, fontFamily = AeMono, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

/** M7b: a label and a plain progress bar (no numbers). */
@Composable
internal fun AeBarField(name: String, fraction: Float) {
  Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.width(96.dp), color = Ae.Dim, fontSize = 12.sp, fontFamily = AeMono, letterSpacing = 1.sp)
    AeBar(fraction, Modifier.weight(1f))
  }
}

@Composable
internal fun AeBar(fraction: Float, modifier: Modifier = Modifier) {
  Box(modifier.height(6.dp).clip(RoundedCornerShape(1.dp)).background(Ae.Faint)) {
    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Ae.Text))
  }
}

/** M6 card facts. Fields with nothing to show are left out; model and context say where they come from. */
@Composable
private fun CardFields(c: CardUi) {
  AeField("MODEL", listOfNotNull(c.model, c.provider).joinToString(" · ").ifEmpty { "--  (send /new)" }, bright = c.model != null)
  val ctx = c.context
  // M7b: context use as a plain bar instead of the in-use / window / percent numbers
  val used = ctx?.let { Cards.usedFraction(it) }
  if (used != null) AeBarField("CONTEXT", used) else AeField("CONTEXT", "--  (send /context)")
  if (ctx != null) {
    ctx.headroom?.let { AeField("HEADROOM", it) }
    Cards.compress(ctx)?.let { AeField("COMPRESS", it) }
    Cards.compressions(ctx)?.let { AeField("COMPRESSED", it) }
  }
  if (c.working != null) AeField("NOW", c.working, bright = true)
  if (c.lastMessage != null) {
    Spacer(Modifier.height(6.dp))
    Text(c.lastMessage, color = Ae.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
  if (c.lastActive != null) {
    Spacer(Modifier.height(4.dp))
    Text("Last activity " + c.lastActive, color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono)
  }
}

@Composable
internal fun Initial(name: String, size: Dp = 36.dp) {
  Box(Modifier.size(size).clip(CircleShape).border(1.dp, Ae.Line, CircleShape), contentAlignment = Alignment.Center) {
    Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = Ae.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun AgentRow(a: AgentUi, status: String? = null, onClick: () -> Unit) {
  Column {
    Row(
      Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Initial(a.name)
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(a.name, color = Ae.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = a.card?.let { c -> c.working ?: c.lastMessage }
        if (sub != null) Text(sub, color = Ae.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (status != null) { Text(status, color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, letterSpacing = 2.sp); Spacer(Modifier.width(8.dp)) }
      Text(">", color = Ae.Dim, fontSize = 16.sp)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Faint))
  }
}

/** Seat picker, drawn over home (not a stock screen). */
@Composable
private fun SeatPicker(seat: Seat, agents: List<AgentUi>, seats: List<SeatUi>, onChosen: (Seat, String?) -> Unit, onClose: () -> Unit) {
  Box(
    Modifier.fillMaxSize().background(Color(0xE6000000)).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClose)
      .windowInsetsPadding(WindowInsets.systemBars).padding(20.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)).background(Ae.Bg).border(1.dp, Ae.Line, RoundedCornerShape(2.dp))
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
        .padding(16.dp)
    ) {
      Text("PICK " + seat.label, color = Ae.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
      Spacer(Modifier.height(12.dp))
      Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        if (agents.isEmpty()) Text("No agents connected yet.", color = Ae.Dim, fontSize = 14.sp)
        agents.forEach { a ->
          val other = seats.firstOrNull { it.chatKey == a.chatKey && it.seat != seat }
          Row(
            Modifier.fillMaxWidth().clickable { onChosen(seat, a.chatKey) }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Initial(a.name, 32.dp)
            Spacer(Modifier.width(12.dp))
            Text(a.name, Modifier.weight(1f), color = Ae.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (other != null) Text("now " + other.seat.label.lowercase(), color = Ae.Dim, fontSize = 11.sp)
          }
        }
      }
      Spacer(Modifier.height(12.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AeButton("CLEAR SEAT") { onChosen(seat, null) }
        AeButton("CANCEL", onClose)
      }
    }
  }
}
