package com.tether.go.ui.screens

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.tether.go.R
import com.tether.go.session.AttentionQueue
import com.tether.go.session.SessionManager
import com.tether.go.session.SessionStatus
import com.tether.go.session.SessionUiModel
import com.tether.go.session.TerminalAppearance
import com.tether.go.session.toSessionStatus
import com.tether.go.ssh.SshTerminalPhase
import com.tether.go.ssh.SshTerminalState
import com.tether.go.ui.components.HostKeyPromptDialog
import com.tether.go.ui.components.StatusDot
import com.tether.go.ui.components.TetherTextField
import com.tether.go.ui.components.VoiceInputButton
import com.tether.go.ui.security.rememberCredentialAction
import com.tether.go.ui.theme.LocalTetherTheme
import org.connectbot.terminal.Terminal
import org.connectbot.terminal.TerminalDimensions
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.VTermKey

private const val VTERM_MOD_CTRL = 4

/** The PTY size used only until the terminal view has reported its own grid. */
private val DEFAULT_SIZE = TerminalDimensions(rows = 32, columns = 96)

/**
 * How a terminal's chrome reaches the other sessions, so moving between them
 * never needs a trip back to the list.
 */
class SessionSwitching(
  val sessions: List<SessionUiModel>,
  /** Sessions whose terminals are on screen now; they are not "waiting elsewhere". */
  val onScreen: Set<String>,
  /** Show another session in place of [fromSessionId]. */
  val onSwitch: (fromSessionId: String, toSessionId: String) -> Unit,
  /** Let the user pick a session to show in place of [fromSessionId]. */
  val onPick: (fromSessionId: String) -> Unit,
)

/** An entry in a terminal header's overflow menu. */
class TerminalMenuItem(
  val label: String,
  val destructive: Boolean = false,
  val onClick: () -> Unit,
)

/**
 * Full-screen terminal for one phone-owned session: header, the themed
 * `termlib` terminal (the persistent emulator the session owns), and the quick
 * bar. The dumb-pipe invariant holds: keystrokes and quick-bar keys go to the
 * remote PTY, raw output renders, nothing is parsed.
 */
@Composable
fun TerminalScreen(
  sessionId: String,
  manager: SessionManager,
  fontSize: Int,
  switching: SessionSwitching,
  onBack: () -> Unit,
  onEnsureForeground: () -> Unit = {},
  menu: List<TerminalMenuItem> = emptyList(),
) {
  val theme = LocalTetherTheme.current
  var showIme by remember { mutableStateOf(false) }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(theme.terminalBg)
      .imePadding(),
  ) {
    TerminalHeader(sessionId, manager, switching, onBack = onBack, menu = menu)
    TerminalBody(
      sessionId = sessionId,
      manager = manager,
      fontSize = fontSize,
      active = true,
      showIme = showIme,
      onShowImeChange = { showIme = it },
      onEnsureForeground = onEnsureForeground,
      modifier = Modifier.weight(1f),
    )
    TerminalControls(
      sessionId = sessionId,
      manager = manager,
      showIme = showIme,
      onToggleIme = { showIme = !showIme },
      onEnsureForeground = onEnsureForeground,
    )
  }
}

/**
 * The session's title and state. Tapping the title opens the session switcher;
 * a pill shows how many other sessions are waiting and jumps to the next one.
 */
@Composable
fun TerminalHeader(
  sessionId: String,
  manager: SessionManager,
  switching: SessionSwitching,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  menu: List<TerminalMenuItem> = emptyList(),
) {
  val theme = LocalTetherTheme.current
  val session = manager.sessionMetadata(sessionId)
  val sshState by manager.sshStateFor(sessionId).collectAsState()
  // The list model carries the passive detector's view (running, waiting, idle).
  val status = switching.sessions.firstOrNull { it.session.id == sessionId }?.status
    ?: sshState.toSessionStatus()
  val connected = sshState.phase == SshTerminalPhase.Connected || status == SessionStatus.Connecting
  val waitingElsewhere = AttentionQueue.waitingElsewhere(switching.sessions, switching.onScreen)
  var menuOpen by remember { mutableStateOf(false) }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (onBack != null) {
      Text(
        text = "‹",
        color = theme.textPrimary,
        fontSize = 28.sp,
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClickLabel = "Back to sessions", onClick = onBack)
          .padding(horizontal = 10.dp, vertical = 2.dp),
      )
    }
    Column(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(8.dp))
        .clickable(onClickLabel = "Switch session") { switching.onPick(sessionId) }
        .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(status = status, modifier = Modifier.padding(end = 8.dp))
        Text(
          text = session?.label ?: "Session",
          color = theme.textPrimary,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Text(
          text = "  ▾",
          color = theme.textMuted,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      Text(
        text = subtitleFor(sshState, session?.endpointLabel),
        color = theme.textMuted,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (waitingElsewhere.isNotEmpty()) {
      WaitingPill(
        count = waitingElsewhere.size,
        onClick = {
          // Step through the queue, skipping anything already on screen.
          val next = AttentionQueue.next(
            switching.sessions.filterNot { it.session.id in switching.onScreen && it.session.id != sessionId },
            currentId = sessionId,
          ) ?: waitingElsewhere.first()
          switching.onSwitch(sessionId, next.session.id)
        },
      )
    }
    Box {
      Text(
        text = "⋮",
        color = theme.textSecondary,
        fontSize = 20.sp,
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClickLabel = "Session actions") { menuOpen = true }
          .padding(horizontal = 12.dp, vertical = 6.dp),
      )
      DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
        menu.forEach { item ->
          DropdownMenuItem(
            text = { Text(item.label, color = if (item.destructive) theme.statusDead else theme.textPrimary) },
            onClick = { menuOpen = false; item.onClick() },
          )
        }
        if (connected) {
          DropdownMenuItem(
            text = { Text("Disconnect", color = theme.statusDead) },
            onClick = { menuOpen = false; manager.disconnect(sessionId) },
          )
        }
        if (menu.isEmpty() && !connected) {
          DropdownMenuItem(text = { Text("Not connected", color = theme.textMuted) }, enabled = false, onClick = {})
        }
      }
    }
  }
}

@Composable
private fun WaitingPill(count: Int, onClick: () -> Unit) {
  val theme = LocalTetherTheme.current
  Text(
    text = "$count waiting ›",
    color = theme.statusWaiting,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    maxLines = 1,
    modifier = Modifier
      .clip(RoundedCornerShape(50))
      .background(theme.statusWaiting.copy(alpha = 0.16f))
      .clickable(onClickLabel = "Go to the next waiting session", onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 8.dp),
  )
}

/**
 * The terminal itself, or a reconnect panel when the session has no emulator
 * yet. [active] is the pane that owns the keyboard; a split view has one.
 */
@Composable
fun TerminalBody(
  sessionId: String,
  manager: SessionManager,
  fontSize: Int,
  active: Boolean,
  showIme: Boolean,
  onShowImeChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  onActivate: () -> Unit = {},
  onEnsureForeground: () -> Unit = {},
) {
  val theme = LocalTetherTheme.current
  val context = LocalContext.current
  // A bundled Latin monospace font. The platform Typeface.MONOSPACE renders with
  // large inter-character gaps on some devices (e.g. the Razr Fold), where it maps
  // to a full-width/CJK cell whose Latin glyph is half the measured advance.
  val terminalTypeface = remember {
    ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
  }
  val sshState by manager.sshStateFor(sessionId).collectAsState()
  val terminal = manager.terminalFor(sessionId)
  val focusRequester = remember(sessionId) { FocusRequester() }

  // A session on screen does not ping the user about itself.
  DisposableEffect(sessionId) {
    manager.setSessionVisible(sessionId, true)
    onDispose { manager.setSessionVisible(sessionId, false) }
  }

  // Keep the terminal palette in sync with the active theme.
  LaunchedEffect(terminal, theme.name) {
    terminal?.applyColorScheme(
      ansiColors = theme.ansiPalette(),
      defaultForeground = theme.terminalFg.toArgb(),
      defaultBackground = theme.terminalBg.toArgb(),
    )
  }

  // Hardware-keyboard input goes to the pane the user is working in.
  LaunchedEffect(active, terminal) {
    if (active && terminal != null) runCatching { focusRequester.requestFocus() }
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .background(theme.terminalBg),
  ) {
    if (terminal != null) {
      Terminal(
        terminalEmulator = terminal,
        modifier = Modifier
          .fillMaxSize()
          // Keep text off the pane edge and the fold.
          .padding(horizontal = 6.dp),
        typeface = terminalTypeface,
        initialFontSize = fontSize.sp,
        minFontSize = 7.sp,
        maxFontSize = 24.sp,
        backgroundColor = theme.terminalBg,
        foregroundColor = theme.terminalFg,
        selectionBackgroundColor = theme.accent,
        selectionForegroundColor = theme.terminalBg,
        keyboardEnabled = active,
        showSoftKeyboard = active && showIme,
        focusRequester = focusRequester,
        onTerminalTap = {
          onActivate()
          onShowImeChange(true)
        },
        onImeVisibilityChanged = { if (active) onShowImeChange(it) },
        forcedSize = null,
      )
    } else {
      val reconnect = rememberReconnect(sessionId, manager, onEnsureForeground)
      DisconnectedPanel(
        message = sshState.error ?: "Not connected",
        canReconnect = manager.canReconnectSilently(sessionId),
        onReconnect = reconnect.withStoredCredential,
        onConnectWithPassword = reconnect.withPassword,
      )
    }
  }

  sshState.hostKeyPrompt?.let { prompt ->
    HostKeyPromptDialog(
      prompt = prompt,
      onAccept = { manager.respondToHostKeyPrompt(sessionId, prompt.id, true) },
      onReject = { manager.respondToHostKeyPrompt(sessionId, prompt.id, false) },
    )
  }
}

/**
 * What sits under a terminal: a reconnect bar while the session is down, and
 * the quick keys. [deck] lays the keys out as a grid for the lower half of a
 * tabletop posture instead of one scrolling row.
 */
@Composable
fun TerminalControls(
  sessionId: String,
  manager: SessionManager,
  showIme: Boolean,
  onToggleIme: () -> Unit,
  modifier: Modifier = Modifier,
  onEnsureForeground: () -> Unit = {},
  deck: Boolean = false,
) {
  // Read the state first: it is what tells this to recompose once a session
  // that was down gets its terminal.
  val sshState by manager.sshStateFor(sessionId).collectAsState()
  val status = sshState.toSessionStatus()
  val terminal = manager.terminalFor(sessionId) ?: return
  val connected = status == SessionStatus.Running || status == SessionStatus.Connecting
  Column(modifier = modifier.fillMaxWidth()) {
    if (!connected) {
      val reconnect = rememberReconnect(sessionId, manager, onEnsureForeground)
      ReconnectBar(
        canReconnect = manager.canReconnectSilently(sessionId),
        detail = sshState.error,
        onReconnect = reconnect.withStoredCredential,
        onConnectWithPassword = reconnect.withPassword,
      )
    }
    if (deck) {
      QuickKeyDeck(terminal = terminal, showIme = showIme, onToggleIme = onToggleIme)
    } else {
      TerminalQuickBar(terminal = terminal, showIme = showIme, onToggleIme = onToggleIme)
    }
  }
}

private class ReconnectActions(
  val withStoredCredential: () -> Unit,
  val withPassword: (String) -> Unit,
)

@Composable
private fun rememberReconnect(
  sessionId: String,
  manager: SessionManager,
  onEnsureForeground: () -> Unit,
): ReconnectActions {
  val theme = LocalTetherTheme.current
  // Stored credentials may be locked; the gate prompts before reconnecting.
  val withCredentials = rememberCredentialAction()
  val appearance = TerminalAppearance(
    foreground = theme.terminalFg,
    background = theme.terminalBg,
    ansiPalette = theme.ansiPalette(),
  )
  return ReconnectActions(
    withStoredCredential = {
      withCredentials {
        onEnsureForeground()
        manager.reconnect(sessionId, appearance, DEFAULT_SIZE)
      }
    },
    withPassword = { password ->
      onEnsureForeground()
      manager.connectWithPassword(sessionId, password, appearance, DEFAULT_SIZE)
    },
  )
}

private fun subtitleFor(state: SshTerminalState, endpoint: String?): String {
  val hostKey = state.hostKey
  return when {
    state.phase == SshTerminalPhase.Connected && hostKey != null -> "${endpoint ?: ""} · ${hostKey.sha256Fingerprint}"
    // Surface the concrete failure reason (e.g. "Connection refused",
    // "Authentication failed…") rather than the generic status line.
    state.phase != SshTerminalPhase.Connected && !state.error.isNullOrBlank() -> state.error
    state.message.isNotBlank() && state.phase != SshTerminalPhase.Connected -> state.message
    else -> endpoint ?: state.message
  }
}

@Composable
private fun DisconnectedPanel(
  message: String,
  canReconnect: Boolean,
  onReconnect: () -> Unit,
  onConnectWithPassword: (String) -> Unit,
) {
  val theme = LocalTetherTheme.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(message, color = theme.textMuted, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(12.dp))
    if (canReconnect) {
      Button(
        onClick = onReconnect,
        colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.btnPrimaryText),
      ) { Text("Reconnect", fontWeight = FontWeight.SemiBold) }
    } else {
      PasswordReconnect(onConnectWithPassword)
    }
  }
}

@Composable
private fun ReconnectBar(
  canReconnect: Boolean,
  onReconnect: () -> Unit,
  onConnectWithPassword: (String) -> Unit,
  detail: String? = null,
) {
  val theme = LocalTetherTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = detail?.takeIf { it.isNotBlank() } ?: "Disconnected",
      color = if (detail.isNullOrBlank()) theme.textMuted else theme.statusDead,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (canReconnect) {
      FilledTonalButton(onClick = onReconnect) { Text("Reconnect") }
    } else {
      PasswordReconnect(onConnectWithPassword)
    }
  }
}

@Composable
private fun PasswordReconnect(onConnectWithPassword: (String) -> Unit) {
  var password by remember { mutableStateOf("") }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    TetherTextField(password, { password = it }, "Password", isPassword = true, modifier = Modifier.sizeIn(maxWidth = 200.dp))
    FilledTonalButton(enabled = password.isNotEmpty(), onClick = { onConnectWithPassword(password) }) { Text("Connect") }
  }
}

/** One key the quick bar can send. The label is all the user sees. */
private class QuickKeySpec(val label: String, val send: (TerminalEmulator) -> Unit)

private val QUICK_KEYS = listOf(
  QuickKeySpec("Esc") { it.dispatchKey(0, VTermKey.ESCAPE) },
  QuickKeySpec("Tab") { it.dispatchKey(0, VTermKey.TAB) },
  QuickKeySpec("Enter") { it.dispatchKey(0, VTermKey.ENTER) },
  QuickKeySpec("↑") { it.dispatchKey(0, VTermKey.UP) },
  QuickKeySpec("↓") { it.dispatchKey(0, VTermKey.DOWN) },
  QuickKeySpec("←") { it.dispatchKey(0, VTermKey.LEFT) },
  QuickKeySpec("→") { it.dispatchKey(0, VTermKey.RIGHT) },
  QuickKeySpec("^C") { it.dispatchCharacter(VTERM_MOD_CTRL, 'c'.code) },
  QuickKeySpec("^D") { it.dispatchCharacter(VTERM_MOD_CTRL, 'd'.code) },
  QuickKeySpec("/") { it.dispatchCharacter(0, '/'.code) },
  QuickKeySpec("Y") { it.dispatchCharacter(0, 'y'.code) },
  QuickKeySpec("N") { it.dispatchCharacter(0, 'n'.code) },
)

@Composable
private fun TerminalQuickBar(
  terminal: TerminalEmulator,
  showIme: Boolean,
  onToggleIme: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(horizontal = 8.dp, vertical = 8.dp)
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    QuickKey("⌨", selected = showIme, onClick = onToggleIme)
    VoiceInputButton(onTranscript = { text -> terminal.typeText(text) })
    QUICK_KEYS.forEach { key -> QuickKey(key.label) { key.send(terminal) } }
  }
}

/** The quick keys as a grid of large targets, for the lower half of a tabletop posture. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickKeyDeck(
  terminal: TerminalEmulator,
  showIme: Boolean,
  onToggleIme: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  FlowRow(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(horizontal = 12.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    maxItemsInEachRow = DECK_KEYS_PER_ROW,
  ) {
    // Equal weights make every row a full-width run of same-sized keys.
    val cell = Modifier.weight(1f).height(DECK_KEY_HEIGHT)
    QuickKey("⌨", selected = showIme, large = true, modifier = cell, onClick = onToggleIme)
    VoiceInputButton(onTranscript = { text -> terminal.typeText(text) }, modifier = cell)
    QUICK_KEYS.forEach { key -> QuickKey(key.label, large = true, modifier = cell) { key.send(terminal) } }
  }
}

/** Two toggles plus the twelve quick keys fill two rows of seven. */
private const val DECK_KEYS_PER_ROW = 7
private val DECK_KEY_HEIGHT = 64.dp

@Composable
private fun QuickKey(
  label: String,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  large: Boolean = false,
  onClick: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier
      .height(if (large) 52.dp else 40.dp)
      .sizeIn(minWidth = if (large) 72.dp else 48.dp),
    shape = RoundedCornerShape(8.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (selected) theme.accent.copy(alpha = 0.2f) else theme.bgActive,
      contentColor = if (selected) theme.accent else theme.textPrimary,
    ),
    contentPadding = ButtonDefaults.TextButtonContentPadding,
  ) {
    Text(label, fontSize = if (large) 18.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Clip)
  }
}

/** Type [text] into the PTY one code point at a time (routes to SSH stdin). */
private fun TerminalEmulator.typeText(text: String) {
  var index = 0
  while (index < text.length) {
    val codePoint = text.codePointAt(index)
    dispatchCharacter(0, codePoint)
    index += Character.charCount(codePoint)
  }
}
