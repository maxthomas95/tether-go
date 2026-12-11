package com.tether.go.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.go.session.AttentionQueue
import com.tether.go.session.SessionStatus
import com.tether.go.session.SessionUiModel
import com.tether.go.ui.theme.LocalTetherTheme

/**
 * Sessions in the order the switcher offers them: the attention queue first
 * (longest waiting at the top), then everything else in list order.
 */
fun switcherOrder(sessions: List<SessionUiModel>): List<SessionUiModel> {
  val waiting = AttentionQueue.waiting(sessions)
  val waitingIds = waiting.mapTo(HashSet()) { it.session.id }
  return waiting + sessions.filterNot { it.session.id in waitingIds }
}

/**
 * The phone's version of desktop Tether's Ctrl+P switcher: a bottom sheet
 * within thumb reach on the cover screen. [disabledIds] are shown but cannot
 * be picked (for example the session already in the other pane).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionSwitcherSheet(
  title: String,
  sessions: List<SessionUiModel>,
  currentId: String?,
  onPick: (String) -> Unit,
  onDismiss: () -> Unit,
  disabledIds: Set<String> = emptySet(),
  onNewSession: (() -> Unit)? = null,
) {
  val theme = LocalTetherTheme.current
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = theme.bgSidebar,
    contentColor = theme.textPrimary,
  ) {
    Text(
      text = title,
      color = theme.textSecondary,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
    LazyColumn(
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(switcherOrder(sessions), key = { it.session.id }) { model ->
        SwitcherRow(
          model = model,
          current = model.session.id == currentId,
          enabled = model.session.id !in disabledIds,
          onClick = { onPick(model.session.id) },
        )
      }
      if (onNewSession != null) {
        item(key = "new-session") {
          Text(
            text = "+  New session",
            color = theme.accent,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable(onClick = onNewSession)
              .padding(horizontal = 12.dp, vertical = 14.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SwitcherRow(
  model: SessionUiModel,
  current: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  val session = model.session
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(if (current) theme.bgActive else theme.bgSidebar)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    StatusDot(status = model.status, size = 10.dp)
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = session.label,
        color = if (enabled) theme.textPrimary else theme.textMuted,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = listOfNotNull(session.workingDir, session.endpointLabel).joinToString(" · "),
        color = theme.textMuted,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    when {
      current -> RowTag("here", theme.textMuted)
      !enabled -> RowTag("in other pane", theme.textMuted)
      model.status == SessionStatus.Waiting -> RowTag("waiting", theme.statusWaiting)
    }
    CliToolChip(cliTool = session.cliTool, customBinary = session.customBinary)
  }
}

@Composable
private fun RowTag(text: String, color: androidx.compose.ui.graphics.Color) {
  Text(text = text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
