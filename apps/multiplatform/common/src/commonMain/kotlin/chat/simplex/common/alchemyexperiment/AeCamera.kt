package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.Composable
import java.net.URI

/** Pre-alpha 417: true on Android, where the phone camera can be opened. */
expect val aeCameraAvailable: Boolean

/** Returns a function that opens the camera (asking for camera permission first). The result is the photo, or null if cancelled. */
@Composable
expect fun rememberAeCameraLauncher(onResult: (URI?) -> Unit): () -> Unit

object AeCamera {
  /** Copies a camera photo to the phone gallery. Only called when "Save camera photos to gallery" is on. */
  fun saveToGallery(uri: URI) = aeSaveCameraPhotoToGallery(uri)

  /** Deletes the private temp file the camera wrote the photo to. */
  fun deleteTemp(uri: URI) = aeDeleteCameraTemp(uri)
}

expect fun aeSaveCameraPhotoToGallery(uri: URI)
expect fun aeDeleteCameraTemp(uri: URI)
