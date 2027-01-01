package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** M7b: auto /context trigger, cooldown and loop guard; code and prompt block extraction. */
class AutoContextTest {
  private val s = 1_000L
  private val min = 60_000L
  private val t0 = 1_700_000_000_000L
  private val p = AgentParsers.forSeat(Seat.AGENT1)
  private val ctxReply = "📊 Context\nModel: coder\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens"
  private val newReply = "✨ Session reset! Starting fresh.\n\n◆ Model: `coder`\n◆ Provider: custom"
  private fun rcv(id: Long, at: Long, text: String) = RawMsg(id, false, text, t0 + at)
  private fun snd(id: Long, at: Long, text: String) = RawMsg(id, true, text, t0 + at)
  private fun d(msgs: List<RawMsg>, lastSeen: Long?, now: Long, on: Boolean = true, running: Boolean = true, lastAuto: Long? = null) =
    AutoContext.decide(on, running, msgs, p, lastSeen, lastAuto?.let { t0 + it }, t0 + now)

  private val base = listOf(snd(1, 0, "Start item 4"), rcv(2, 10 * s, "On it."))

  @Test fun newAgentMessageTriggers() {
    val r = d(base + rcv(3, 30 * s, "Starting item 4 now."), lastSeen = 2, now = 31 * s)
    assertTrue(r.send); assertEquals(3L, r.seenId)
  }
  @Test fun heartbeatTriggers() = assertTrue(d(base + rcv(3, 30 * s, "⏳ Working — 3 min — iteration 7/200"), 2, 31 * s).send)
  @Test fun offNeverSends() {
    val r = d(base + rcv(3, 30 * s, "hi"), 2, 31 * s, on = false)
    assertFalse(r.send); assertEquals(3L, r.seenId)
  }
  @Test fun stoppedChatNeverSends() = assertFalse(d(base + rcv(3, 30 * s, "hi"), 2, 31 * s, running = false).send)
  @Test fun firstLookOnlyRemembers() {
    val r = d(base + rcv(3, 30 * s, "hi"), null, 31 * s)
    assertFalse(r.send); assertEquals(3L, r.seenId)
  }
  @Test fun nothingNew() = assertFalse(d(base, 2, 20 * s).send)
  @Test fun oldBacklogIgnored() = assertFalse(d(base + rcv(3, 30 * s, "late delivery"), 2, 30 * s + 3 * min).send)
  @Test fun cooldownFromLastAuto() {
    val msgs = base + rcv(3, 30 * s, "more")
    assertFalse(d(msgs, 2, 31 * s, lastAuto = 0).send)
    assertTrue(d(msgs, 2, 61 * s, lastAuto = 0).send)
  }
  @Test fun cooldownFromManualContext() {
    val msgs = base + snd(3, 20 * s, "/context") + rcv(4, 25 * s, ctxReply) + rcv(5, 40 * s, "Next step done.")
    assertFalse(d(msgs, 4, 41 * s).send)
    assertTrue(d(msgs, 4, 81 * s).send)
  }
  @Test fun loopGuardContextReply() {
    // auto /context sent at 31s; its reply must not fire again, even after the cooldown
    val msgs = base + rcv(3, 30 * s, "more") + snd(4, 31 * s, "/context") + rcv(5, 33 * s, ctxReply)
    assertFalse(d(msgs, 3, 95 * s, lastAuto = 31 * s).send)
  }
  @Test fun loopGuardShortReplyToAnyCommand() {
    for (cmd in listOf("/context", "/new", "/stop", "/goal finish item 4", "/model")) {
      val msgs = base + snd(3, 20 * s, cmd) + rcv(4, 22 * s, "Stopped.")
      assertFalse(d(msgs, 2, 30 * s).send, cmd)
    }
  }
  @Test fun heartbeatBetweenCommandAndReplyStillGuarded() {
    val msgs = base + snd(3, 20 * s, "/stop") + rcv(4, 21 * s, "⏳ Working — 3 min — iteration 7/200") + rcv(5, 22 * s, "⚡ Stopped.")
    // the heartbeat is new and can trigger; the /stop reply alone cannot
    assertFalse(d(msgs, 4, 100 * s).send)
  }
  @Test fun contextOrNewLookingTextNeverTriggers() {
    assertFalse(d(base + rcv(3, 30 * s, ctxReply), 2, 100 * s).send)
    assertFalse(d(base + rcv(3, 30 * s, newReply), 2, 100 * s).send)
    assertFalse(d(base + rcv(3, 30 * s, "/stopped"), 2, 100 * s).send)
  }
  @Test fun realReplyAfterCommandReplyTriggers() {
    val msgs = base + snd(3, 20 * s, "/goal ship it") + rcv(4, 22 * s, "Goal set.") + rcv(5, 50 * s, "Working on the goal: step 1 done.")
    assertTrue(d(msgs, 4, 51 * s).send)
  }
  @Test fun commandRepliesSet() {
    val msgs = base + snd(3, 20 * s, "/context") + rcv(4, 21 * s, "⏳ Working — 1 min — iteration 2/200") + rcv(5, 22 * s, ctxReply) + rcv(6, 30 * s, "ok")
    assertEquals(setOf(5L), AutoContext.commandReplies(msgs, p))
  }
}

class MsgPartsTest {
  @Test fun plainOnly() = assertEquals(listOf(MsgPart.Plain("hello there")), MsgParts.split("hello there"))
  @Test fun fencedWithLanguage() {
    val r = MsgParts.split("Run this:\n```bash\ncd ~/src\n./gradlew build\n```\nThen tell me.")
    assertEquals(listOf(MsgPart.Plain("Run this:"), MsgPart.Code("cd ~/src\n./gradlew build"), MsgPart.Plain("Then tell me.")), r)
  }
  @Test fun fencedNoLanguage() = assertEquals(listOf(MsgPart.Code("ls -la")), MsgParts.split("```\nls -la\n```"))
  @Test fun twoBlocks() {
    val r = MsgParts.split("A\n```\none\n```\nB\n```kotlin\ntwo\n```")
    assertEquals(listOf(MsgPart.Plain("A"), MsgPart.Code("one"), MsgPart.Plain("B"), MsgPart.Code("two")), r)
  }
  @Test fun unclosedFenceStaysPlain() = assertEquals(listOf(MsgPart.Plain("see ```half")), MsgParts.split("see ```half"))
  @Test fun soloInlineLineIsBlock() {
    val r = MsgParts.split("Type this:\n`git status`\nand send the output")
    assertEquals(listOf(MsgPart.Plain("Type this:"), MsgPart.Code("git status"), MsgPart.Plain("and send the output")), r)
  }
  @Test fun inlineInSentenceStaysPlain() = assertEquals(listOf(MsgPart.Plain("use `ls` here")), MsgParts.split("use `ls` here"))
  @Test fun promptBlock() {
    val r = MsgParts.split("Send the agent4 this prompt:\n> Audit M3.\n> Report pass or fail.\nThanks")
    assertEquals(listOf(MsgPart.Plain("Send the agent4 this prompt:"), MsgPart.Prompt("Audit M3.\nReport pass or fail."), MsgPart.Plain("Thanks")), r)
  }
  @Test fun inlineRanges() {
    val (t, ranges) = MsgParts.inlineCode("run `ls -la` then `pwd`")
    assertEquals("run ls -la then pwd", t)
    assertEquals(listOf(4..9, 16..18), ranges)
  }
  @Test fun loneBacktickUntouched() = assertEquals("it's `odd", MsgParts.inlineCode("it's `odd").first)
}

class M7bCardsAndReceiptsTest {
  @Test fun fractionFromPercent() = assertEquals(0.18f, Cards.usedFraction(ContextInfo(inUse = "41,200 tokens", percent = "18%"))!!, 0.001f)
  @Test fun fractionFromInUseText() = assertEquals(0.5f, Cards.usedFraction(ContextInfo(inUse = "112,500 tokens (50%)"))!!, 0.001f)
  @Test fun fractionFromTokens() = assertEquals(0.2f, Cards.usedFraction(ContextInfo(inUse = "45K tokens", window = "225K tokens"))!!, 0.001f)
  @Test fun fractionClamped() = assertEquals(1f, Cards.usedFraction(ContextInfo(percent = "130%"))!!, 0.001f)
  @Test fun fractionUnknown() {
    assertNull(Cards.usedFraction(ContextInfo(headroom = "183,800 tokens")))
    assertNull(Cards.usedFraction(ContextInfo(inUse = "41,200 tokens")))
  }
  @Test fun tokensParse() {
    assertEquals(41200.0, Cards.tokens("41,200 tokens"))
    assertEquals(1_200_000.0, Cards.tokens("1.2M"))
  }
  @Test fun receiptTexts() {
    assertEquals("\u2713", receiptText(Receipt.SENT)?.first)
    assertEquals("\u2713\u2713", receiptText(Receipt.DELIVERED)?.first)
    assertEquals("sending", receiptText(Receipt.SENDING)?.first)
    assertEquals("NOT SENT", receiptText(Receipt.FAILED)?.first)
    assertEquals("! delivery warning", receiptText(Receipt.WARNING)?.first)
    assertNull(receiptText(Receipt.NONE))
  }
}
