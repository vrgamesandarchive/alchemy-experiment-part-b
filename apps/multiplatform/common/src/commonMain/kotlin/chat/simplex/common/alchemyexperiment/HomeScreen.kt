package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Icon
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.platform.*
import chat.simplex.common.platform.BackHandler
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import kotlinx.coroutines.launch

/** Colours of the redesigned home, taken from the approved mockup. */
object HomeLook {
  val Bg = Color(0xFF0A0A0B)
  val Text = Color(0xFFF2F2F2)
  val Seen = Color(0xFF55555B)
  val SeenName = Color(0xFFB9B9BE)
  val Time = Color(0xFF5C5C62)
  val TimeUnseen = Color(0xFFCFCFD3)
  val Avatar = Color(0xFF17171A)
  val AvatarText = Color(0xFFE8E8EA)
  val IconBg = Color(0xFF151517)
  val Icon = Color(0xFFBDBDC2)
  val Side = Color(0xFF4A4A50)
  val Divider = Color(0xFF1C1C1F)
  val BarBg = Color(0xFF161619)
  val BarFill = Color(0xFF3A3A40)
  val BarText = Color(0xFFC8C8CC)
  val Sub = Color(0xFF6F6F74)
  val Foot = Color(0xFF6A6A70)
}

/** One row on the redesigned home. */
data class HomeRowUi(
  val slot: HomeSlot,
  val name: String,
  val chatKey: String?,
  val agentName: String?,
  val lastMessage: String?,
  val time: String?,
  val unseen: Boolean,
  val context: ContextInfo?,
  val photo: String?,
  /** Pre-alpha 417: "Draft: ..." when the chat has unsent text, shown instead of the last message. */
  val draft: String? = null,
)

/** Screen drawn over home. */
sealed class HomeScreenOverlay {
  object None : HomeScreenOverlay()
  data class ChatSettings(val slot: HomeSlot) : HomeScreenOverlay()
  data class Notes(val slot: HomeSlot) : HomeScreenOverlay()
}

@Composable
fun HomeScreenContent(
  rows: List<HomeRowUi>,
  loading: Boolean,
  stopped: Boolean,
  onOpenChat: (String) -> Unit,
  onSettings: () -> Unit,
  onRowSettings: (HomeSlot) -> Unit,
  onRowNotes: (HomeSlot) -> Unit,
  onPickSeat: (HomeSlot) -> Unit,
  onGithub: () -> Unit,
  onCheckUpdates: () -> Unit,
) {
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
    Column(Modifier.fillMaxSize().background(HomeLook.Bg).windowInsetsPadding(WindowInsets.systemBars)) {
      HomeHeader(onSettings)
      if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AlchemyExperimentSpinner(Modifier.size(96.dp)) }
      } else {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
          if (stopped) Text("Chat is stopped. Open settings to start it.", Modifier.padding(horizontal = 22.dp, vertical = 8.dp), color = HomeLook.Sub, fontSize = 13.sp)
          rows.forEach { r -> HomeRow(r, onOpenChat, onRowSettings, onRowNotes, onPickSeat) }
        }
        Row(
          Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 26.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("GitHub", Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onGithub).padding(horizontal = 6.dp, vertical = 6.dp),
            color = HomeLook.Foot, fontSize = 13.sp, textDecoration = TextDecoration.Underline, letterSpacing = 0.3.sp)
          Text(" · ", color = HomeLook.BarFill, fontSize = 13.sp)
          Text("Check for updates", Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onCheckUpdates).padding(horizontal = 6.dp, vertical = 6.dp),
            color = HomeLook.Foot, fontSize = 13.sp, letterSpacing = 0.3.sp)
        }
      }
    }
  }
}

@Composable
private fun HomeHeader(onSettings: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 18.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Image(painterResource(MR.images.alchemy_experiment_logo), null, Modifier.size(40.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text("ALCHEMY", color = HomeLook.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp, maxLines = 1)
      Text("EXPERIMENT", Modifier.padding(top = 3.dp), color = HomeLook.Sub, fontSize = 9.sp, letterSpacing = 4.sp)
    }
    Box(
      Modifier.size(38.dp).clip(CircleShape).background(HomeLook.IconBg).clickable(onClick = onSettings),
      contentAlignment = Alignment.Center
    ) {
      Icon(painterResource(MR.images.ic_settings), "Settings", Modifier.size(19.dp), tint = HomeLook.Icon)
    }
  }
}

@Composable
private fun HomeRow(
  r: HomeRowUi,
  onOpenChat: (String) -> Unit,
  onRowSettings: (HomeSlot) -> Unit,
  onRowNotes: (HomeSlot) -> Unit,
  onPickSeat: (HomeSlot) -> Unit,
) {
  Box(Modifier.fillMaxWidth()) {
    Row(
      Modifier.fillMaxWidth()
        .clickable { if (r.chatKey != null) onOpenChat(r.chatKey) else onPickSeat(r.slot) }
        .padding(start = 22.dp, end = 14.dp, top = 17.dp, bottom = 17.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      HomeAvatar(r)
      Spacer(Modifier.width(15.dp))
      Column(Modifier.weight(1f)) {
        Text(r.name, color = if (r.unseen) HomeLook.Text else HomeLook.SeenName, fontSize = 16.sp,
          fontWeight = if (r.unseen) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val msg = when {
          r.chatKey == null -> "No chat chosen. Tap to pick one."
          r.draft != null -> r.draft
          r.lastMessage != null -> r.lastMessage
          else -> "No messages yet."
        }
        Text(msg, Modifier.padding(top = 4.dp), color = if (r.draft == null && r.unseen && r.chatKey != null) Color(0xFFF5F5F5) else HomeLook.Seen,
          fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        HomeContextBar(r.context)
      }
      Spacer(Modifier.width(10.dp))
      Text(r.time ?: "", color = if (r.unseen) HomeLook.TimeUnseen else HomeLook.Time, fontSize = 12.sp, maxLines = 1)
      Spacer(Modifier.width(4.dp))
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(32.dp).clip(CircleShape).clickable { onRowSettings(r.slot) }, contentAlignment = Alignment.Center) {
          Icon(painterResource(MR.images.ic_settings), r.name + " settings", Modifier.size(16.dp), tint = HomeLook.Side)
        }
        Spacer(Modifier.height(2.dp))
        Box(Modifier.size(32.dp).clip(CircleShape).clickable { onRowNotes(r.slot) }, contentAlignment = Alignment.Center) {
          Icon(painterResource(MR.images.ic_edit_note), r.name + " notes", Modifier.size(18.dp), tint = HomeLook.Side)
        }
      }
    }
    Box(Modifier.align(Alignment.BottomStart).padding(start = 83.dp, end = 22.dp).fillMaxWidth().height(1.dp).background(HomeLook.Divider))
  }
}

@Composable
private fun HomeAvatar(r: HomeRowUi) {
  val bmp: ImageBitmap? = remember(r.photo) { r.photo?.let { runCatching { base64ToBitmap(it) }.getOrNull() } }
  Box(Modifier.size(46.dp).clip(CircleShape).background(HomeLook.Avatar), contentAlignment = Alignment.Center) {
    if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Text(r.slot.letter, color = HomeLook.AvatarText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
  }
}

/** Thin context bar like the chat screen's, with the "X left" label inside. */
@Composable
fun HomeContextBar(ctx: ContextInfo?) {
  val label = ContextBarText.label(ctx)
  val frac = ctx?.let { ContextBarText.fraction(it) }
  Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(2.dp)).background(HomeLook.BarBg), contentAlignment = Alignment.Center) {
    if (frac != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(HomeLook.BarFill))
    Text(label, color = HomeLook.BarText, fontSize = 9.5.sp, letterSpacing = 0.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

// ---------------- chat settings (row gear) ----------------

@Composable
fun HomeChatSettings(
  row: HomeRowUi,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onRename: (String) -> Unit,
  onMove: (Int) -> Unit,
  onPhotoPicked: (String) -> Unit,
  onPhotoReset: () -> Unit,
  onChooseChat: () -> Unit,
  close: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val name = remember(row.slot) { mutableStateOf(row.name) }
  val picker = rememberFileChooserLauncher(true) { uri ->
    if (uri != null) {
      val data = runCatching { resizeImageFileUri(uri, 60_000) }.getOrNull()
      if (!data.isNullOrEmpty()) onPhotoPicked(data)
    }
  }
  HomePanel(row.name + " settings", close) {
    HomeAvatarBig(row)
    Spacer(Modifier.height(20.dp))
    HomeLabel("NAME")
    Box(Modifier.fillMaxWidth().border(1.dp, HomeLook.BarFill, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 12.dp)) {
      BasicTextField(
        name.value, { name.value = it.take(40); onRename(name.value) }, Modifier.fillMaxWidth(),
        textStyle = TextStyle(color = HomeLook.Text, fontSize = 16.sp, fontFamily = AeSerif), singleLine = true,
        cursorBrush = SolidColor(HomeLook.Text)
      )
    }
    Text("Leave empty to use " + row.slot.defaultName + ".", Modifier.padding(top = 6.dp), color = HomeLook.Sub, fontSize = 12.sp)
    Spacer(Modifier.height(22.dp))
    HomeLabel("POSITION")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      HomePill("Move up", enabled = canMoveUp) { onMove(-1) }
      HomePill("Move down", enabled = canMoveDown) { onMove(1) }
    }
    Spacer(Modifier.height(22.dp))
    HomeLabel("PHOTO")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      HomePill("Choose photo") { scope.launch { picker.launch("image/*") } }
      if (row.photo != null) HomePill("Use letter") { onPhotoReset() }
    }
    Spacer(Modifier.height(22.dp))
    HomeLabel("CHAT")
    Text(row.agentName ?: "No chat chosen yet.", color = if (row.agentName != null) HomeLook.Text else HomeLook.Sub, fontSize = 15.sp)
    Spacer(Modifier.height(8.dp))
    HomePill(if (row.chatKey == null) "Choose chat" else "Change chat", onClick = onChooseChat)
  }
}

@Composable
private fun HomeAvatarBig(row: HomeRowUi) {
  val bmp: ImageBitmap? = remember(row.photo) { row.photo?.let { runCatching { base64ToBitmap(it) }.getOrNull() } }
  Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Box(Modifier.size(84.dp).clip(CircleShape).background(HomeLook.Avatar), contentAlignment = Alignment.Center) {
      if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      else Text(row.slot.letter, color = HomeLook.AvatarText, fontSize = 32.sp, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun HomeLabel(text: String) {
  Text(text, Modifier.padding(bottom = 8.dp), color = HomeLook.Sub, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun HomePill(label: String, enabled: Boolean = true, onClick: () -> Unit) {
  Box(
    Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, if (enabled) Color(0xFF2A2A2E) else HomeLook.Divider, RoundedCornerShape(18.dp))
      .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 8.dp)
  ) {
    Text(label, color = if (enabled) Color(0xFFD6D6DA) else HomeLook.Side, fontSize = 13.sp)
  }
}

/** Full-screen panel with a back arrow, drawn over home. */
@Composable
fun HomePanel(title: String, close: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
    Column(
      Modifier.fillMaxSize().background(HomeLook.Bg)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .windowInsetsPadding(WindowInsets.systemBars).imePadding()
    ) {
      Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 16.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = close), contentAlignment = Alignment.Center) {
          Icon(painterResource(MR.images.ic_arrow_back_ios_new), "Back", Modifier.size(22.dp), tint = HomeLook.Icon)
        }
        Spacer(Modifier.width(6.dp))
        Text(title, Modifier.weight(1f), color = HomeLook.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(HomeLook.Divider))
      Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), content = content)
    }
  }
  BackHandler(onBack = close)
}

// ---------------- notes (row notepad) ----------------

/** Undo history for one notes box. Pure, so it can be tested. */
class NotesHistory(initial: String) {
  private val undo = ArrayDeque<String>()
  var saved: String = initial
    private set
  val canUndo: Boolean get() = undo.isNotEmpty()

  /** Records a new text. Returns true when it changed. */
  fun edit(text: String): Boolean {
    if (text == saved) return false
    undo.addLast(saved)
    if (undo.size > 200) undo.removeFirst()
    saved = text
    return true
  }

  fun undo(): String? {
    val prev = undo.removeLastOrNull() ?: return null
    saved = prev
    return prev
  }
}

@Composable
fun HomeNotes(title: String, initial: String, onSave: (String) -> Unit, close: () -> Unit) {
  val history = remember { NotesHistory(initial) }
  val text = remember { mutableStateOf(initial) }
  val canUndo = remember { mutableStateOf(false) }
  val savedShown = remember { mutableStateOf(initial.isNotEmpty()) }
  ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
    Column(
      Modifier.fillMaxSize().background(HomeLook.Bg)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
        .windowInsetsPadding(WindowInsets.systemBars).imePadding()
    ) {
      Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 16.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = close), contentAlignment = Alignment.Center) {
          Icon(painterResource(MR.images.ic_arrow_back_ios_new), "Back", Modifier.size(22.dp), tint = HomeLook.Icon)
        }
        Spacer(Modifier.width(6.dp))
        Text(title, Modifier.weight(1f), color = HomeLook.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (savedShown.value) { Text("Saved", color = HomeLook.Time, fontSize = 12.sp); Spacer(Modifier.width(12.dp)) }
        Row(
          Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, Color(0xFF2A2A2E), RoundedCornerShape(18.dp))
            .clickable(enabled = canUndo.value) {
              history.undo()?.let { text.value = it; onSave(it); canUndo.value = history.canUndo }
            }.padding(horizontal = 13.dp, vertical = 7.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(painterResource(MR.images.ic_history), null, Modifier.size(15.dp), tint = if (canUndo.value) Color(0xFFD6D6DA) else HomeLook.Side)
          Spacer(Modifier.width(6.dp))
          Text("Undo", color = if (canUndo.value) Color(0xFFD6D6DA) else HomeLook.Side, fontSize = 13.sp)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(HomeLook.Divider))
      Box(Modifier.fillMaxSize().padding(22.dp)) {
        if (text.value.isEmpty()) Text("Write notes here.", color = HomeLook.Side, fontSize = 16.sp)
        BasicTextField(
          text.value,
          { v ->
            text.value = v
            if (history.edit(v)) { onSave(v); savedShown.value = true }
            canUndo.value = history.canUndo
          },
          Modifier.fillMaxSize(),
          textStyle = TextStyle(color = Color(0xFFE6E6E8), fontSize = 16.sp, lineHeight = 26.sp, fontFamily = AeSerif),
          cursorBrush = SolidColor(HomeLook.Text)
        )
      }
    }
  }
  BackHandler(onBack = close)
}

// ---------------- update check result ----------------

@Composable
fun UpdateResultDialog(result: UpdateResult?, checking: Boolean, close: () -> Unit) {
  val uri = LocalUriHandler.current
  Box(
    Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
      .windowInsetsPadding(WindowInsets.systemBars).padding(28.dp),
    contentAlignment = Alignment.Center
  ) {
    ProvideTextStyle(TextStyle(fontFamily = AeSerif)) {
      Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF121214)).border(1.dp, Color(0xFF2A2A2E), RoundedCornerShape(14.dp))
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
          .padding(20.dp)
      ) {
        Text("Updates", color = HomeLook.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        val msg = when {
          checking -> "Checking…"
          result is UpdateResult.UpToDate -> "You're up to date."
          result is UpdateResult.Newer -> "A newer version is available."
          result is UpdateResult.Failed -> result.reason
          else -> ""
        }
        Text(msg, color = Color(0xFFC8C8CC), fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          if (result is UpdateResult.Newer && !checking) HomePill("Download") { runCatching { uri.openUri(result.apkUrl ?: result.pageUrl) } }
          if (result is UpdateResult.Failed && !checking) HomePill("Open releases") { runCatching { uri.openUri(UpdateCheck.RELEASES_PAGE) } }
          HomePill("Close", onClick = close)
        }
      }
    }
  }
}
