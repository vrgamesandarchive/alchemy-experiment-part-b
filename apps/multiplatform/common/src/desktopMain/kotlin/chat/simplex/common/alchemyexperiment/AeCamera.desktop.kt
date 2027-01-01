package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.Composable
import java.net.URI

actual val aeCameraAvailable: Boolean = false

@Composable
actual fun rememberAeCameraLauncher(onResult: (URI?) -> Unit): () -> Unit = { onResult(null) }

actual fun aeSaveCameraPhotoToGallery(uri: URI) { }

actual fun aeDeleteCameraTemp(uri: URI) { }
