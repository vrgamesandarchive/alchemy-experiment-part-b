package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.SimpleXTheme
import chat.simplex.common.views.chat.item.CIFileView
import chat.simplex.common.views.chat.item.CIImageView
import chat.simplex.common.views.chat.item.CIVideoView
import chat.simplex.common.views.chat.item.CIVoiceView
import chat.simplex.common.views.chat.item.ItemAction
import chat.simplex.common.views.chat.item.SaveContentItemAction
import chat.simplex.common.views.chat.item.fileSizeValid
import chat.simplex.common.views.chat.item.rememberSaveFileLauncher
import chat.simplex.common.views.helpers.DefaultDropdownMenu
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import chat.simplex.common.views.chat.providerForGallery
import chat.simplex.common.views.helpers.withBGApi

/** M9: what a long-press on a media item offers. Pure, unit-tested. */
enum class MediaAction { SAVE, DOWNLOAD, NONE }

object AeMedia {
  /** Save once the file is on the phone; Download while it still has to be fetched; nothing otherwise (in progress, failed). */
  fun action(loaded: Boolean, canDownload: Boolean): MediaAction = when {
    loaded -> MediaAction.SAVE
    canDownload -> MediaAction.DOWNLOAD
    else -> MediaAction.NONE
  }
}

/**
 * M8: an image, video or file inside an ALCHEMY EXPERIMENT chat bubble, drawn with the stock SimpleX views,
 * so tap opens the stock gallery, the stock download button works, and files open or save like in SimpleX.
 * M9: voice messages too, and a long-press on any of them opens a menu with Save (the stock save, to the phone).
 * [menuOpen] and [forceAction] are for previews only.
 */
@Composable
fun AeAttachment(ci: ChatItem, all: List<ChatItem>, rhId: Long?, menuOpen: Boolean = false, forceAction: MediaAction? = null) {
  val showMenu = remember { mutableStateOf(menuOpen) }
  val receive: (Long) -> Unit = { fileId ->
    withBGApi { ChatModel.currentUser.value?.let { u -> ChatModel.controller.receiveFile(rhId, u, fileId) } }
  }
  // the stock file name takes the theme's text colour, which can be dark on the black ALCHEMY EXPERIMENT bubble; force the light ALCHEMY EXPERIMENT text colour
  SimpleXTheme {
   CompositionLocalProvider(androidx.compose.material.LocalContentColor provides Ae.Text) {
    Box(Modifier.padding(vertical = 4.dp)) {
      when (val mc = ci.content.msgContent) {
        is MsgContent.MCImage -> CIImageView(mc.image, ci.file, { providerForGallery(all, ci.id) {} }, showMenu, false, receive)
        is MsgContent.MCVideo -> CIVideoView(mc.image, mc.duration, ci.file, { providerForGallery(all, ci.id) {} }, showMenu, false, receive)
        is MsgContent.MCFile -> CIFileView(ci.file, ci.meta, null, false, false, showMenu, false, 0.dp, receive)
        is MsgContent.MCVoice -> CIVoiceView(mc.duration, ci.file, ci.meta.itemEdited, ci.chatDir.sent, false, ci, null, false, false, longClick = { showMenu.value = true }, receiveFile = receive)
        else -> {}
      }
      AeMediaMenu(ci, showMenu, receive, forceAction)
    }
   }
  }
}

/** M9: the long-press menu of a media item: Save (stock save to the phone), or Download if it is not on the phone yet. */
@Composable
private fun AeMediaMenu(ci: ChatItem, showMenu: MutableState<Boolean>, receive: (Long) -> Unit, forceAction: MediaAction? = null) {
  val saveFileLauncher = rememberSaveFileLauncher(ciFile = ci.file)
  val file = ci.file
  val action = forceAction ?: AeMedia.action(
    loaded = file != null && getLoadedFilePath(file) != null,
    canDownload = file != null && file.fileStatus is CIFileStatus.RcvInvitation && fileSizeValid(file)
  )
  DefaultDropdownMenu(showMenu) { AeMediaMenuItems(ci, action, showMenu, saveFileLauncher, receive) }
}

/** M9: the rows of the long-press menu (also drawn inline by the preview test, because the pop-up window does not render in a test scene). */
@Composable
internal fun AeMediaMenuItems(ci: ChatItem, action: MediaAction, showMenu: MutableState<Boolean>, saveFileLauncher: FileChooserLauncher, receive: (Long) -> Unit) {
  val file = ci.file
  when (action) {
    MediaAction.SAVE -> SaveContentItemAction(ci, saveFileLauncher, showMenu)
    MediaAction.DOWNLOAD -> ItemAction(stringResource(MR.strings.download_file), painterResource(MR.images.ic_arrow_downward), onClick = {
      file?.let { receive(it.fileId) }
      showMenu.value = false
    })
    MediaAction.NONE -> ItemAction("Not on the phone yet", Ae.Dim, onClick = { showMenu.value = false })
  }
}

/** M8: the "+" menu: PHOTO or FILE (the phone own pickers).  */
@Composable
fun AeAttachMenu(onPhoto: () -> Unit, onFile: () -> Unit, onClose: () -> Unit, onCamera: (() -> Unit)? = null) {
  AeOverlay(onClose) {
    Text("+ ATTACH", color = Ae.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (onCamera != null) AeButton("CAMERA", onCamera)
      AeButton("PHOTO", onPhoto)
      AeButton("FILE", onFile)
      AeButton("CANCEL", onClose)
    }
  }
}

/** M8: the picked attachment shown above the input. The typed text is sent with it as the caption. */
@Composable
fun AePendingPreview(p: AePending, onRemove: () -> Unit) {
  Column {
  // Pre-alpha 420: a camera photo gets a large review with draw tools (pen, colors, undo, clear)
  if (p.fromCamera && p.kind == PendingKind.IMAGE) AeCameraReview(p)
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(2.dp)).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).padding(8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    val bmp = remember(p.preview) { p.preview?.takeIf { it.isNotEmpty() }?.let { runCatching { base64ToBitmap(it) }.getOrNull() } }
    if (bmp != null) {
      Image(bmp, null, Modifier.size(56.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black), contentScale = ContentScale.Crop)
    } else {
      Box(Modifier.size(56.dp).border(1.dp, Ae.Faint, RoundedCornerShape(2.dp)), contentAlignment = Alignment.Center) {
        Text(if (p.kind == PendingKind.VIDEO) "VIDEO" else "FILE", color = Ae.Dim, fontSize = 10.sp, fontFamily = AeMono)
      }
    }
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)) {
      Text(p.name ?: "Attachment", color = Ae.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text("Type a message to send it as the caption.", color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono)
    }
    AeButton("REMOVE", onRemove)
  }
  // Pre-alpha 420: camera capture review, before sending. Checked: also save this capture to the gallery.
  if (p.fromCamera && p.kind == PendingKind.IMAGE) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 12.dp).clickable { AeSettings.setSaveLocally(!AeSettings.saveLocally.value) },
      verticalAlignment = Alignment.CenterVertically
    ) {
      androidx.compose.material.Checkbox(
        checked = AeSettings.saveLocally.value,
        onCheckedChange = { AeSettings.setSaveLocally(it) },
        colors = androidx.compose.material.CheckboxDefaults.colors(checkedColor = Ae.Text, uncheckedColor = Ae.Dim, checkmarkColor = Ae.Bg)
      )
      Text("Save locally", color = Ae.Text, fontSize = 13.sp)
    }
  }
  }
}

/** A centred panel drawn over the ALCHEMY EXPERIMENT screen. Tapping outside closes it. */
@Composable
fun AeOverlay(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val none = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
  Box(
    Modifier.fillMaxSize().background(Color(0xE6000000)).clickable(interactionSource = none, indication = null, onClick = onClose)
      .windowInsetsPadding(WindowInsets.systemBars).imePadding().padding(20.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)).background(Ae.Bg).border(1.dp, Ae.Line, RoundedCornerShape(2.dp))
        .clickable(interactionSource = none, indication = null) {}
        .padding(16.dp),
      content = content
    )
  }
}
