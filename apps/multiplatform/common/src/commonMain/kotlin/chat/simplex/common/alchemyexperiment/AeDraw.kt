package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.views.helpers.getBitmapFromUri
import java.net.URI

/** Pre-alpha 420: one freehand pen stroke. Points are 0..1 of the photo's width and height. [color] is ARGB. */
data class AeStroke(val color: Int, val points: List<Pair<Float, Float>>)

/** Pre-alpha 420: pen marks on a camera photo, made on the capture preview before sending. */
object AeDraw {
  val COLORS = listOf(
    "RED" to 0xFFFF2020.toInt(),
    "YELLOW" to 0xFFFFD600.toInt(),
    "GREEN" to 0xFF00C853.toInt(),
    "BLUE" to 0xFF2979FF.toInt(),
    "WHITE" to 0xFFFFFFFF.toInt(),
    "BLACK" to 0xFF000000.toInt(),
  )
  /** Stroke width as a fraction of the photo's shorter side (one sensible size). */
  const val WIDTH_FRACTION = 0.008f

  val strokes = mutableStateListOf<AeStroke>()
  val color = mutableStateOf(COLORS[0].second)

  fun reset() { strokes.clear(); color.value = COLORS[0].second }
  fun undo() { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1) }
  fun clear() { strokes.clear() }

  /** The marked-up photo flattened at full resolution, or null when nothing was drawn (send the original). */
  fun flatten(uri: URI): URI? = if (strokes.isEmpty()) null else aeFlattenMarks(uri, strokes.toList())
  fun deleteMarked(uri: URI) = aeDeleteMarked(uri)
}

/** Writes the photo with [strokes] drawn on it to a new temp file and returns it, or null on failure. */
expect fun aeFlattenMarks(uri: URI, strokes: List<AeStroke>): URI?
expect fun aeDeleteMarked(uri: URI)

/** Pre-alpha 420: the camera photo shown large above the pending row, with the pen tools under it. */
@Composable
fun AeCameraReview(p: AePending) {
  val bmp: ImageBitmap? = remember(p.uri) { runCatching { getBitmapFromUri(p.uri, false) }.getOrNull() }
    ?: remember(p.preview) { p.preview?.takeIf { it.isNotEmpty() }?.let { runCatching { chat.simplex.common.platform.base64ToBitmap(it) }.getOrNull() } }
  if (bmp == null) return
  val aspect = bmp.width.toFloat() / bmp.height.toFloat()
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      val maxH = 320.dp
      val w = if (maxWidth / aspect <= maxH) maxWidth else maxH * aspect
      val h = w / aspect
      Box(Modifier.size(w, h).background(Color.Black)) {
        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        val current = remember { mutableStateListOf<Pair<Float, Float>>() }
        Canvas(
          Modifier.fillMaxSize().pointerInput(p.uri) {
            detectDragGestures(
              onDragStart = { o -> current.clear(); current.add(norm(o, size.width, size.height)) },
              onDrag = { change, _ -> change.consume(); current.add(norm(change.position, size.width, size.height)) },
              onDragEnd = {
                if (current.isNotEmpty()) AeDraw.strokes.add(AeStroke(AeDraw.color.value, current.toList()))
                current.clear()
              },
              onDragCancel = { current.clear() }
            )
          }
        ) {
          val sw = (if (size.width < size.height) size.width else size.height) * AeDraw.WIDTH_FRACTION * 1.5f
          val all = AeDraw.strokes + (if (current.isNotEmpty()) listOf(AeStroke(AeDraw.color.value, current.toList())) else emptyList())
          for (s in all) {
            val c = Color(s.color)
            if (s.points.size == 1) {
              drawCircle(c, sw / 2f, Offset(s.points[0].first * size.width, s.points[0].second * size.height))
            } else if (s.points.size > 1) {
              val path = Path()
              path.moveTo(s.points[0].first * size.width, s.points[0].second * size.height)
              for (i in 1 until s.points.size) path.lineTo(s.points[i].first * size.width, s.points[i].second * size.height)
              drawPath(path, c, style = DrawStroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
          }
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      for ((_, argb) in AeDraw.COLORS) {
        val sel = AeDraw.color.value == argb
        Box(
          Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).background(Color(argb))
            .border(if (sel) 3.dp else 1.dp, if (sel) Ae.Text else Ae.Line, RoundedCornerShape(13.dp))
            .clickable { AeDraw.color.value = argb }
        )
      }
      Spacer(Modifier.weight(1f))
      AeButton("UNDO") { AeDraw.undo() }
      AeButton("CLEAR") { AeDraw.clear() }
    }
  }
}

private fun norm(o: Offset, w: Int, h: Int): Pair<Float, Float> =
  (if (w > 0) (o.x / w).coerceIn(0f, 1f) else 0f) to (if (h > 0) (o.y / h).coerceIn(0f, 1f) else 0f)
