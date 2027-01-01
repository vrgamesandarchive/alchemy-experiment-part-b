package chat.simplex.common.alchemyexperiment

import chat.simplex.common.model.*
import kotlinx.datetime.Clock
import java.io.File
import kotlin.test.*

/** M9: built-in modelSwitch list, /approve button, voice media and the save menu, context bar text, modelSwitch names on the cards. */
class M9Test {
  private val t0 = 1_700_000_000_000L

  // 1. modelSwitch pop-up: built-in list, nothing parsed
  @Test fun modelSwitchListIsBuiltIn() = assertEquals(listOf("qwen4-1", "qwen4-3", "inkling"), AeModelSwitch.MODELS)
  // Pre-alpha 417: the fixed allowlist is gone; any saved command can be sent. Only status-type commands skip the confirm.
  @Test fun modelSwitchStatusCommandsSkipConfirm() {
    assertTrue(ModelSwitchCommands.isStatusCommand("hswap status"))
    assertTrue(ModelSwitchCommands.isStatusCommand("hswap model"))
    assertFalse(ModelSwitchCommands.isStatusCommand("hswap qwen4-2"))
    assertFalse(ModelSwitchCommands.isStatusCommand("hswap glim1"))
  }
  @Test fun modelSwitchCommandText() {
    assertEquals("hswap status", AeModelSwitch.command("status"))
    assertEquals("hswap qwen4-3", AeModelSwitch.command("qwen4-3"))
  }
  @Test fun modelSwitchCommandsStayCommands() {
    // a sent "hswap <name>" is still a command message (same as in M8)
    assertEquals(MsgKind.COMMAND, AgentParsers.forSeat(Seat.AGENT1).classify(AeModelSwitch.command("inkling"), sent = true))
  }

  // 2. /approve button replaces /context
  private val viewSrc: String by lazy {
    val rel = "src/commonMain/kotlin/chat/simplex/common/alchemyexperiment/AgentChatView.kt"
    listOf(File(rel), File("common/" + rel), File("apps/multiplatform/common/" + rel)).first { it.exists() }.readText()
  }
  // M11: /approve asks first, using the same confirm bar as /new and /stop
  @Test fun approveButtonAsksFirst() {
    assertTrue(viewSrc.contains("AeButton(\"/approve\") { confirm.value = \"approve\" }"))
    assertFalse(viewSrc.contains("AeButton(\"/approve\") { onCommand(\"/approve\") }"))
    assertTrue(viewSrc.contains("\"Approve the agent's pending request?\""))
    assertTrue(viewSrc.contains("AeButton(\"SEND /\$c\") { confirm.value = null; onCommand(\"/\$c\") }"))
  }
  @Test fun approveCancelSendsNothing() {
    // CANCEL only closes the bar: no send call inside it
    assertTrue(viewSrc.contains("AeButton(\"CANCEL\") { confirm.value = null }"))
    assertFalse(viewSrc.contains("AeButton(\"CANCEL\") { confirm.value = null; onCommand"))
  }
  // M9b: no model name line above the context bar in the chat
  @Test fun noModelLineAboveBar() {
    assertFalse(viewSrc.contains("card.model"))
    assertFalse(viewSrc.contains("fill in the model"))
    assertTrue(viewSrc.contains("AeContextBar(card.context)"))
  }
  @Test fun noContextButton() = assertFalse(viewSrc.contains("AeButton(\"/context\")"))
  @Test fun autoContextStillHidden() {
    // the hidden /context traffic still feeds the cards and stays out of the chat rows
    val p = AgentParsers.forSeat(Seat.AGENT1)
    val msgs = listOf(
      RawMsg(1, true, "/context", t0), RawMsg(2, false, "📊 Context\nModel: qwen4-1\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens", t0 + 2000),
      RawMsg(3, true, "/approve", t0 + 5000),
    )
    val d = Digest.build(msgs, p, t0 + 60_000)
    assertEquals(listOf(3L), Digest.rows(d.msgs).map { (it as ChatRow.Msg).m.id })
    assertEquals("183,800 tokens", d.context?.headroom)
  }

  // 3. media: voice, save menu
  private fun item(id: Long, mc: MsgContent, file: CIFile?): ChatItem {
    val base = ChatItem.getSampleData(id, CIDirection.DirectRcv(), Clock.System.now(), mc.text, CIStatus.RcvRead(), file = file)
    return base.copy(content = CIContent.RcvMsgContent(msgContent = mc))
  }
  private fun cf(id: Long, name: String, st: CIFileStatus = CIFileStatus.RcvComplete) = CIFile(id, name, 1000, null, st, FileProtocol.XFTP)
  @Test fun attachKinds() {
    assertEquals(AttachKind.IMAGE, AgentData.attachKind(item(1, MsgContent.MCImage("", ""), cf(1, "a.png"))))
    assertEquals(AttachKind.VIDEO, AgentData.attachKind(item(2, MsgContent.MCVideo("", "", 5), cf(2, "a.mp4"))))
    assertEquals(AttachKind.FILE, AgentData.attachKind(item(3, MsgContent.MCFile(""), cf(3, "a.txt"))))
    assertEquals(AttachKind.VOICE, AgentData.attachKind(item(4, MsgContent.MCVoice("", 12), cf(4, "a.m4a"))))
    assertNull(AgentData.attachKind(item(5, MsgContent.MCText("hi"), null)))
    assertNull(AgentData.attachKind(item(6, MsgContent.MCVoice("", 12), null)))
  }
  @Test fun voiceShowsItselfNoPlaceholder() {
    val raw = AgentData.toRaw(item(4, MsgContent.MCVoice("", 12), cf(4, "a.m4a")))
    assertEquals(AttachKind.VOICE, raw?.attach)
    assertEquals("", raw?.text)
  }
  @Test fun mediaItemsAreNeverHidden() {
    val msgs = listOf(
      RawMsg(1, false, "", t0, attach = AttachKind.IMAGE), RawMsg(2, false, "", t0 + 1000, attach = AttachKind.VIDEO),
      RawMsg(3, false, "", t0 + 2000, attach = AttachKind.FILE), RawMsg(4, false, "", t0 + 3000, attach = AttachKind.VOICE),
    )
    assertEquals(listOf(1L, 2L, 3L, 4L), Digest.rows(Digest.build(msgs, AgentParsers.forSeat(Seat.AGENT1), t0 + 9000).msgs).map { (it as ChatRow.Msg).m.id })
  }
  @Test fun longPressMenuActions() {
    assertEquals(MediaAction.SAVE, AeMedia.action(loaded = true, canDownload = false))
    assertEquals(MediaAction.SAVE, AeMedia.action(loaded = true, canDownload = true))
    assertEquals(MediaAction.DOWNLOAD, AeMedia.action(loaded = false, canDownload = true))
    assertEquals(MediaAction.NONE, AeMedia.action(loaded = false, canDownload = false))
  }

  // 4. context bar text
  private fun ctx(window: String? = null, inUse: String? = null, percent: String? = null, headroom: String? = null) =
    ContextInfo(window = window, inUse = inUse, percent = percent, headroom = headroom)
  @Test fun barHeadroomFromLine() {
    assertEquals("184k left", ContextBarText.label(ctx(headroom = "183,800 tokens")))
    assertEquals("212k left", ContextBarText.label(ctx(headroom = "212k tokens")))
    assertEquals("8.4k left", ContextBarText.label(ctx(headroom = "8,400 tokens")))
    assertEquals("1.2M left", ContextBarText.label(ctx(headroom = "1,200,000 tokens")))
    assertEquals("950 left", ContextBarText.label(ctx(headroom = "950 tokens")))
  }
  @Test fun barHeadroomDerived() {
    assertEquals("184k left", ContextBarText.label(ctx(window = "225K tokens", inUse = "41,200 tokens (18%)")))
    // a percent alone is not a token count
    assertEquals("82% left", ContextBarText.label(ctx(inUse = "18%", percent = "18%")))
    assertEquals("81% left", ContextBarText.label(ctx(headroom = "81%")))
  }
  @Test fun barPlaceholderWithoutData() {
    assertEquals(ContextBarText.PLACEHOLDER, ContextBarText.label(null))
    assertEquals(ContextBarText.PLACEHOLDER, ContextBarText.label(ContextInfo()))
    assertEquals(ContextBarText.PLACEHOLDER, ContextBarText.label(ContextInfo(compressions = "2")))
  }
  @Test fun barFraction() {
    assertEquals(0.18f, ContextBarText.fraction(ctx(window = "225K tokens", inUse = "41,200 tokens", percent = "18%"))!!, 0.001f)
    assertEquals(0.18f, ContextBarText.fraction(ctx(window = "225K tokens", headroom = "184,500 tokens"))!!, 0.01f)
    assertEquals(0.19f, ContextBarText.fraction(ctx(headroom = "81%"))!!, 0.001f)
    assertNull(ContextBarText.fraction(ContextInfo()))
  }
  @Test fun barSizeIsConstant() = assertEquals(24f, AeContextBarHeight.value)

  // 5. modelSwitch names on the cards
  @Test fun displayNameMatches() {
    assertEquals("qwen4-1", AeModelSwitch.displayName("qwen4-1"))
    assertEquals("qwen4-3", AeModelSwitch.displayName("Qwen4-Strata-3"))
    assertEquals("qwen4-3", AeModelSwitch.displayName("custom/qwen4-3-q3"))
    assertEquals("inkling", AeModelSwitch.displayName("kintsugi-inkling"))
    assertEquals("inkling", AeModelSwitch.displayName("agent-inkling"))
  }
  @Test fun displayNameFallsBack() {
    assertEquals("coder", AeModelSwitch.displayName("coder"))
    assertEquals("qwen4-13", AeModelSwitch.displayName("qwen4-13"))
    assertEquals("xqwen4-1", AeModelSwitch.displayName("xqwen4-1"))
    assertEquals("Qwen4-35B-A3B-ngram-Q8_0.gguf", AeModelSwitch.displayName("Qwen4-35B-A3B-ngram-Q8_0.gguf"))
    assertNull(AeModelSwitch.displayName(null))
  }
  @Test fun cardShowsModelSwitchName() {
    val p = AgentParsers.forSeat(Seat.AGENT1)
    val newReply = "✨ Session reset! Starting fresh.\n\n◆ Model: `qwen4-strata-3`\n◆ Provider: custom\n◆ Context: 225K tokens (config)"
    val d = Digest.build(listOf(RawMsg(1, true, "/new", t0), RawMsg(2, false, newReply, t0 + 1000)), p, t0 + 5000)
    assertEquals("qwen4-3", Cards.build(d, null, 0, t0 + 6000).model)
    val c = Digest.build(listOf(RawMsg(1, true, "/new", t0), RawMsg(2, false, newReply.replace("qwen4-strata-3", "coder"), t0 + 1000)), p, t0 + 5000)
    assertEquals("coder", Cards.build(c, null, 0, t0 + 6000).model)
    assertNull(Cards.build(null, null, 0, t0).model)
  }
}
