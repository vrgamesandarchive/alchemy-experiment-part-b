package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** M7c previews, sample data only. */
class M7cPreviewTest {
  private fun shot(name: String, height: Int = 2400, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, height, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }
  private val now = System.currentTimeMillis()
  private val m = 60_000L
  private val card = CardUi(model = "coder", provider = "custom", contextSize = "225K tokens (config)",
    context = ContextInfo(window = "225K tokens", inUse = "41,200 tokens", percent = "18%", headroom = "183,800 tokens", compressAt = "85%", untilCompress = "150,000 tokens", compressions = "2", lastFreed = "60K tokens"),
    working = "Working 3 min, iteration 7/200", lastMessage = "Starting item 4: wire the parser into the cards.", unread = 0, lastActive = "just now", busy = true)
  private val agent4Card = CardUi(model = "qwen", provider = "custom", contextSize = "128K tokens (config)", lastMessage = "I've confirmed that the decompiled output matches. Verdict: PASS.", unread = 2, lastActive = "4 min ago", busy = false)
  private val items = listOf(
    RawMsg(1, true, "Start item 4 from PLAN.md", now - 12 * m, receipt = Receipt.DELIVERED),
    RawMsg(2, false, "Starting item 4. First check:\n```bash\n./gradlew :common:desktopTest\n```", now - 11 * m),
    RawMsg(3, true, "/context", now - 6 * m, receipt = Receipt.DELIVERED),
    RawMsg(4, false, "📊 Context\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens", now - 6 * m),
    RawMsg(5, true, "/stop", now - 5 * m, receipt = Receipt.DELIVERED),
    RawMsg(6, false, "Stopped.", now - 5 * m),
    RawMsg(7, false, "Item 4 is done. Tests pass.", now - 1 * m),
  )
  private fun chat(name: String, importantOnly: Boolean, auto: Boolean, text: String = "") = shot(name) {
    AgentChatContent("agent", "AGENT1", card, Digest.rows(Digest.build(items, AgentParsers.forSeat(Seat.AGENT1), now).msgs), true,
      text, {}, false, null, null, {}, {}, {}, {}, autoContext = auto)
  }
  @Test fun chatImportant() = chat("m7c-chat-important.png", true, true)
  @Test fun chatAll() = chat("m7c-chat-all.png", false, false)
  @Test fun chatGoal() = chat("m7c-chat-goal.png", true, false, text = "/goal ")
  /** Tall render so the whole reply, with the code box and its COPY button, is in one picture. */
  @Test fun goalPrompt() = shot("m7c-chat-goal-prompt.png", height = 5600) {
    val msgs = listOf(RawMsg(1, true, "Write me a goal prompt for the grid fix", now - 3 * m, receipt = Receipt.DELIVERED), RawMsg(2, false, GoalPromptSample.text, now - 2 * m))
    AgentChatContent("agent", "AGENT1", card, Digest.rows(Digest.build(msgs, AgentParsers.forSeat(Seat.AGENT1), now).msgs), true,
      "", {}, false, null, null, {}, {}, {}, {}, autoContext = false)
  }
  @Test fun home() = shot("m7c-home.png") {
    AlchemyExperimentHomeContent(
      listOf(SeatUi(Seat.AGENT1, "agent", "@1", card), SeatUi(Seat.AGENT4, "agent4", "@2", agent4Card), SeatUi(Seat.AGENT3, null, null)),
      listOf(AgentUi("@1", "agent", card), AgentUi("@2", "agent4", agent4Card), AgentUi("@4", "Loopcode", CardUi())),
      loading = false, stopped = false, onOpenSimplex = {}, onOpenChat = {}, onPickSeat = {}, onReorder = {})
  }
}
