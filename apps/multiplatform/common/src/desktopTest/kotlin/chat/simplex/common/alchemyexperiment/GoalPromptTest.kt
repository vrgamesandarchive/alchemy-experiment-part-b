package chat.simplex.common.alchemyexperiment

import kotlin.test.*

/** M7c: the real agent reply (goal prompt in a ``` block) that M7b hid and drew without a code box. */
object GoalPromptSample {
  val text = """Here's a goal prompt you can paste:

```
/goal Fix the emoji-search results grid height in commandboard-v3.

Context: the emoji-search window-resize bug is already fixed (the Search
toggle now calls mLatinIME.startShowingInputView(true) and the popup pager
is GONE when there's no adapter, so the empty-query state shows the search
bar + full QWERTY). The remaining defect: when search results are shown, the
results grid (popup_results_pager) measures to ~600px (the recents template
height) and pushes the QWERTY keyboard off-screen, so after typing one
character the user can't type more into the query. The M7 design requires the
main keyboard + command row to stay visible while the grid is shown.

Root cause: the search grid pages are DynamicGridKeyboards built from the
recents template (kbd_emoji_recents.xml); their mOccupiedHeight is the
template's full grid height, so the page measures ~600px even when only 1-2
rows of keys are actually drawn.

Task:
1. Make the search grid page height track its actual content (the rows of
   keys actually present on the page), not the recents template height, so the
   popup = search bar + grid stays compact and the QWERTY stays visible below
   it. Prefer the smallest change that does this (e.g. size the grid page to
   the real row count, or cap the page to a fixed small height) — do not
   change the emoji palettes page height, which is correct.
2. Keep the existing instrumentation log in startEmojiSearchMode for the gate.

Gate (must actually pass):
- ./gradlew assembleDebug --offline --no-daemon BUILD SUCCESSFUL.
- Emulator (heliplex_m2, emulator-5554, KVM, headless): focus the Settings
  search field, tap Emoji, tap the Search toggle → verify the search bar +
  full QWERTY are both visible (empty query). Type one or two letters →
  verify the results grid AND the QWERTY are both visible (grid compact,
  keyboard not clipped). Tap Done → verify it returns to the normal QWERTY.
  Capture the a11y dump + screenshots for each state.
- Verify the post-layout log shows popupH = search bar + compact grid (NOT
  672) and mainFrameH = popup + QWERTY, with the window/content sized so the
  QWERTY is on-screen.

Report the exact measurements (popupH, mainFrameH, pager height, window
bounds) for the empty-query and with-results states, plus the screenshots.
```

A couple of notes on what it encodes:
- It scopes the fix to the search grid only (the palettes page is correct and must not regress).
- It keeps the window-resize fix as the baseline so the gate tests the *combined* state.
- It makes the gate check both the empty-query and with-results states, since the with-results case is where the QWERTY currently disappears.
- It asks for the exact numbers + screenshots, matching how we've been verifying.

Want me to tighten it (e.g. pin the exact grid-row target like "max 2 rows") or leave the implementation open?"""
}

class GoalPromptTest {
  private val t0 = 1_700_000_000_000L
  private val p = AgentParsers.forSeat(Seat.AGENT1)
  private val code get() = MsgParts.split(GoalPromptSample.text).filterIsInstance<MsgPart.Code>()

  @Test fun notAContextReply() {
    assertFalse(p.looksLikeContext(GoalPromptSample.text))
    assertEquals(MsgKind.IMPORTANT, p.classify(GoalPromptSample.text, sent = false))
    assertEquals(MsgKind.IMPORTANT, p.classify(GoalPromptSample.text, sent = false, afterCommand = true))
  }
  @Test fun shownWithImportantOnOrOff() {
    for (afterCtx in listOf(false, true)) {
      val items = (if (afterCtx) listOf(RawMsg(1, true, "/context", t0)) else emptyList()) + RawMsg(2, false, GoalPromptSample.text, t0 + 60_000)
      val d = Digest.build(items, p, t0 + 120_000)
      for (imp in listOf(true, false)) {
        val shown = Digest.rows(d.msgs).filterIsInstance<ChatRow.Msg>().map { it.m.id }
        assertTrue(2L in shown, "afterCtx=$afterCtx importantOnly=$imp")
      }
      assertNull(d.context, "no card stats from this reply")
    }
  }
  @Test fun oneCodeBlockStartingWithGoal() {
    assertEquals(1, code.size)
    assertTrue(code[0].text.startsWith("/goal Fix the emoji-search results grid height in commandboard-v3."))
    assertTrue(code[0].text.endsWith("plus the screenshots."))
    val parts = MsgParts.split(GoalPromptSample.text)
    assertEquals(MsgPart.Plain("Here's a goal prompt you can paste:"), parts.first())
    assertTrue(parts.last() is MsgPart.Plain && parts.last().text.startsWith("A couple of notes"))
  }
  @Test fun crlfAndIndentedFence() {
    val crlf = GoalPromptSample.text.replace("\n", "\r\n")
    assertEquals(code, MsgParts.split(crlf).filterIsInstance<MsgPart.Code>())
    val r = MsgParts.split("Paste:\n  ```text\n  /goal x\n  ```\nok")
    assertEquals("/goal x", r.filterIsInstance<MsgPart.Code>().single().text.trim())
  }
  @Test fun contextReplyStillDetected() {
    val ctx = "📊 Context\nModel: coder\nWindow: 225K tokens\nIn use: 41,200 tokens (18%)\nHeadroom: 183,800 tokens"
    assertTrue(p.looksLikeContext(ctx))
    assertTrue(p.looksLikeContext("**Context**\n- **Context window:** 225K\n- **Used:** 41K (18%)\n- **Headroom:** 184K"))
  }
}
