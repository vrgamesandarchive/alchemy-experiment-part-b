package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** M9: the text and fill of the context bar in the agent chat. Pure, unit-tested. */
object ContextBarText {
  const val PLACEHOLDER = "context: no data yet"

  private val pctRe = Regex("""(\d+(?:\.\d+)?)\s*%""")
  private val unitRe = Regex("""(?i)token|\d\s*[km]\b""")

  /** True when the text is only a percent ("81%"), with no token count. */
  private fun pctOnly(s: String) = s.contains('%') && !unitRe.containsMatchIn(s)

  /** Tokens of an in-use text without its percent part ("41,200 tokens (18%)" -> 41200). Null for a percent alone. */
  private fun usedTokens(s: String): Double? {
    val t = s.replace(Regex("""\(?\s*\d+(?:\.\d+)?\s*%\s*\)?"""), "")
    return if (t.any(Char::isDigit)) Cards.tokens(t) else null
  }

  /** Tokens still free: the headroom line, else window minus in use. Null when it can't be told. */
  fun headroomTokens(c: ContextInfo): Double? {
    c.headroom?.takeIf { !pctOnly(it) }?.let { Cards.tokens(it) }?.let { return it }
    val w = c.window?.let { Cards.tokens(it) } ?: return null
    val u = c.inUse?.let { usedTokens(it) } ?: return null
    return if (w >= u) w - u else null
  }

  /** Tokens in use: from the in-use text, else the percent of the window. Null when unknown. */
  private fun used(c: ContextInfo): Double? {
    c.inUse?.let { usedTokens(it) }?.let { return it }
    val w = c.window?.let { Cards.tokens(it) } ?: return null
    val pct = (c.percent ?: c.inUse)?.let { pctRe.find(it)?.groupValues?.get(1)?.toDoubleOrNull() } ?: return null
    return w * pct / 100.0
  }

  /** The auto-compress point in tokens: window times the "compress at" percent. Null when unknown. */
  fun compressPoint(c: ContextInfo): Double? {
    val pct = c.compressAt?.let { pctRe.find(it)?.groupValues?.get(1)?.toDoubleOrNull() }
    if (pct != null) {
      val w = c.window?.let { Cards.tokens(it) } ?: return null
      return if (pct > 0.0) w * pct / 100.0 else null
    }
    return c.compressAt?.let { Cards.tokens(it) }
  }

  /**
   * Pre-alpha 417: tokens left until auto-compression. The "until compress" line, else the compression point
   * minus tokens in use. Null when the reply gives no compression point (then the bar falls back to max context).
   */
  fun untilCompressTokens(c: ContextInfo): Double? {
    c.untilCompress?.takeIf { !pctOnly(it) && it.any(Char::isDigit) }?.let { Cards.tokens(it) }?.let { return it }
    val point = compressPoint(c) ?: return null
    val u = used(c) ?: return null
    return (point - u).coerceAtLeast(0.0)
  }

  /** Pre-alpha 417: how close to the compression point, 0..1. Null when it can't be told. */
  fun compressFraction(c: ContextInfo): Float? {
    val left = untilCompressTokens(c) ?: return null
    val point = compressPoint(c) ?: run {
      // no point known, but "until" is: point = used + left
      val u = used(c) ?: return null
      val p = u + left
      return if (p > 0.0) (u / p).toFloat().coerceIn(0f, 1f) else null
    }
    return ((point - left) / point).toFloat().coerceIn(0f, 1f)
  }

  /** How full, 0..1: toward the compression point when known (417), else the card's own number, else from headroom and window. */
  fun fraction(c: ContextInfo): Float? {
    compressFraction(c)?.let { return it }
    Cards.usedFraction(c)?.let { return it }
    val head = c.headroom
    if (head != null && pctOnly(head)) return pctRe.find(head)?.groupValues?.get(1)?.toFloatOrNull()?.let { (1f - it / 100f).coerceIn(0f, 1f) }
    val w = c.window?.let { Cards.tokens(it) } ?: return null
    val h = headroomTokens(c) ?: return null
    return if (w > 0.0) (1.0 - h / w).toFloat().coerceIn(0f, 1f) else null
  }

  /** "212k left", "8.4k left", "1.2M left", "81% left", or the placeholder when there is no usable data. */
  fun label(c: ContextInfo?): String {
    if (c == null || !c.found) return PLACEHOLDER
    // Pre-alpha 417: tokens left until the compression point, when the reply gives it
    untilCompressTokens(c)?.let { return tokensLeft(it) }
    val head = c.headroom
    if (head != null && pctOnly(head)) return pctRe.find(head)?.groupValues?.get(1)?.let { "$it% left" } ?: PLACEHOLDER
    headroomTokens(c)?.let { return tokensLeft(it) }
    fraction(c)?.let { return "${Math.round((1f - it) * 100)}% left" }
    return PLACEHOLDER
  }

  fun tokensLeft(n: Double): String = when {
    n >= 1_000_000 -> trim(n / 1_000_000) + "M left"
    n >= 10_000 -> "${Math.round(n / 1000)}k left"
    n >= 1_000 -> trim(n / 1000) + "k left"
    else -> "${Math.round(n)} left"
  }

  private fun trim(x: Double): String {
    val r = Math.round(x * 10) / 10.0
    return if (r == Math.floor(r)) r.toLong().toString() else r.toString()
  }
}

/** M9: fixed height of the context bar, so the chat layout never jumps. */
val AeContextBarHeight: Dp = 24.dp

/**
 * M9: a slim bar in the agent chat that fills with context used, with the headroom written inside it.
 * Pre-alpha 417: it counts down to the auto-compress point instead of max context, when the /context reply gives it.
 * Always the same size: with no data it is empty with a placeholder inside.
 */
@Composable
fun AeContextBar(ctx: ContextInfo?, modifier: Modifier = Modifier) {
  val label = ContextBarText.label(ctx)
  val frac = ctx?.let { ContextBarText.fraction(it) }
  val hasData = label != ContextBarText.PLACEHOLDER
  Box(
    modifier.fillMaxWidth().height(AeContextBarHeight).clip(RoundedCornerShape(2.dp)).background(Ae.Bg).border(1.dp, Ae.Faint, RoundedCornerShape(2.dp)),
    contentAlignment = Alignment.Center
  ) {
    if (frac != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(frac).background(Color(0xFF4A4A4A)))
    Text(label, color = if (hasData) Ae.Text else Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, fontWeight = if (hasData) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
