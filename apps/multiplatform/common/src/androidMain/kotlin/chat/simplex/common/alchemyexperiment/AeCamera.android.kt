package chat.simplex.common.alchemyexperiment

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import chat.simplex.common.helpers.toURI
import chat.simplex.common.platform.androidAppContext
import chat.simplex.common.views.helpers.launchWithFallback
import chat.simplex.common.views.helpers.rememberCameraLauncher
import chat.simplex.common.views.helpers.rememberPermissionLauncher
import java.io.File
import java.net.URI

actual val aeCameraAvailable: Boolean = true

@Composable
actual fun rememberAeCameraLauncher(onResult: (URI?) -> Unit): () -> Unit {
  val camera = rememberCameraLauncher { uri: Uri? -> onResult(uri?.toURI()) }
  val permission = rememberPermissionLauncher { granted: Boolean -> if (granted) camera.launchWithFallback() else onResult(null) }
  return {
    if (ContextCompat.checkSelfPermission(androidAppContext, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camera.launchWithFallback()
    else permission.launch(Manifest.permission.CAMERA)
  }
}

/** The private temp file behind a camera photo URI (FileProvider over tmpDir), or null if the URI is not one of ours. */
private fun tempFile(uri: URI): File? {
  val name = uri.path?.substringAfterLast('/') ?: return null
  // Pre-alpha 420: oromark-*.jpg is the marked-up copy of a camera photo
  if (!((name.startsWith("image") && name.endsWith(".bmp")) || (name.startsWith("oromark-") && name.endsWith(".jpg")))) return null
  val f = File(chat.simplex.common.platform.tmpDir, name)
  return if (f.exists()) f else null
}

actual fun aeSaveCameraPhotoToGallery(uri: URI) {
  try {
    val f = tempFile(uri) ?: return
    val values = ContentValues()
    values.put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
    values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
    values.put(MediaStore.MediaColumns.DISPLAY_NAME, "ALCHEMY_" + System.currentTimeMillis() + ".jpg")
    // Pre-alpha 420: keep gallery copies in Pictures/Alchemy Experiment (Android 10+)
    if (android.os.Build.VERSION.SDK_INT >= 29) values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Alchemy Experiment")
    val dst = androidAppContext.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
    androidAppContext.contentResolver.openOutputStream(dst)?.use { out -> f.inputStream().use { it.copyTo(out) } }
  } catch (e: Throwable) { }
}

actual fun aeDeleteCameraTemp(uri: URI) {
  try { tempFile(uri)?.delete() } catch (e: Throwable) { }
}
