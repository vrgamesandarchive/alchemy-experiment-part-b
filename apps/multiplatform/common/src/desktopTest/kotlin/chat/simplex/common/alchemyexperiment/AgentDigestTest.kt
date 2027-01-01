package chat.simplex.common.alchemyexperiment

import kotlin.test.*

class AgentDigestTest {
  private val min = 60_000L
  private val t0 = 1_700_000_000_000L
  private val agent = AgentParsers.forSeat(Seat.AGENT1)
  private val agent4 = AgentParsers.forSeat(Seat.AGENT4)
  private val newReply = "✨ Session reset! Starting fresh.\n\n◆ Model: `coder`\n◆ Provider: custom\n◆ Context: 225K tokens (config)"

  private fun rcv(id: Long, m: Long, text: String) = RawMsg(id, false, text, t0 + m * min)
  private fun snd(id: Long, m: Long, text: String, failed: Boolean = false) = RawMsg(id, true, text, t0 + m * min, failed = failed)

  @Test fun newCommandFeedsCard() {
    val d = Digest.build(listOf(snd(1, 0, "/new"), rcv(2, 1, newReply)), agent, t0 + 60 * min)
    assertEquals("coder", d.newInfo?.model)
    assertEquals(listOf(MsgKind.COMMAND, MsgKind.STATUS), d.msgs.map { it.kind })
    assertNull(d.lastImportant)
    val card = Cards.build(d, null, 0, t0 + 60 * min)
    assertEquals("coder", card.model)
    assertEquals("custom", card.provider)
    assertEquals("225K tokens (config)", card.contextSize)
  }

  @Test fun replyAfterCommandReplyIsImportant() {
    val d = Digest.build(listOf(snd(1, 0, "/new"), rcv(2, 0, newReply), snd(3, 5, "Start item 4"), rcv(4, 6, "Starting item 4.")), agent, t0 + 7 * min)
    assertEquals(listOf(MsgKind.COMMAND, MsgKind.STATUS, MsgKind.IMPORTANT, MsgKind.IMPORTANT), d.msgs.map { it.kind })
  }

  @Test fun workingWhileRunningOnly() {
    val running = Digest.build(listOf(snd(1, 0, "do item 4"), rcv(2, 3, "⏳ Working — 3 min — iteration 7/200, receiving stream response")), agent, t0 + 4 * min)
    assertEquals("Working 3 min, iteration 7/200", running.working?.let { Cards.workingLine(it) })
    assertTrue(running.busy)
    val done = Digest.build(listOf(snd(1, 0, "do item 4"), rcv(2, 3, "⏳ Working — 3 min — iteration 7/200"), rcv(3, 5, "Item 4 is done, all tests green.")), agent, t0 + 6 * min)
    assertNull(done.working)
    assertEquals("Item 4 is done, all tests green.", done.lastImportant?.raw?.text)
    val stale = Digest.build(listOf(rcv(2, 3, "⏳ Working — 3 min — iteration 7/200")), agent, t0 + 60 * min)
    assertNull(stale.working)
    assertFalse(stale.busy)
  }

  @Test fun busyRules() {
    assertTrue(Digest.build(listOf(snd(1, 0, "hello")), agent, t0 + 30 * min).busy)
    assertFalse(Digest.build(listOf(snd(1, 0, "hello")), agent, t0 + 300 * min).busy)
    assertFalse(Digest.build(listOf(snd(1, 0, "hello"), rcv(2, 1, "hi")), agent, t0 + 30 * min).busy)
    assertTrue(Digest.build(listOf(snd(1, 0, "hello"), rcv(2, 1, "hi")), agent, t0 + 3 * min).busy)
    // a failed send does not make the agent busy
    assertFalse(Digest.build(listOf(snd(1, 0, "hello", failed = true)), agent, t0 + 30 * min).busy)
  }

  @Test fun agent4RunCollapses() {
    val items = listOf(
      rcv(1, 0, "M2 green report received. Running the audit — full PROGRESS.md, the modified files, and the tree state."),
      rcv(2, 1, "⏳ Working — 1 min — iteration 3/200"),
      rcv(3, 2, "Let me verify the FileSystem ..."),
      rcv(4, 3, "I've confirmed that the decompiled output matches. Verdict: PASS."),
      rcv(5, 4, "Let me confirm whether ..."),
      snd(6, 5, "/context", failed = true),
    )
    val d = Digest.build(items, agent4, t0 + 10 * min)
    val rows = Digest.rows(d.msgs)
    // M8: no Important filter, so every agent4 message shows
    assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), rows.map { (it as ChatRow.Msg).m.id })
    // failed sends are never hidden
    assertEquals(6L, (rows[5] as ChatRow.Msg).m.id)
    assertEquals(6, Digest.rows(d.msgs).size)
  }

  @Test fun importantFilterNeverTouchesSentText() {
    val d = Digest.build(listOf(snd(1, 0, "please start item 4")), agent, t0)
    assertEquals(MsgKind.IMPORTANT, d.msgs.single().kind)
    assertEquals("please start item 4", d.msgs.single().raw.text)
  }

  @Test fun olderContextDroppedAfterNew() {
    val mem = CardMemory(context = ContextInfo(model = "old", window = "128K"), contextTs = t0)
    val d = Digest.build(listOf(snd(1, 1, "/new"), rcv(2, 2, newReply)), agent, t0 + 3 * min)
    val c = Cards.build(d, mem, 0, t0 + 3 * min)
    assertNull(c.context)
    assertEquals("coder", c.model)
    // memory alone still fills the card
    val c2 = Cards.build(null, mem, 2, t0)
    assertEquals("128K", c2.context?.window)
    assertEquals(2, c2.unread)
  }

  @Test fun formatting() {
    assertEquals("just now", Cards.ago(t0, t0 + 10_000))
    assertEquals("5 min ago", Cards.ago(t0, t0 + 5 * min))
    assertEquals("3 h ago", Cards.ago(t0, t0 + 180 * min))
    assertEquals("ab…", Cards.oneLine("abcdef", 3))
    assertEquals("41,200 tokens (18%)", Cards.inUse(ContextInfo(inUse = "41,200 tokens", percent = "18%")))
    assertEquals("41,200 tokens (18%)", Cards.inUse(ContextInfo(inUse = "41,200 tokens (18%)", percent = "18%")))
    assertEquals("at 85%, 150,000 left", Cards.compress(ContextInfo(compressAt = "85%", untilCompress = "150,000")))
  }
}
