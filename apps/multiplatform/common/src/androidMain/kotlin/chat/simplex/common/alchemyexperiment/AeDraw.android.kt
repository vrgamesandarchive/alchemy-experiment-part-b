package chat.simplex.common.alchemyexperiment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import chat.simplex.common.platform.tmpDir
import java.io.File
import java.net.URI

/** Decodes the camera photo at full resolution, turned the way it is shown (EXIF orientation). */
private fun decodeFull(f: File): Bitmap? {
  val bmp = if (Build.VERSION.SDK_INT >= 28) {
    try {
      android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, _, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true }
    } catch (e: Throwable) { null }
  } else null
  if (bmp != null) return bmp.copy(Bitmap.Config.ARGB_8888, true)
  val raw = BitmapFactory.decodeFile(f.absolutePath) ?: return null
  val o = try { ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } catch (e: Throwable) { ExifInterface.ORIENTATION_NORMAL }
  val m = Matrix()
  when (o) {
    ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
    ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
    ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
    else -> return raw.copy(Bitmap.Config.ARGB_8888, true)
  }
  return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).copy(Bitmap.Config.ARGB_8888, true)
}

actual fun aeFlattenMarks(uri: URI, strokes: List<AeStroke>): URI? {
  return try {
    val name = uri.path?.substringAfterLast('/') ?: return null
    val src = File(tmpDir, name)
    if (!src.exists()) return null
    val bmp = decodeFull(src) ?: return null
    val canvas = Canvas(bmp)
    val short = if (bmp.width < bmp.height) bmp.width else bmp.height
    val sw = (short * AeDraw.WIDTH_FRACTION * 1.5f).coerceAtLeast(2f)
    for (s in strokes) {
      val paint = Paint(Paint.ANTI_ALIAS_FLAG)
      paint.color = s.color
      paint.style = Paint.Style.STROKE
      paint.strokeWidth = sw
      paint.strokeCap = Paint.Cap.ROUND
      paint.strokeJoin = Paint.Join.ROUND
      if (s.points.size == 1) {
        paint.style = Paint.Style.FILL
        canvas.drawCircle(s.points[0].first * bmp.width, s.points[0].second * bmp.height, sw / 2f, paint)
      } else if (s.points.size > 1) {
        val path = android.graphics.Path()
        path.moveTo(s.points[0].first * bmp.width, s.points[0].second * bmp.height)
        for (i in 1 until s.points.size) path.lineTo(s.points[i].first * bmp.width, s.points[i].second * bmp.height)
        canvas.drawPath(path, paint)
      }
    }
    val out = File.createTempFile("oromark-", ".jpg", tmpDir)
    out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    out.toURI()
  } catch (e: Throwable) { null }
}

actual fun aeDeleteMarked(uri: URI) {
  try {
    val name = uri.path?.substringAfterLast('/') ?: return
    if (name.startsWith("oromark-")) File(tmpDir, name).delete()
  } catch (e: Throwable) { }
}
