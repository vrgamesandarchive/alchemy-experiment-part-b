package chat.simplex.common.alchemyexperiment

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.isInDarkTheme
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource

// ALCHEMY EXPERIMENT: one full counterclockwise turn of the logo, in milliseconds
private const val TURN_MS = 1200

/** The ALCHEMY EXPERIMENT logo spinning counterclockwise. Used for the splash and every loading spinner. */
@Composable
fun AlchemyExperimentSpinner(modifier: Modifier = Modifier, defaultSize: Dp = 36.dp) {
  val transition = rememberInfiniteTransition(label = "alchemyexperimentSpin")
  val angle by transition.animateFloat(
    initialValue = 0f,
    targetValue = -360f,
    animationSpec = infiniteRepeatable(tween(TURN_MS, easing = LinearEasing)),
    label = "alchemyexperimentAngle"
  )
  // The logo is a black ring: on dark themes give it a white round backing so it stays visible
  val backing = if (isInDarkTheme()) Modifier.background(Color.White, CircleShape) else Modifier
  Image(
    painterResource(MR.images.alchemy_experiment_logo),
    contentDescription = null,
    modifier = modifier
      .defaultMinSize(defaultSize, defaultSize)
      .aspectRatio(1f)
      .graphicsLayer { rotationZ = angle }
      .then(backing)
  )
}

/**
 * Drop-in replacement for an indeterminate CircularProgressIndicator.
 * Size comes from [modifier]; color and strokeWidth are accepted and ignored.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AlchemyExperimentProgressIndicator(modifier: Modifier = Modifier, color: Color = Color.Unspecified, strokeWidth: Dp = 0.dp) {
  AlchemyExperimentSpinner(modifier)
}
