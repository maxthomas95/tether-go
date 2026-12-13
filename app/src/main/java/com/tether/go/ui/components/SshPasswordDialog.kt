package com.tether.go.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tether.go.ssh.SshHostRecord
import com.tether.go.ui.theme.LocalTetherTheme
import com.tether.go.ui.theme.MonoLabel

/**
 * Asks for a saved host's SSH password when none is stored (or the stored one
 * was rejected). "Remember" is on by default; the caller saves it.
 */
@Composable
fun SshPasswordDialog(
  host: SshHostRecord,
  error: String?,
  onDismiss: () -> Unit,
  onSubmit: (password: String, remember: Boolean) -> Unit,
) {
  val theme = LocalTetherTheme.current
  var password by remember { mutableStateOf("") }
  var rememberPassword by remember { mutableStateOf(true) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("SSH password") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(host.displayName, color = theme.textSecondary, style = MonoLabel)
        TetherTextField(password, { password = it }, "Password", isPassword = true, modifier = Modifier.fillMaxWidth())
        CheckboxRow(
          checked = rememberPassword,
          onCheckedChange = { rememberPassword = it },
          label = "Remember on this phone",
        )
        error?.let { Text(it, color = theme.statusDead, style = MaterialTheme.typography.labelMedium) }
      }
    },
    confirmButton = {
      TextButton(enabled = password.isNotEmpty(), onClick = { onSubmit(password, rememberPassword) }) { Text("Connect") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
