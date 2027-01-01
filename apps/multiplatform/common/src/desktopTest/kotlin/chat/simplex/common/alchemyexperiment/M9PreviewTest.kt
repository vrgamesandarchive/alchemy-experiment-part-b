package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.sp
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.SimpleXTheme
import chat.simplex.common.views.chat.item.rememberSaveFileLauncher
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.*
import kotlinx.datetime.Clock
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** M9 previews, sample data only. */
class M9PreviewTest {
  private fun shot(name: String, content: @Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }
  private val now = System.currentTimeMillis()
  private val m = 60_000L
  private val card = CardUi(model = "qwen4-3", provider = "custom", contextSize = "225K tokens (config)",
    context = ContextInfo(window = "225K tokens", inUse = "13,000 tokens", percent = "6%", headroom = "212K tokens", compressAt = "85%"),
    lastMessage = "Here is the screenshot.", lastActive = "just now")
  private val img = "data:image/png;base64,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"

  private fun item(id: Long, mc: MsgContent, file: CIFile?): ChatItem {
    val base = ChatItem.getSampleData(id, CIDirection.DirectRcv(), Clock.System.now(), mc.text, CIStatus.RcvRead(), file = file)
    return base.copy(content = CIContent.RcvMsgContent(msgContent = mc))
  }
  private fun cf(id: Long, name: String, size: Long, st: CIFileStatus = CIFileStatus.RcvComplete) = CIFile(id, name, size, null, st, FileProtocol.XFTP)

  private val msgs = listOf(
    RawMsg(1, true, "Send me the screenshot, the log and a voice summary.", now - 9 * m, receipt = Receipt.DELIVERED),
    RawMsg(2, false, "Here is the screenshot.", now - 8 * m, attach = AttachKind.IMAGE),
    RawMsg(3, false, "", now - 7 * m, attach = AttachKind.FILE),
    RawMsg(4, false, "", now - 6 * m, attach = AttachKind.VOICE),
    RawMsg(5, true, "/approve", now - 2 * m, receipt = Receipt.DELIVERED),
    RawMsg(6, false, "Approved. Continuing.", now - 1 * m),
  )
  private val atts by lazy {
    mapOf(
      2L to item(2, MsgContent.MCImage("Here is the screenshot.", img), cf(2, "screenshot.png", 48_000)),
      3L to item(3, MsgContent.MCFile(""), cf(3, "build-log.txt", 12_400, CIFileStatus.RcvInvitation)),
      4L to item(4, MsgContent.MCVoice("", 12), cf(4, "voice.m4a", 9_000)),
    )
  }

  private fun chat(name: String, card: CardUi, modelSwitch: Boolean = false, confirm: String? = null) = shot(name) {
    AgentChatContent("agent", "AGENT 1", card, Digest.rows(Digest.build(msgs, AgentParsers.forSeat(Seat.AGENT1), now).msgs), true,
      "", {}, false, null, null, {}, {}, {}, {}, autoContext = true, attachments = atts, modelSwitchMenu = modelSwitch, modelSwitchConfirm = confirm)
  }
  @Test fun modelSwitchPopup() = chat("m9-model-switch-popup.png", card, modelSwitch = true)
  @Test fun modelSwitchConfirm() = chat("m9-model-switch-confirm.png", card, modelSwitch = true, confirm = "qwen4-3")
  @Test fun chatContextBarApprove() = chat("m9-chat-context-bar-approve.png", card)
  @Test fun chatContextBarEmpty() = chat("m9-chat-context-bar-empty.png", CardUi(lastActive = "just now"))
  @Test fun chatContextBarFull() = chat("m9-chat-context-bar-nearly-full.png", card.copy(model = "inkling", context = ContextInfo(window = "225K tokens", inUse = "200,000 tokens", percent = "89%", headroom = "25K tokens")))

  private fun saveMenu(name: String, action: MediaAction) = shot(name) {
    val ci = item(2, MsgContent.MCImage("Here is the screenshot.", img), cf(2, "screenshot.png", 48_000))
    val open = remember { mutableStateOf(true) }
    SimpleXTheme {
      Box(Modifier.fillMaxSize().background(Ae.Bg).padding(24.dp)) {
        Column(Modifier.padding(top = 60.dp)) {
          Text("Long-press on a received image opens this menu:", color = Ae.Dim, fontSize = 12.sp)
          Spacer(Modifier.height(10.dp))
          AeAttachment(ci, emptyList(), null)
          Spacer(Modifier.height(8.dp))
          Column(Modifier.width(260.dp).background(MaterialTheme.colors.surface).padding(vertical = 4.dp)) {
            AeMediaMenuItems(ci, action, open, rememberSaveFileLauncher(ciFile = ci.file), {})
          }
        }
      }
    }
  }
  @Test fun saveMenuImage() = saveMenu("m9-long-press-save-menu.png", MediaAction.SAVE)
  @Test fun downloadMenu() = saveMenu("m9-long-press-download-menu.png", MediaAction.DOWNLOAD)
}
