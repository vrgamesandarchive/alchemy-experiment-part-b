package chat.simplex.common.alchemyexperiment

import kotlin.test.*

class AgentParsersTest {
  private val agent = AgentParsers.forSeat(Seat.AGENT1)
  private val agent4 = AgentParsers.forSeat(Seat.AGENT4)

  private val agentNew = """
    ✨ Session reset! Starting fresh.

    ◆ Model: `coder`
    ◆ Provider: custom
    ◆ Context: 225K tokens (config)
    ✦ Tip: SOUL.md is auto-seeded with a default personality on first run. Edit it to customize.
  """.trimIndent()

  private val heartbeat = "⏳ Working — 3 min — iteration 7/200, receiving stream response"

  @Test fun newReply() {
    val n = agent.parseNew(agentNew)!!
    assertEquals("coder", n.model)
    assertEquals("custom", n.provider)
    assertEquals("225K tokens (config)", n.context)
    assertEquals(MsgKind.STATUS, agent.classify(agentNew, sent = false))
    assertEquals("coder", agent4.parseNew(agentNew)!!.model)
  }

  @Test fun newIgnoresNormalText() {
    assertNull(agent.parseNew("Starting with item 3 of the plan."))
  }

  @Test fun heartbeat() {
    val w = agent.parseWorking(heartbeat)!!
    assertEquals("3", w.minutes)
    assertEquals("7/200", w.iteration)
    assertEquals(MsgKind.STATUS, agent.classify(heartbeat, false))
    assertEquals(MsgKind.STATUS, agent4.classify(heartbeat, false))
    assertNotNull(agent.parseWorking("⏳ Working — 21 min — iteration 74/200"))
    assertNull(agent.parseWorking("Working on item 3 now"))
  }

  @Test fun compaction() {
    assertEquals(MsgKind.STATUS, agent.classify("Context compaction complete", false))
  }

  @Test fun commands() {
    assertEquals(MsgKind.COMMAND, agent.classify("/new", sent = true))
    assertEquals(MsgKind.COMMAND, agent.classify("/context", sent = true))
    assertEquals(MsgKind.COMMAND, agent.classify("hswap status", sent = true))
    assertEquals(MsgKind.IMPORTANT, agent.classify("please start item 4", sent = true))
    assertEquals(MsgKind.STATUS, agent.classify("anything short", sent = false, afterCommand = true))
  }

  @Test fun agent4NarrationHidden() {
    listOf(
      "M2 green report received. Running the audit — full PROGRESS.md, the modified files, and the tree state.",
      "Gate artifact and the two one-line fixes check out. Now the manifest, tree state, and the remove() follow-up.",
      "The manifest and tree status are fine. One more thing to verify — compare the follow-up changes ...",
      "Let me verify the FileSystem ...",
      "Let me confirm whether ...",
    ).forEach { assertEquals(MsgKind.NARRATION, agent4.classify(it, false), it) }
  }

  @Test fun agent4Keeps() {
    listOf(
      "I've confirmed that the decompiled output matches the source.",
      "Final report: M2 passes. Two minor notes below.",
      "Should I also check the remove() follow-up?",
      "Error: the build failed at step 3.",
      "Starting with item 3",
    ).forEach { assertEquals(MsgKind.IMPORTANT, agent4.classify(it, false), it) }
    // long reports are never narration
    assertEquals(MsgKind.IMPORTANT, agent4.classify("Now the summary. " + "x".repeat(400), false))
  }

  @Test fun agentDoesNotHideNarration() {
    assertEquals(MsgKind.IMPORTANT, agent.classify("Let me verify the FileSystem ...", false))
  }

  @Test fun contextTolerant() {
    // Synthetic lines (exact /context text not transcribed yet): labels only.
    val c = agent.parseContext("Context\nModel: coder\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens\nAuto-compress at 85% (150,000 tokens until then)\nCompressions this session: 2\nLast compression freed: 60K tokens\nSession totals\nTotal used: 2.1M")
    assertTrue(c.found)
    assertEquals("coder", c.model)
    assertEquals("225K tokens", c.window)
    assertEquals("18%", c.percent)
    assertEquals("85%", c.compressAt)
    assertEquals("2", c.compressions)
    assertEquals("60K tokens", c.lastFreed)
    assertFalse(agent.parseContext("hello there").found)
  }
}
