package chat.simplex.common.views

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import chat.simplex.common.alchemyexperiment.AlchemyExperimentSpinner

@Composable
fun SplashView(nonTransparent: Boolean = false) {
  Surface(
    Modifier
      .fillMaxSize(),
    color = if (nonTransparent) MaterialTheme.colors.background.copy(1f) else MaterialTheme.colors.background,
    contentColor = LocalContentColor.current
  ) {
    // ALCHEMY EXPERIMENT: launch screen is the ALCHEMY EXPERIMENT logo spinning counterclockwise
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      AlchemyExperimentSpinner(Modifier.size(160.dp))
    }
  }
}
