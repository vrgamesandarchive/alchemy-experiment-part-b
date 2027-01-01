package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** M7c: /context traffic left out of the chat; auto-scroll rule; /goal text. */
class M7cTest {
  private val s = 1_000L
  private val t0 = 1_700_000_000_000L
  private val p = AgentParsers.forSeat(Seat.AGENT1)
  private val ctxReply = "📊 Context\nModel: coder\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens"
  private fun rcv(id: Long, at: Long, text: String) = RawMsg(id, false, text, t0 + at)
  private fun snd(id: Long, at: Long, text: String, failed: Boolean = false) = RawMsg(id, true, text, t0 + at, failed = failed)
  private fun ids(rows: List<ChatRow>) = rows.map { when (it) { is ChatRow.Msg -> it.m.id; is ChatRow.Hidden -> -it.count.toLong() } }
  private fun build(vararg m: RawMsg) = Digest.build(m.toList(), p, t0 + 10 * 60 * s)

  @Test fun contextHiddenWithImportantOff() {
    val d = build(snd(1, 0, "Start item 4"), rcv(2, 5 * s, "On it."), snd(3, 10 * s, "/context"), rcv(4, 12 * s, ctxReply), rcv(5, 30 * s, "Done with item 4."))
    assertEquals(listOf(1L, 2L, 5L), ids(Digest.rows(d.msgs)))
    // the card still gets the numbers
    assertEquals("183,800 tokens", d.context?.headroom)
  }
  @Test fun contextNotCountedInHiddenRuns() {
    val d = build(snd(1, 0, "/new"), rcv(2, 2 * s, "✨ Session reset! Starting fresh."), snd(3, 10 * s, "/context"), rcv(4, 12 * s, ctxReply), rcv(5, 30 * s, "Ready."))
    // M8: /new and its reply show; /context and its reply are gone
    assertEquals(listOf(1L, 2L, 5L), ids(Digest.rows(d.msgs)))
  }
  @Test fun shortContextReplyAlsoHidden() {
    val d = build(snd(1, 0, "/context"), rcv(2, 2 * s, "Context: 18% used"), rcv(3, 10 * s, "hello"))
    assertEquals(listOf(3L), ids(Digest.rows(d.msgs)))
  }
  @Test fun failedContextStillShowsAndNextMessageNotHidden() {
    val d = build(snd(1, 0, "/context", failed = true), rcv(2, 20 * s, "Unrelated short answer"))
    assertEquals(listOf(1L, 2L), ids(Digest.rows(d.msgs)))
  }
  @Test fun longRealAnswerAfterContextNotHidden() {
    val long = "Here is the full report. " + "x".repeat(700)
    val d = build(snd(1, 0, "/context"), rcv(2, 2 * s, long))
    assertEquals(listOf(2L), ids(Digest.rows(d.msgs)))
  }
  @Test fun otherCommandsUnchanged() {
    val d = build(snd(1, 0, "/stop"), rcv(2, 2 * s, "Stopped."))
    assertEquals(listOf(1L, 2L), ids(Digest.rows(d.msgs)))
    // M8: /stop and its reply show too
    assertEquals(listOf(1L, 2L), ids(Digest.rows(d.msgs)))
  }
  @Test fun contextCmdMatch() {
    assertTrue(Digest.isContextCmd(" /Context "))
    assertTrue(Digest.isContextCmd("/context full"))
    assertFalse(Digest.isContextCmd("/contexts"))
    assertFalse(Digest.isContextCmd("what is /context"))
  }

  @Test fun scrollFirstLoad() = assertEquals(ChatScroll.Action.SCROLL, ChatScroll.onNewest(null, "m5", false, false))
  @Test fun scrollNothingNew() {
    assertEquals(ChatScroll.Action.NONE, ChatScroll.onNewest("m5", "m5", true, false))
    assertEquals(ChatScroll.Action.NONE, ChatScroll.onNewest(null, null, true, false))
  }
  @Test fun scrollWhenNearBottom() = assertEquals(ChatScroll.Action.SCROLL, ChatScroll.onNewest("m5", "m6", ChatScroll.nearBottom(1), false))
  @Test fun buttonWhenScrolledUp() = assertEquals(ChatScroll.Action.SHOW_BUTTON, ChatScroll.onNewest("m5", "m6", ChatScroll.nearBottom(4), false))
  @Test fun scrollWhenMine() = assertEquals(ChatScroll.Action.SCROLL, ChatScroll.onNewest("m5", "m6", ChatScroll.nearBottom(4), true))
  @Test fun nearBottomRule() { assertTrue(ChatScroll.nearBottom(0)); assertTrue(ChatScroll.nearBottom(1)); assertFalse(ChatScroll.nearBottom(2)) }

  @Test fun goal() {
    assertEquals("/goal ", goalText(""))
    assertEquals("/goal finish item 4", goalText("finish item 4"))
    assertEquals("/goal x", goalText("/goal x"))
  }
}
