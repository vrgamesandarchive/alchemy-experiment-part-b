package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** Pre-alpha 418: a real agent /context reply (sample from 2026-12-25). */
class Fixes418Test {
  private val parser = AgentParsers.forSeat(Seat.AGENT1)

  private val reply = """
🧠 **Context Window**

Model: `coder`
Window: 921,600 tokens
In use: 90,209 / 921,600 (10%)
██░░░░░░░░░░░░░░░░░░░░░░
Headroom to limit: 831,391 tokens

Auto-compresses at: 783,360 (85%) — 693,151 to go
Compressions this session: 0

Session totals (cumulative across 39 API calls)
Input 282,902 · Output 24,926 · Reasoning 14,104
Total billed: 2,780,344
_Throughput, not context size — each call re-sends the window above._

Estimated usage by category
■ System prompt        ~    5,700 tokens ~  0.6%
...
· Free space           ~  829,763 tokens ~ 90.0%

Context window: 90,209 / 921,600 tokens (10%)
Source: provider usage; category counts are local estimates.
Prompt cache: warm until 11:46 (10m 4s left; 30m, declared). Tier: 5m until the 5-minute cache first expires, then 1h.

Use /context all for per-skill and per-toolset costs.
""".trim('\n')

  private fun checkReal(text: String) {
    val c = parser.parseContext(text)
    println("Fixes418 parsed: " + c.copy(raw = ""))
    println("Fixes418 label: " + ContextBarText.label(c) + " fraction: " + ContextBarText.fraction(c))
    assertEquals("coder", c.model)
    assertEquals("921,600 tokens", c.window)
    assertEquals("90,209 / 921,600 (10%)", c.inUse)
    assertEquals(90209.0, Cards.tokens(c.inUse!!)!!, 0.0)
    assertEquals(921600.0, Cards.tokens(c.window!!)!!, 0.0)
    assertEquals("10%", c.percent)
    assertEquals("831,391 tokens", c.headroom)
    assertEquals("85%", c.compressAt)
    assertEquals("693,151", c.untilCompress)
    assertEquals("0", c.compressions)
    assertNull(c.lastFreed)
    assertEquals(783360.0, ContextBarText.compressPoint(c)!!, 0.001)
    assertEquals("693k left", ContextBarText.label(c))
    assertEquals((90209.0 / 783360.0).toFloat(), ContextBarText.fraction(c)!!, 0.0001f)
    assertTrue(parser.looksLikeContext(text))
    val d = Digest.build(listOf(RawMsg(1, false, text, 1_700_000_000_000L)), parser, 1_700_000_000_000L)
    assertEquals("693k left", ContextBarText.label(Cards.build(d, null, 0, 1_700_000_000_000L).context))
  }

  @Test fun realReply() = checkReal(reply)

  @Test fun cacheLineBeforeAutoCompress() {
    val lines = reply.lines().toMutableList()
    val cache = lines.first { it.startsWith("Prompt cache:") }
    lines.remove(cache)
    lines.add(lines.indexOfFirst { it.startsWith("Auto-compresses at:") }, cache)
    checkReal(lines.joinToString("\n"))
    // the cache line at the very top changes nothing either
    lines.remove(cache)
    lines.add(0, cache)
    checkReal(lines.joinToString("\n"))
    checkReal(lines.joinToString("\n").replace("11:46", "04:35"))
  }

  @Test fun noAutoCompressFallsBackToMaxContext() {
    val text = reply.lines().filterNot { it.startsWith("Auto-compresses at:") }.joinToString("\n")
    val moved = text.lines().let { l -> (l.filter { it.startsWith("Prompt cache:") } + l.filterNot { it.startsWith("Prompt cache:") }).joinToString("\n") }
    for (t in listOf(text, moved)) {
      val c = parser.parseContext(t)
      assertEquals("921,600 tokens", c.window)
      assertEquals("90,209 / 921,600 (10%)", c.inUse)
      assertNull(c.compressAt)
      assertNull(c.untilCompress)
      assertEquals("831k left", ContextBarText.label(c))
      assertEquals(0.10f, ContextBarText.fraction(c)!!, 0.001f)
    }
  }

  @Test fun timesAndDurationsAreNeverTokensLeft() {
    val base = "Context\nWindow: 921,600 tokens\nIn use: 90,209 / 921,600 (10%)\nHeadroom to limit: 831,391 tokens\n"
    for (bad in listOf("04:35", "10m 4s", "4s", "10m", "10 min")) {
      val c = parser.parseContext(base + "Auto-compresses at: 783,360 (85%) — $bad to go")
      assertNull(c.untilCompress, bad)
      // derived from the compression point instead
      assertEquals("693k left", ContextBarText.label(c))
    }
    val cached = parser.parseContext(base + "Prompt cache: auto-compress 12 to go")
    assertNull(cached.untilCompress)
    assertNull(cached.compressAt)
  }
}
