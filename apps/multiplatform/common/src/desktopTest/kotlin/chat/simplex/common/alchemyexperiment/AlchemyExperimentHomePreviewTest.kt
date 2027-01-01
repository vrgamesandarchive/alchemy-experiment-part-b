package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * ALCHEMY EXPERIMENT: renders the home screen to PNG files (Pixel 8 size) with sample data.
 * Runs only when ALCHEMYEXPERIMENT_PREVIEW_OUT is set to an output folder.
 */
class AlchemyExperimentHomePreviewTest {
  private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }

  private fun render(name: String, picking: Seat? = null, empty: Boolean = false) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val agents = if (empty) emptyList() else listOf(AgentUi("@1", "agent"), AgentUi("@2", "agent4"), AgentUi("@3", "oldseat-agent"), AgentUi("@4", "Loopcode"))
    val seats = if (empty) Seat.values().map { SeatUi(it, null, null) } else listOf(
      SeatUi(Seat.AGENT1, "agent", "@1"), SeatUi(Seat.AGENT4, "agent4", "@2"), SeatUi(Seat.AGENT3, null, null)
    )
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) {
      AlchemyExperimentHomeContent(seats, agents, loading = false, stopped = false, onOpenSimplex = {}, onOpenChat = {}, onPickSeat = {}, onReorder = {}, picking = picking,
        pending = if (empty) emptyList() else listOf(AgentUi(":9", "")))
    }
    val img = scene.render()
    File(out).mkdirs()
    File(out, name).writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }

  @Test fun home() = render("m5-home.png")
  @Test fun homeEmpty() = render("m5-home-empty.png", empty = true)
  @Test fun seatPicker() = render("m5-seat-picker.png", picking = Seat.AGENT3)
  @Test fun settings() = shot("m5-settings.png") {
    AeSettingsContent(false, false, listOf(AgentToggleUi("@1", "agent", true), AgentToggleUi("@2", "agent4", true), AgentToggleUi("@5", "friend", false)), {}, {}, { _, _ -> }, {})
  }
  @Test fun settingsOn() = shot("m5-settings-on.png") {
    AeSettingsContent(true, false, listOf(AgentToggleUi("@1", "agent", true)), {}, {}, { _, _ -> }, {})
  }
  @Test fun addAgent() = shot("m5-add-agent.png") {
    AddAgentContent("https://simplex.chat/g#example", "Group links are off. Turn on \"Allow friend and group chats\" in settings to join groups.", false, {}, {}, {}, {}, {})
  }
}

/** M6 previews: live cards and the two-way agent chat, sample data only. */
class AgentChatPreviewTest {
  private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }
  private val now = System.currentTimeMillis()
  private val m = 60_000L
  private val agentCard = CardUi(model = "coder", provider = "custom", contextSize = "225K tokens (config)",
    context = ContextInfo(window = "225K tokens", inUse = "41,200 tokens", percent = "18%", headroom = "183,800 tokens", compressAt = "85%", untilCompress = "150,000 tokens", compressions = "2", lastFreed = "60K tokens"),
    working = "Working 3 min, iteration 7/200", lastMessage = "Starting item 4: wire the parser into the cards.", unread = 0, lastActive = "just now", busy = true)
  private val agent4Card = CardUi(model = "qwen", provider = "custom", contextSize = "128K tokens (config)", lastMessage = "I've confirmed that the decompiled output matches. Verdict: PASS.", unread = 2, lastActive = "4 min ago", busy = false)

  private fun agent4Msgs(): List<AgentMsg> {
    val items = listOf(
      RawMsg(1, true, "M2 is green, please audit", now - 20 * m),
      RawMsg(2, false, "M2 green report received. Running the audit — full PROGRESS.md, the modified files, and the tree state.", now - 19 * m),
      RawMsg(3, false, "⏳ Working — 3 min — iteration 7/200, receiving stream response", now - 16 * m),
      RawMsg(4, false, "Gate artifact and the two one-line fixes check out. Now the manifest, tree state, and the remove() follow-up.", now - 14 * m),
      RawMsg(5, false, "Let me verify the FileSystem ...", now - 12 * m),
      RawMsg(6, false, "I've confirmed that the decompiled output matches the source. Verdict: PASS. Two notes:\n1. remove() follow-up is fine.\n2. PROGRESS.md is up to date.", now - 10 * m),
      RawMsg(7, false, "Should I also check the M3 branch?", now - 9 * m),
      RawMsg(8, true, "/context", now - 2 * m, failed = true),
    )
    return Digest.build(items, AgentParsers.forSeat(Seat.AGENT4), now).msgs
  }

  @Test fun homeCards() = shot("m6-home.png") {
    AlchemyExperimentHomeContent(
      listOf(SeatUi(Seat.AGENT1, "agent", "@1", agentCard), SeatUi(Seat.AGENT4, "agent4", "@2", agent4Card), SeatUi(Seat.AGENT3, null, null)),
      listOf(AgentUi("@1", "agent", agentCard), AgentUi("@2", "agent4", agent4Card), AgentUi("@4", "Loopcode", CardUi())),
      loading = false, stopped = false, onOpenSimplex = {}, onOpenChat = {}, onPickSeat = {}, onReorder = {})
  }

  private fun chat(name: String, importantOnly: Boolean, expanded: Set<Long> = emptySet(), error: String? = null, text: String = "") = shot(name) {
    AgentChatContent("agent4", "AGENT4", agent4Card, Digest.rows(agent4Msgs()), true,
      text, {}, false, error, null, {}, {}, {}, {})
  }
  @Test fun chatImportant() = chat("m6-chat-important.png", true)
  @Test fun chatAll() = chat("m6-chat-all.png", false)
  @Test fun chatExpanded() = chat("m6-chat-expanded.png", true, setOf(2L))
  @Test fun chatSendFailed() = chat("m6-chat-send-failed.png", true, error = "Not sent. Your text is still in the box.", text = "please run the M3 audit")
  @Test fun chatAgent() = shot("m6-chat-agent.png") {
    val items = listOf(
      RawMsg(1, true, "/new", now - 30 * m),
      RawMsg(2, false, "✨ Session reset! Starting fresh.\n\n◆ Model: `coder`\n◆ Provider: custom\n◆ Context: 225K tokens (config)", now - 30 * m),
      RawMsg(3, true, "Start item 4 from PLAN.md", now - 5 * m),
      RawMsg(4, false, "Starting item 4: wire the parser into the cards.", now - 4 * m),
      RawMsg(5, false, "⏳ Working — 3 min — iteration 7/200, receiving stream response", now - 1 * m),
    )
    AgentChatContent("agent", "AGENT1", agentCard, Digest.rows(Digest.build(items, AgentParsers.forSeat(Seat.AGENT1), now).msgs), true,
      "", {}, true, null, null, {}, {}, {}, {})
  }
}
