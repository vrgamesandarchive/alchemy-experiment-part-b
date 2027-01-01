package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** M10 (pre-alpha): home shows only the Agent and Agent 3 cards. The other seats stay defined, so saved settings keep working. */
class M10Test {
  @Test fun homeShowsOnlyAgentAndAgent3() {
    assertEquals(listOf(Seat.AGENT1, Seat.AGENT3), PreAlphaSeats)
  }
  @Test fun otherSeatsStillExist() {
    assertEquals(listOf(Seat.AGENT1, Seat.AGENT2, Seat.AGENT3, Seat.AGENT4, Seat.AGENT5), Seat.values().toList())
  }
}
