package chat.simplex.common.alchemyexperiment

/**
 * Pre-alpha 417: links in agent chat messages. Pure, unit-tested.
 * Finds http://, https:// and www. links. Trailing sentence punctuation is not part of the link.
 */
object MsgLinks {
  data class Link(val range: IntRange, val url: String)

  private val re = Regex("""(?i)(?<![\w@/.])((https?://|www\.)[^\s<>"'`]+)""")
  private const val TRAIL = ".,;:!?"

  fun find(text: String): List<Link> {
    val out = ArrayList<Link>()
    for (m in re.findAll(text)) {
      var s = m.value
      // drop trailing punctuation, and a closing bracket that has no opening one inside the link
      while (s.isNotEmpty()) {
        val c = s.last()
        val drop = c in TRAIL ||
          (c == ')' && s.count { it == '(' } < s.count { it == ')' }) ||
          (c == ']' && s.count { it == '[' } < s.count { it == ']' })
        if (!drop) break
        s = s.dropLast(1)
      }
      val bare = s.substringAfter("://", s)
      if (bare.isEmpty() || !bare.any { it.isLetterOrDigit() }) continue
      val url = if (s.startsWith("www.", ignoreCase = true)) "https://$s" else s
      out += Link(m.range.first until (m.range.first + s.length), url)
    }
    return out
  }
}
