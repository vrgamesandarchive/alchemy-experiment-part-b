package chat.simplex.common.alchemyexperiment

import kotlin.test.*

class Draw420Test {
  @Test fun undoAndClear() {
    AeDraw.reset()
    assertEquals(AeDraw.COLORS[0].second, AeDraw.color.value, "red is the default")
    assertNull(AeDraw.flatten(java.net.URI("file:///tmp/image1.bmp")), "nothing drawn: original is sent")
    AeDraw.strokes.add(AeStroke(AeDraw.color.value, listOf(0.1f to 0.1f, 0.2f to 0.2f)))
    AeDraw.color.value = AeDraw.COLORS[3].second
    AeDraw.strokes.add(AeStroke(AeDraw.color.value, listOf(0.5f to 0.5f)))
    assertEquals(2, AeDraw.strokes.size)
    AeDraw.undo()
    assertEquals(1, AeDraw.strokes.size)
    assertEquals(AeDraw.COLORS[0].second, AeDraw.strokes[0].color)
    AeDraw.clear()
    assertTrue(AeDraw.strokes.isEmpty())
    AeDraw.undo()
    assertTrue(AeDraw.strokes.isEmpty(), "undo on empty is safe")
  }

  @Test fun photoOnlyOnPreview() {
    val src = java.io.File("src/commonMain/kotlin/chat/simplex/common/alchemyexperiment/AeAttachView.kt").readText()
    assertTrue(src.contains("if (p.fromCamera && p.kind == PendingKind.IMAGE) AeCameraReview(p)"))
    assertTrue(src.contains("if (p.fromCamera && p.kind == PendingKind.IMAGE) {"))
    assertTrue(src.contains("Text(\"Save locally\""))
  }
}
