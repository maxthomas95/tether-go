package com.tether.go.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.go.session.SessionRuntimeInfo
import com.tether.go.session.SessionUiModel
import com.tether.go.session.sessionDetailRows
import com.tether.go.ui.theme.LocalTetherTheme
import com.tether.go.ui.theme.MonoLabel
import kotlinx.coroutines.delay

/**
 * Everything the app knows about how a session is launched and connected, on
 * one sheet. Values can be selected and copied. Environment variable values
 * are never shown (see [sessionDetailRows]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailsSheet(
  model: SessionUiModel,
  runtimeInfo: () -> SessionRuntimeInfo?,
  onDismiss: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  // Re-read the clock and the live facts while the sheet is open.
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(5_000)
      now = System.currentTimeMillis()
    }
  }
  val rows = remember(model, now) { sessionDetailRows(model, runtimeInfo(), now) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = theme.bgSidebar,
    contentColor = theme.textPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 16.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(status = model.status, modifier = Modifier.padding(end = 8.dp))
        Text(
          text = model.session.label,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
        )
        CliToolChip(cliTool = model.session.cliTool, customBinary = model.session.customBinary)
      }
      SelectionContainer {
        Column {
          rows.forEach { row ->
            Text(
              text = row.label.uppercase(),
              color = theme.textMuted,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            Text(
              text = row.value,
              color = theme.textPrimary,
              style = if (row.code) MonoLabel else MaterialTheme.typography.bodyMedium,
            )
          }
        }
      }
    }
  }
}
