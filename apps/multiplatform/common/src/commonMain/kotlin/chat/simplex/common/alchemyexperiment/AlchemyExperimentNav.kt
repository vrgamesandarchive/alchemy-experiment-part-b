package chat.simplex.common.alchemyexperiment

import androidx.compose.runtime.mutableStateOf

/**
 * ALCHEMY EXPERIMENT: which start screen is showing. The app always opens on ALCHEMY EXPERIMENT home
 * (accepted default), so this is not saved. true = the stock SimpleX chat list.
 */
object AlchemyExperimentNav {
  val showStock = mutableStateOf(false)
}

/** ALCHEMY EXPERIMENT: the agent chat open in the ALCHEMY EXPERIMENT chat view (stock chat id like "@12"), or null. Not saved. */
object AlchemyExperimentAgentNav {
  val openChat = mutableStateOf<String?>(null)
}
