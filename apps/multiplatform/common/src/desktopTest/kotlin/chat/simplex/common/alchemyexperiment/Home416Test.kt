package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.*

/** Pre-alpha 416: redesigned home rules. */
class Home416Test {
  @Test fun defaultOrderIsAgent3ThenAgents() {
    assertEquals(listOf(HomeSlot.AGENT_C, HomeSlot.AGENT_A, HomeSlot.AGENT_B), HomeRows.parseOrder(null))
    assertEquals(listOf(HomeSlot.AGENT_C, HomeSlot.AGENT_A, HomeSlot.AGENT_B), HomeRows.parseOrder(""))
    assertEquals("Agent 3", HomeSlot.AGENT_C.defaultName)
    assertEquals("Agent 1", HomeSlot.AGENT_A.defaultName)
    assertEquals("Agent 2", HomeSlot.AGENT_B.defaultName)
    assertEquals(Seat.AGENT1, HomeSlot.AGENT_A.seat)
    assertEquals(Seat.AGENT2, HomeSlot.AGENT_B.seat)
    assertEquals(Seat.AGENT3, HomeSlot.AGENT_C.seat)
  }

  @Test fun savedOrderIsKeptAndBadOrderFallsBack() {
    assertEquals(listOf(HomeSlot.AGENT_B, HomeSlot.AGENT_C, HomeSlot.AGENT_A), HomeRows.parseOrder("AGENT_B,AGENT_C,AGENT_A"))
    assertEquals(listOf(HomeSlot.AGENT_A, HomeSlot.AGENT_C, HomeSlot.AGENT_B), HomeRows.parseOrder("AGENT_A,junk,AGENT_A"))
    assertEquals(HomeRows.formatOrder(HomeRows.DEFAULT_ORDER), "AGENT_C,AGENT_A,AGENT_B")
  }

  @Test fun moveUpAndDown() {
    val o = HomeRows.DEFAULT_ORDER
    assertEquals(listOf(HomeSlot.AGENT_A, HomeSlot.AGENT_C, HomeSlot.AGENT_B), HomeRows.move(o, HomeSlot.AGENT_A, -1))
    assertEquals(listOf(HomeSlot.AGENT_C, HomeSlot.AGENT_B, HomeSlot.AGENT_A), HomeRows.move(o, HomeSlot.AGENT_A, 1))
    assertEquals(o, HomeRows.move(o, HomeSlot.AGENT_C, -1))
    assertEquals(o, HomeRows.move(o, HomeSlot.AGENT_B, 1))
  }

  @Test fun renameFallsBackToDefault() {
    assertEquals("Agent 1", HomeRows.displayName(HomeSlot.AGENT_A, null))
    assertEquals("Agent 1", HomeRows.displayName(HomeSlot.AGENT_A, "   "))
    assertEquals("Photos", HomeRows.displayName(HomeSlot.AGENT_A, " Photos "))
  }

  @Test fun shortTimes() {
    val now = 10_000_000L
    assertEquals("now", HomeRows.shortAgo(now - 20_000, now))
    assertEquals("2m", HomeRows.shortAgo(now - 2 * 60_000, now))
    assertEquals("18m", HomeRows.shortAgo(now - 18 * 60_000, now))
    assertEquals("1h", HomeRows.shortAgo(now - 61 * 60_000, now))
    assertEquals("3d", HomeRows.shortAgo(now - 3 * 86_400_000L, now))
  }

  @Test fun notesUndoGoesBackStepByStep() {
    val h = NotesHistory("")
    assertFalse(h.canUndo)
    assertTrue(h.edit("a"))
    assertFalse(h.edit("a"))
    assertTrue(h.edit("ab"))
    assertEquals("a", h.undo())
    assertEquals("", h.undo())
    assertNull(h.undo())
  }

  private val releasesJson = """[
    {"tag_name":"v0.1.0-prealpha","draft":false,"prerelease":false,"html_url":"https://github.com/OWNER/REPO/releases/tag/v0.1.0-prealpha",
     "body":"Pre-alpha test build.\n\nSHA-256: abc\n","assets":[{"name":"alchemy-experiment.apk","browser_download_url":"https://example.invalid/a.apk"}]},
    {"tag_name":"v0.1.1-prealpha","draft":false,"html_url":"https://github.com/OWNER/REPO/releases/tag/v0.1.1-prealpha",
     "body":"Home redesign.\nversionCode: 416\n","assets":[{"name":"alchemy-experiment.apk","browser_download_url":"https://example.invalid/b.apk"}]}
  ]"""

  @Test fun updateCheckReadsBuildNumbers() {
    val rs = UpdateCheck.parseReleases(releasesJson)
    assertEquals(2, rs.size)
    assertEquals(415, UpdateCheck.versionCodeOf(rs[0]))
    assertEquals(416, UpdateCheck.versionCodeOf(rs[1]))
    val on415 = UpdateCheck.decide(rs, 415)
    assertTrue(on415 is UpdateResult.Newer)
    assertEquals("https://example.invalid/b.apk", (on415 as UpdateResult.Newer).apkUrl)
    assertEquals(UpdateResult.UpToDate, UpdateCheck.decide(rs, 416))
    assertEquals(UpdateResult.UpToDate, UpdateCheck.decide(rs.take(1), 416))
    assertTrue(UpdateCheck.decide(emptyList(), 416) is UpdateResult.Failed)
  }
}

/** Pre-alpha 416 previews of the redesigned home, chat settings and notes. Sample data only. */
class Home416PreviewTest {
  private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }

  private fun ctx(head: String) = ContextInfo(window = "262K tokens", inUse = null, percent = null, headroom = head, compressAt = null, untilCompress = null, compressions = null, lastFreed = null)

  private val rows = listOf(
    HomeRowUi(HomeSlot.AGENT_C, "Agent 3", "@3", "agent3", "Agent restarted. Everything is running.", "18m", unseen = false, context = ctx("171,000 tokens"), photo = null),
    HomeRowUi(HomeSlot.AGENT_A, "Agent 1", "@1", "agent", "Done. The photo fix is in and tested.", "2m", unseen = true, context = ctx("212,000 tokens"), photo = null),
    HomeRowUi(HomeSlot.AGENT_B, "Agent 2", "@2", "agent2", "Working on the layout now.", "1h", unseen = false, context = ctx("64,000 tokens"), photo = null),
  )

  @Test fun home() = shot("p416-home.png") {
    HomeScreenContent(rows, false, false, {}, {}, {}, {}, {}, {}, {})
  }
  @Test fun homeEmpty() = shot("p416-home-empty-slots.png") {
    HomeScreenContent(rows.map { it.copy(chatKey = null, agentName = null, lastMessage = null, time = null, context = null) }, false, false, {}, {}, {}, {}, {}, {}, {})
  }
  @Test fun chatSettings() = shot("p416-chat-settings.png") {
    HomeChatSettings(rows[1], canMoveUp = true, canMoveDown = true, {}, {}, {}, {}, {}, {})
  }
  @Test fun notes() = shot("p416-notes.png") {
    HomeNotes("Agent 1 notes", "Login page copy is in the shared folder.\n\nAsk agent3 to restart agent if photos stop arriving.\n\nIdeas:\n- darker background\n- bigger send button", {}, {})
  }
  @Test fun updateDialog() = shot("p416-update-uptodate.png") {
    UpdateResultDialog(UpdateResult.UpToDate, false) {}
  }
  @Test fun settings() = shot("p416-app-settings.png") {
    AeSettingsContent(false, false, listOf(AgentToggleUi("@1", "agent", true)), {}, {}, { _, _ -> }, {}, onOpenSimplex = {}, onAddChat = {})
  }
}
