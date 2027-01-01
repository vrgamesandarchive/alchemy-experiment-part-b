package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** M7b previews: agent chat with the auto /context switch, code and prompt blocks. Sample data only. */
class M7bPreviewTest {
  private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }
  private val now = System.currentTimeMillis()
  private val m = 60_000L
  private val card = CardUi(model = "coder", provider = "custom", contextSize = "225K tokens (config)",
    context = ContextInfo(window = "225K tokens", inUse = "41,200 tokens", percent = "18%", headroom = "183,800 tokens"),
    working = null, lastMessage = "Done.", unread = 0, lastActive = "just now", busy = false)
  private val items = listOf(
    RawMsg(1, true, "How do I check the build on my PC?", now - 12 * m, receipt = Receipt.DELIVERED),
    RawMsg(2, false, "Run these in a terminal:\n```bash\ncd ~/alchemyexperiment-check\nsha256sum alchemy-experiment-m7b-debug-arm64.apk\n```\nThe line should match the .sha256 file. For a quick look, use `ls -la` first.", now - 11 * m),
    RawMsg(3, true, "And what should I send the agent4?", now - 6 * m, receipt = Receipt.SENT),
    RawMsg(4, false, "Send it this prompt:\n> Audit the M7b diff against M6.\n> Report PASS or FAIL with file paths.\nOr just type:\n`/goal audit M7b`", now - 5 * m),
    RawMsg(5, true, "/context", now - 4 * m),
    RawMsg(6, false, "📊 Context\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens", now - 4 * m),
  )
  private fun chat(name: String, importantOnly: Boolean, auto: Boolean) = shot(name) {
    AgentChatContent("agent", "AGENT1", card, Digest.rows(Digest.build(items, AgentParsers.forSeat(Seat.AGENT1), now).msgs), true,
      "", {}, false, null, null, {}, {}, {}, {}, autoContext = auto)
  }
  private val agentCard = CardUi(model = "coder", provider = "custom", contextSize = "225K tokens (config)",
    context = ContextInfo(window = "225K tokens", inUse = "41,200 tokens", percent = "18%", headroom = "183,800 tokens", compressAt = "85%", untilCompress = "150,000 tokens", compressions = "2", lastFreed = "60K tokens"),
    working = "Working 3 min, iteration 7/200", lastMessage = "Starting item 4: wire the parser into the cards.", unread = 0, lastActive = "just now", busy = true)
  private val agent4Card = CardUi(model = "qwen", provider = "custom", contextSize = "128K tokens (config)", lastMessage = "I've confirmed that the decompiled output matches. Verdict: PASS.", unread = 2, lastActive = "4 min ago", busy = false)
  @Test fun homeCards() = shot("m7b-home.png") {
    AlchemyExperimentHomeContent(
      listOf(SeatUi(Seat.AGENT1, "agent", "@1", agentCard), SeatUi(Seat.AGENT4, "agent4", "@2", agent4Card), SeatUi(Seat.AGENT3, null, null)),
      listOf(AgentUi("@1", "agent", agentCard), AgentUi("@2", "agent4", agent4Card), AgentUi("@4", "Loopcode", CardUi())),
      loading = false, stopped = false, onOpenSimplex = {}, onOpenChat = {}, onPickSeat = {}, onReorder = {})
  }
  @Test fun chatAutoOff() = chat("m7b-chat-auto-off.png", true, false)
  @Test fun chatAutoOn() = chat("m7b-chat-auto-on.png", true, true)
  @Test fun chatAll() = chat("m7b-chat-all.png", false, true)
}
