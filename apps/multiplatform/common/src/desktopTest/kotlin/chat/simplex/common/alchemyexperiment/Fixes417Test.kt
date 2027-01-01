package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import chat.simplex.common.model.*
import chat.simplex.common.platform.settings
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.*

/** Pre-alpha 417: the six fixes. */
class Fixes417Test {
  private val parser = AgentParsers.forSeat(Seat.AGENT1)

  // ---------- 1. links ----------
  @Test fun linksFound() {
    val l = MsgLinks.find("See https://example.com/a?b=1 and www.github.com/x.")
    assertEquals(listOf("https://example.com/a?b=1", "https://www.github.com/x"), l.map { it.url })
    assertEquals("www.github.com/x", "See https://example.com/a?b=1 and www.github.com/x.".substring(l[1].range))
  }
  @Test fun linkTrailingPunctuationDropped() {
    assertEquals("https://a.org/p", MsgLinks.find("Open (https://a.org/p).").single().url)
    assertEquals("https://en.wikipedia.org/wiki/A_(b)", MsgLinks.find("https://en.wikipedia.org/wiki/A_(b)").single().url)
    assertEquals("http://x.io", MsgLinks.find("go to http://x.io!").single().url)
  }
  @Test fun noLinksInPlainTextOrPaths() {
    assertTrue(MsgLinks.find("no link here, see /home/user/www.x").isEmpty())
    assertTrue(MsgLinks.find("mail me at bob@example.com").isEmpty())
    assertTrue(MsgLinks.find("https://").isEmpty())
  }

  // ---------- 2. modelSwitch list ----------
  @Test fun modelSwitchStartingListIsStatusPlusCurrentSeats() {
    assertEquals(
      listOf("hswap status", "hswap qwen4-1", "hswap qwen4-1-u", "hswap qwen4-1-v", "hswap qwen4-2", "hswap qwen4-2-u",
        "hswap qwen4-3", "hswap qwen4-3-u", "hswap glim1", "hswap glim1-v", "hswap glim1-t", "hswap glim2", "hswap chonk2",
        "hswap inklingv2-m", "hswap inklingv2-l"),
      ModelSwitchCommands.DEFAULT)
    assertEquals(ModelSwitchCommands.DEFAULT, ModelSwitchCommands.decode(null))
    assertFalse("hswap inkling" in ModelSwitchCommands.DEFAULT)
  }
  @Test fun modelSwitchAddNormalizesAndRejectsBadInput() {
    assertEquals("hswap glim3", ModelSwitchCommands.normalize("  Glim3 "))
    assertEquals("hswap glim3", ModelSwitchCommands.normalize("HSWAP glim3"))
    assertNull(ModelSwitchCommands.normalize("   "))
    assertNull(ModelSwitchCommands.normalize("hswap"))
    assertNull(ModelSwitchCommands.normalize("glim3; rm"))
    val added = ModelSwitchCommands.add(ModelSwitchCommands.DEFAULT, "glim3")!!
    assertEquals("hswap glim3", added.last())
    assertNull(ModelSwitchCommands.add(added, "hswap glim3"))
  }
  @Test fun modelSwitchRemoveAndPersistRoundTrip() {
    val key = "AlchemyExperimentModelSwitchCommands"
    if (settings.hasKey(key)) settings.remove(key)
    assertEquals(ModelSwitchCommands.DEFAULT, ModelSwitchCommands.list())
    assertTrue(ModelSwitchCommands.addSaved("chonk3"))
    assertFalse(ModelSwitchCommands.addSaved("chonk3"))
    ModelSwitchCommands.removeSaved("hswap inklingv2-l")
    val saved = ModelSwitchCommands.decode(settings.getString(key, ""))
    assertEquals(ModelSwitchCommands.list(), saved)
    assertTrue("hswap chonk3" in saved)
    assertFalse("hswap inklingv2-l" in saved)
    // removing everything keeps an empty list, it does not bring the starting list back
    saved.forEach { ModelSwitchCommands.removeSaved(it) }
    assertEquals(emptyList(), ModelSwitchCommands.list())
    settings.remove(key)
  }
  @Test fun modelSwitchAddedCommandIsSendable() {
    // the old allowlist rejected qwen4-2; now any saved command is sent as typed
    assertFalse(ModelSwitchCommands.isStatusCommand("hswap qwen4-2"))
    assertTrue(ModelSwitchCommands.isStatusCommand("hswap status"))
  }

  // ---------- 3. status updates and the home row ----------
  private fun rcv(id: Long, text: String, unread: Boolean) = RawMsg(id, false, text, 1_700_000_000_000L + id, unread = unread)
  private fun msgs(vararg r: RawMsg) = Digest.build(r.toList(), parser, 1_700_000_100_000L).msgs
  private val heartbeat = "⏳ Working — 3 min — iteration 7/200, receiving stream response"

  @Test fun statusAfterReadDoesNotLightHomeRow() {
    val m = msgs(rcv(1, "Done. The fix is in.", false), rcv(2, heartbeat, true))
    assertFalse(HomeSeen.unseen(false, 1, m, null, 1L, parser))
  }
  @Test fun realMessageLightsHomeRow() {
    val m = msgs(rcv(1, "Done. The fix is in.", false), rcv(2, heartbeat, true), rcv(3, "Here is the result.", true))
    assertTrue(HomeSeen.unseen(false, 2, m, null, 1L, parser))
  }
  @Test fun nothingUnreadIsSeen() {
    val m = msgs(rcv(1, "Done.", false))
    assertFalse(HomeSeen.unseen(false, 0, m, null, 1L, parser))
    assertTrue(HomeSeen.unseen(true, 0, m, null, 1L, parser))
  }
  @Test fun beforeOpeningOnceStatusOnlyLastItemStaysGrey() {
    assertFalse(HomeSeen.unseen(false, 1, null, rcv(5, heartbeat, true), null, parser))
    assertTrue(HomeSeen.unseen(false, 1, null, rcv(5, "Here is the result.", true), null, parser))
  }
  @Test fun statusIsRecognisedForGreyInChat() {
    assertTrue(parser.isStatus(heartbeat))
    assertTrue(parser.isStatus("✨ Session reset! Starting fresh."))
    assertFalse(parser.isStatus("Here is the result."))
  }

  // ---------- 5. compression point ----------
  @Test fun compressionLabelUsesUntilCompress() {
    val c = ContextInfo(window = "225K tokens", inUse = "41,200 tokens (18%)", percent = "18%", headroom = "183,800 tokens", compressAt = "85%", untilCompress = "150,000 tokens")
    assertEquals("150k left", ContextBarText.label(c))
    assertEquals((41200.0 / 191250.0).toFloat(), ContextBarText.fraction(c)!!, 0.01f)
  }
  @Test fun compressionLabelFromCompressAtPercent() {
    val c = ContextInfo(window = "200,000 tokens", inUse = "50,000 tokens", headroom = "150,000 tokens", compressAt = "85%")
    assertEquals("120k left", ContextBarText.label(c))
  }
  @Test fun compressionFallsBackToMaxContextWhenNoPoint() {
    assertEquals("184k left", ContextBarText.label(ContextInfo(window = "225K tokens", headroom = "183,800 tokens")))
  }
  @Test fun compressionPastPointShowsZeroLeft() {
    val c = ContextInfo(window = "200,000 tokens", inUse = "180,000 tokens", compressAt = "85%")
    assertEquals("0 left", ContextBarText.label(c))
    assertEquals(1f, ContextBarText.fraction(c)!!, 0.001f)
  }

  // ---------- 6. drafts ----------
  @Test fun draftHomePreview() {
    assertEquals("Draft: hello there", DraftStore.homePreview("hello there\n"))
    assertNull(DraftStore.homePreview(""))
    assertNull(DraftStore.homePreview("   "))
    assertNull(DraftStore.homePreview(null))
  }
  @Test fun draftPersistsPerChatInSettings() {
    val user = User(null, 1, 1, "me", LocalProfile(profileId = 1, displayName = "me", fullName = "Me", shortDescr = null, localAlias = ""), FullChatPreferences.sampleData, true, 1, true, true, true, true, false, null, null, false)
    val before = ChatModel.currentUser.value
    ChatModel.currentUser.value = user
    try {
      DraftStore.set(null, "@1", "half typed goal")
      DraftStore.set(null, "@2", "other chat")
      // saved in settings, so it is still there after an app restart
      assertEquals("half typed goal", settings.getString("AlchemyExperimentDraft_local_1_@1", ""))
      assertEquals("half typed goal", DraftStore.get(null, "@1"))
      assertEquals("other chat", DraftStore.get(null, "@2"))
      DraftStore.set(null, "@1", "")
      assertEquals("", DraftStore.get(null, "@1"))
      assertFalse(settings.hasKey("AlchemyExperimentDraft_local_1_@1"))
    } finally {
      ChatModel.currentUser.value = before
    }
  }

  // ---------- previews ----------
  private fun shot(name: String, w: Int = 1080, h: Int = 2400, content: @androidx.compose.runtime.Composable () -> Unit) {
    val out = System.getenv("ALCHEMYEXPERIMENT_PREVIEW_OUT") ?: return
    val scene = ImageComposeScene(w, h, Density(2.625f)) { content() }
    File(out).mkdirs()
    File(out, name).writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
  }
  private val now = System.currentTimeMillis()
  private val m = 60_000L
  private val ctxC = ContextInfo(window = "225K tokens", inUse = "41,200 tokens (18%)", percent = "18%", headroom = "183,800 tokens", compressAt = "85%", untilCompress = "150,000 tokens")
  private val card = CardUi(model = "qwen4-3", context = ctxC, lastMessage = "Done.", lastActive = "just now")
  private val chatMsgs = listOf(
    RawMsg(1, true, "Fix the drafts bug. See https://example.com/spec for details.", now - 9 * m, receipt = Receipt.DELIVERED),
    RawMsg(2, false, heartbeat, now - 6 * m),
    RawMsg(3, false, "Done. The drafts fix is in. Details: www.github.com/example/repo.", now - 2 * m),
    RawMsg(4, false, "Context compaction complete.", now - 1 * m),
  )
  private fun chat(name: String, modelSwitch: Boolean = false, adding: Boolean = false, removing: Boolean = false) = shot(name) {
    AgentChatContent("agent", "AGENT 1", card, Digest.rows(Digest.build(chatMsgs, parser, now).msgs), true,
      "", {}, false, null, null, {}, {}, {}, {}, autoContext = true, modelSwitchMenu = modelSwitch, modelSwitchModels = ModelSwitchCommands.DEFAULT,
      modelSwitchStartAdding = adding, modelSwitchStartRemoving = removing, onAttachCamera = {})
  }
  @Test fun pChatGreyStatusAndLinks() = chat("p417-chat-grey-status-links.png")
  @Test fun pModelSwitchPopup() = chat("p417-model-switch-popup.png", modelSwitch = true)
  @Test fun pModelSwitchAdd() = chat("p417-model-switch-popup-add.png", modelSwitch = true, adding = true)
  @Test fun pModelSwitchRemove() = chat("p417-model-switch-popup-remove.png", modelSwitch = true, removing = true)
  @Test fun pAttachMenu() = shot("p417-attach-menu-camera.png") { AeAttachMenu({}, {}, {}, {}) }

  private fun ctx(head: String) = ctxC.copy(headroom = head)
  private val rows = listOf(
    HomeRowUi(HomeSlot.AGENT_C, "Agent 3", "@3", "agent3", "Agent restarted. Everything is running.", "18m", unseen = false, context = ctx("171,000 tokens"), photo = null),
    HomeRowUi(HomeSlot.AGENT_A, "Agent 1", "@1", "agent", "Done. The photo fix is in and tested.", "2m", unseen = true, context = ctx("120,000 tokens"), photo = null),
    HomeRowUi(HomeSlot.AGENT_B, "Agent 2", "@2", "agent2", "Working on the layout now.", "1h", unseen = false, context = ctx("64,000 tokens"), photo = null, draft = DraftStore.homePreview("Ask agent to check the home row")),
  )
  @Test fun pHomeDraft() = shot("p417-home-draft.png") { HomeScreenContent(rows, false, false, {}, {}, {}, {}, {}, {}, {}) }
  @Test fun pSettings() = shot("p417-settings-camera.png") { AeSettingsContent(false, false, listOf(AgentToggleUi("@1", "agent", true)), {}, {}, { _, _ -> }, {}) }
}
