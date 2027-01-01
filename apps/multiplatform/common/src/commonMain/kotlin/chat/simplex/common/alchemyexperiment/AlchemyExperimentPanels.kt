package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.views.newchat.*
import chat.simplex.common.views.helpers.withBGApi

/** One row of the "Mark as agent" list in settings. */
data class AgentToggleUi(val chatKey: String, val name: String, val isAgent: Boolean)

// ---------- Settings ----------

@Composable
fun AeSettingsPanel(rhId: Long?, allChats: List<Chat>, close: () -> Unit, onOpenSimplex: () -> Unit = {}, onAddChat: () -> Unit = {}) {
  AgentStore.version.value
  val allow = AeSettings.allowFriendChats.value
  val protect = remember { mutableStateOf(appPrefs.privacyProtectScreen.get()) }
  val setProtect = rememberProtectScreenSetter()
  val contacts = allChats.filter { c -> val ci = c.chatInfo; c.remoteHostId == rhId && ci is ChatInfo.Direct && !ci.chatDeleted && !ci.contactCard }
    .map { AgentToggleUi(it.id, it.chatInfo.chatViewName, AgentStore.isAgent(rhId, it.id)) }
  AeSettingsContent(
    allowFriendChats = allow,
    protectScreen = protect.value,
    contacts = ChatOrderStore.sorted(allChats).mapNotNull { c -> contacts.firstOrNull { it.chatKey == c.id } },
    onAllowChange = { AeSettings.setAllowFriendChats(it) },
    onProtectChange = { appPrefs.privacyProtectScreen.set(it); protect.value = it; setProtect(it) },
    saveCameraPhotos = AeSettings.saveCameraPhotos.value,
    onSaveCameraChange = { AeSettings.setSaveCameraPhotos(it) },
    onAgentChange = { key, on -> AgentStore.setAgent(rhId, key, on) },
    close = close,
    onOpenSimplex = onOpenSimplex,
    onAddChat = onAddChat,
  )
}

@Composable
fun AeSettingsContent(
  allowFriendChats: Boolean,
  protectScreen: Boolean,
  contacts: List<AgentToggleUi>,
  onAllowChange: (Boolean) -> Unit,
  onProtectChange: (Boolean) -> Unit,
  onAgentChange: (String, Boolean) -> Unit,
  close: () -> Unit,
  onOpenSimplex: (() -> Unit)? = null,
  onAddChat: (() -> Unit)? = null,
  saveCameraPhotos: Boolean = false,
  onSaveCameraChange: (Boolean) -> Unit = {},
) {
  AePanel("SETTINGS", close) {
    // Pre-alpha 416: the home SIMPLEX and + ADD CHAT buttons moved here, so both stay reachable.
    if (onOpenSimplex != null || onAddChat != null) {
      AeSection("[redacted] AND CHATS")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onAddChat != null) AeButton("+ ADD CHAT", onAddChat)
        if (onOpenSimplex != null) AeButton("[redacted]", onOpenSimplex)
      }
      Text("Add chat connects a new agent. [redacted] opens the original [redacted] screens.", Modifier.padding(top = 8.dp), color = Ae.Dim, fontSize = 13.sp)
      Spacer(Modifier.height(24.dp))
    }
    AeSection("CHATS")
    AeSwitchRow(
      "Allow friend and group chats", allowFriendChats, onAllowChange,
      "Off: only agent connections. Groups, calls, your contact address and contact requests stay hidden here and make no sound or popup. Nothing is deleted or rejected."
    )
    if (allowFriendChats) {
      Text(
        "Warning: friend and group chats, calls and requests are unlocked and will notify you. They live in the [redacted] screens, not on this home.",
        Modifier.padding(top = 8.dp), color = Ae.Text, fontSize = 13.sp
      )
    }
    Spacer(Modifier.height(24.dp))
    AeSection("PRIVACY")
    AeSwitchRow("Protect app screen", protectScreen, onProtectChange, "On: blocks screenshots and hides the app in recent apps. Off by default.")
    Spacer(Modifier.height(12.dp))
    AeSwitchRow("Save camera photos to gallery", saveCameraPhotos, onSaveCameraChange, "Off: a photo taken with CAMERA in an agent chat is sent and not saved to the gallery. On: it is also saved to the gallery after sending. Off by default.")
    Spacer(Modifier.height(24.dp))
    AeSection("MARK AS AGENT")
    Text("Agents show on home. Contacts added with ADD AGENT are marked for you.", color = Ae.Dim, fontSize = 13.sp)
    Spacer(Modifier.height(8.dp))
    if (contacts.isEmpty()) Text("No contacts yet.", color = Ae.Dim, fontSize = 14.sp)
    contacts.forEach { c ->
      Row(Modifier.fillMaxWidth().clickable { onAgentChange(c.chatKey, !c.isAgent) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Initial(c.name, 32.dp)
        Spacer(Modifier.width(12.dp))
        Text(c.name, Modifier.weight(1f), color = Ae.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        AeSwitch(c.isAgent) { onAgentChange(c.chatKey, it) }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Faint))
    }
    Spacer(Modifier.height(24.dp))
    Text("Fonts: DejaVu Serif and DejaVu Sans Mono, Bitstream Vera / DejaVu license.", color = Ae.Faint, fontSize = 11.sp)
  }
}

// ---------- Add agent ----------

@Composable
fun AddAgentPanel(rhId: Long?, close: () -> Unit) {
  val link = remember { mutableStateOf("") }
  val error = remember { mutableStateOf<String?>(null) }
  val scanning = remember { mutableStateOf(false) }
  val clipboard = LocalClipboardManager.current

  fun connect(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty()) { error.value = "Paste or scan the agent's link first."; return false }
    val target = strConnectTarget(t)
    if (target == null) { error.value = "That is not a [redacted] link."; return false }
    if (AeSettings.locked) {
      if (target is ConnectTarget.Link && (target.linkType == SimplexLinkType.group || target.linkType == SimplexLinkType.channel)) {
        error.value = "Group links are off. Turn on \"Allow friend and group chats\" in settings to join groups."; return false
      }
      if (target !is ConnectTarget.Link) { error.value = "Paste the agent's full link (a name can point to a group)."; return false }
    }
    error.value = null
    AgentStore.startWatch(ChatModel.chats.value)
    close()
    withBGApi { planAndConnect(rhId, t, close = null) }
    return true
  }

  AddAgentContent(
    link = link.value,
    error = error.value,
    scanning = scanning.value,
    onLinkChange = { link.value = it; error.value = null },
    onPaste = { clipboard.getText()?.text?.let { link.value = it; error.value = null } },
    onScan = { scanning.value = !scanning.value },
    onConnect = { connect(link.value) },
    close = close,
    canScan = appPlatform.isAndroid,
    scanner = { QRCodeScanner(remember { mutableStateOf(true) }) { text -> link.value = text; scanning.value = false; connect(text) } }
  )
}

@Composable
fun AddAgentContent(
  link: String,
  error: String?,
  scanning: Boolean,
  onLinkChange: (String) -> Unit,
  onPaste: () -> Unit,
  onScan: () -> Unit,
  onConnect: () -> Unit,
  close: () -> Unit,
  canScan: Boolean = true,
  scanner: @Composable () -> Unit = {},
) {
  AePanel("ADD AGENT", close) {
    Text("Paste the agent's invite link, or scan its QR code. The usual [redacted] connect steps follow.", color = Ae.Dim, fontSize = 14.sp)
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).padding(10.dp)) {
      if (link.isEmpty()) Text("[redacted]:/...  or  https://[redacted].chat/...", color = Ae.Faint, fontSize = 13.sp, fontFamily = AeMono)
      BasicTextField(
        link, onLinkChange, Modifier.fillMaxWidth(),
        textStyle = TextStyle(color = Ae.Text, fontSize = 13.sp, fontFamily = AeMono),
        cursorBrush = SolidColor(Ae.Text)
      )
    }
    if (error != null) Text(error, Modifier.padding(top = 8.dp), color = Ae.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      AeButton("PASTE", onPaste)
      if (canScan) AeButton(if (scanning) "STOP SCAN" else "SCAN QR", onScan)
      AeButton("CONNECT", onConnect)
    }
    if (scanning) {
      Spacer(Modifier.height(16.dp))
      Box(Modifier.fillMaxWidth().border(1.dp, Ae.Faint, RoundedCornerShape(2.dp))) { scanner() }
    }
    Spacer(Modifier.height(20.dp))
    Text(
      "Group links are refused while friend and group chats are off.",
      color = Ae.Faint, fontSize = 12.sp
    )
  }
}

// ---------- shared panel parts ----------

/** Full-screen ALCHEMY EXPERIMENT panel drawn over home. */
@Composable
fun AePanel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
    Column(
      Modifier.fillMaxSize().background(Ae.Bg)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .windowInsetsPadding(WindowInsets.systemBars)
    ) {
      Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Ae.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        AeButton("CLOSE", close)
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(Ae.Line))
      Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), content = content)
    }
  }
}

@Composable
fun AeSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
  Box(
    Modifier.size(48.dp, 26.dp).clip(RoundedCornerShape(13.dp)).border(1.dp, Ae.Line, RoundedCornerShape(13.dp))
      .background(if (on) Ae.Text else Ae.Bg).clickable { onChange(!on) }.padding(3.dp),
    contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
  ) {
    Box(Modifier.size(20.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Ae.Bg else Ae.Text))
  }
}

@Composable
fun AeSwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, help: String) {
  Column(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f), color = Ae.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
      Text(if (on) "ON" else "OFF", color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, letterSpacing = 2.sp)
      Spacer(Modifier.width(10.dp))
      AeSwitch(on, onChange)
    }
    Spacer(Modifier.height(4.dp))
    Text(help, color = Ae.Dim, fontSize = 13.sp)
  }
}
