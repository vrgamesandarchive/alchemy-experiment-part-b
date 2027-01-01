package chat.simplex.common.alchemyexperiment

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import chat.simplex.common.model.Chat
import chat.simplex.common.model.ChatModel
import chat.simplex.common.model.ChatController.appPrefs
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.chat.topPaddingToContent
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource

/** ALCHEMY EXPERIMENT: entry row above the chat list that opens the reorder screen. */
@Composable
fun ReorderChatsEntry() {
  Row(
    Modifier
      .fillMaxWidth()
      .clickable { ModalManager.start.showModalCloseable { close -> ChatReorderView(close) } }
      .padding(horizontal = DEFAULT_PADDING, vertical = 6.dp),
    horizontalArrangement = Arrangement.End,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(painterResource(MR.images.ic_drag_handle), null, Modifier.size(18.dp), tint = MaterialTheme.colors.primary)
    Spacer(Modifier.width(6.dp))
    Text("Reorder chats", color = MaterialTheme.colors.primary, style = MaterialTheme.typography.body2)
  }
}

/** ALCHEMY EXPERIMENT: full list of chats; long-press a row and drag it. The order is saved at once. */
@Composable
fun ChatReorderView(close: () -> Unit) {
  val rhId = ChatModel.currentRemoteHost.value?.remoteHostId
  val items = remember {
    mutableStateOf(
      ChatOrderStore.sorted(
        ChatModel.chats.value.filter { it.remoteHostId == rhId && !it.chatInfo.chatDeleted && !it.chatInfo.contactCard }
      )
    )
  }
  val oneHandUI = remember { appPrefs.oneHandUI.state }
  val listState = LocalAppBarHandler.current?.listState ?: rememberLazyListState()
  val dragDropState = rememberDragDropState(listState) { from, to ->
    // index 0 is the header row
    val f = from - 1
    val t = to - 1
    if (f >= 0 && t >= 0 && f < items.value.size && t < items.value.size) {
      items.value = items.value.toMutableList().apply { add(t, removeAt(f)) }
      ChatOrderStore.saveOrder(rhId, items.value.map { it.id })
    }
  }
  val topPaddingToContent = topPaddingToContent(false)
  LazyColumnWithScrollBar(
    Modifier.dragContainer(dragDropState),
    state = listState,
    contentPadding = PaddingValues(
      top = if (oneHandUI.value) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else topPaddingToContent,
      bottom = if (oneHandUI.value) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + AppBarHeight * fontSizeSqrtMultiplier else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    )
  ) {
    item {
      Column {
        AppBarTitle("Reorder chats")
        Text(
          "Long-press a chat and drag it up or down. The order is saved right away and stays fixed when new messages arrive. New chats appear at the top. Tap Back when done.",
          Modifier.padding(start = DEFAULT_PADDING, end = DEFAULT_PADDING, bottom = 12.dp),
          color = MaterialTheme.colors.secondary
        )
      }
    }
    itemsIndexed(items.value, key = { _, c -> c.remoteHostId to c.id }) { index, chat ->
      DraggableItem(dragDropState, index + 1) { isDragging ->
        val elevation by animateDpAsState(if (isDragging) 4.dp else 0.dp)
        Card(elevation = elevation, backgroundColor = if (isDragging) MaterialTheme.colors.surface else Color.Unspecified) {
          Column {
            Row(
              Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = DEFAULT_PADDING, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              ChatInfoImage(chat.chatInfo, size = 40.dp)
              Spacer(Modifier.width(12.dp))
              Text(chat.chatInfo.chatViewName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
              Icon(painterResource(MR.images.ic_drag_handle), null, Modifier.size(22.dp), tint = MaterialTheme.colors.secondary)
            }
            Divider(Modifier.padding(start = DEFAULT_PADDING))
          }
        }
      }
    }
  }
}
