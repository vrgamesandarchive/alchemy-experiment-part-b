package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** M8: the /context gate (every other message shows), seat migration (modelSwitch help parsing was dropped in M9). */
class M8Test {
  private val s = 1_000L
  private val t0 = 1_700_000_000_000L
  private val p = AgentParsers.forSeat(Seat.AGENT1)
  private val ctxReply = "📊 Context\nModel: coder\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens"
  private fun rcv(id: Long, at: Long, text: String) = RawMsg(id, false, text, t0 + at)
  private fun snd(id: Long, at: Long, text: String, failed: Boolean = false) = RawMsg(id, true, text, t0 + at, failed = failed)
  private fun shown(vararg m: RawMsg) = Digest.rows(Digest.build(m.toList(), p, t0 + 30 * 60 * s).msgs).map { (it as ChatRow.Msg).m.id }

  @Test fun onlyContextGated() {
    assertEquals(listOf(1L, 2L, 5L, 6L, 7L, 8L, 9L, 10L), shown(
      snd(1, 0, "Start item 4"), rcv(2, 5 * s, "On it."), snd(3, 10 * s, "/context"), rcv(4, 12 * s, ctxReply),
      rcv(5, 30 * s, "Done with item 4."), snd(6, 40 * s, "/new"), rcv(7, 42 * s, "✨ Session reset! Starting fresh."),
      rcv(8, 50 * s, "⏳ Working — 1 min — iteration 3/200"), rcv(9, 55 * s, "Let me verify the files ..."),
      snd(10, 60 * s, "hswap status"),
    ))
  }
  @Test fun narrationAndStatusShownForAgent4Too() {
    val d = Digest.build(listOf(rcv(1, 0, "Let me check the diff ..."), rcv(2, s, "⏳ Working — 2 min — iteration 9/200")), AgentParsers.forSeat(Seat.AGENT4), t0 + 60 * s)
    assertEquals(2, Digest.rows(d.msgs).size)
    assertTrue(Digest.rows(d.msgs).all { it is ChatRow.Msg })
  }
  @Test fun failedContextStillShows() {
    assertEquals(listOf(1L, 2L), shown(snd(1, 0, "/context", failed = true), rcv(2, 20 * s, "Unrelated short answer")))
  }
  @Test fun oneGateForNow() = assertEquals(1, Digest.chatGates.size)

  @Test fun seatsOrderAndLabels() =
    assertEquals(listOf("AGENT 1", "AGENT 2", "AGENT 3", "AGENT 4", "AGENT 5"), Seat.values().map { it.label })
  @Test fun migrateAgent() = assertEquals(mapOf(Seat.AGENT1 to "@1"), SeatMigration.plan(mapOf("OLDSEAT_A" to "@1", "AGENT4" to "@2", "OLDSEAT" to "@3"), emptyMap()))
  @Test fun migrateKeepsExistingAgent1() = assertTrue(SeatMigration.plan(mapOf("OLDSEAT_A" to "@1"), mapOf("AGENT1" to "@9")).isEmpty())
  @Test fun migrateNothing() {
    assertTrue(SeatMigration.plan(emptyMap(), emptyMap()).isEmpty())
    assertTrue(SeatMigration.plan(mapOf("OLDSEAT" to "@3"), emptyMap()).isEmpty())
  }
}
