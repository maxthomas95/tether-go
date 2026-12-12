package com.tether.go.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.go.session.SessionManager
import com.tether.go.session.SessionUiModel
import com.tether.go.ui.components.StatusDot
import com.tether.go.ui.components.switcherOrder
import com.tether.go.ui.fold.SplitView
import com.tether.go.ui.terminal.StickyModifiers
import com.tether.go.ui.theme.LocalTetherTheme

/** What the split view lets the user do; the app shell owns the state. */
class SplitActions(
  /** Pick a session to open beside the focused one. */
  val onOpenSplit: () -> Unit,
  /** End the split, keeping [keepSessionId] on screen. */
  val onCloseSplit: (keepSessionId: String) -> Unit,
  val onFocusCompanion: () -> Unit,
  val onToggleOrientation: () -> Unit,
)

/**
 * The terminals in the detail area of a wide window: one session, or two when
 * [split] is set. Each pane keeps its own remote PTY size, because each
 * terminal view reports its own grid. One pane has focus: it owns the
 * keyboard, and the shared quick bar under the panes types into it.
 *
 * [forceStacked] is for the book posture, where each page is too narrow to
 * halve again.
 */
@Composable
fun TerminalWorkspace(
  focusedId: String,
  split: SplitView?,
  forceStacked: Boolean,
  manager: SessionManager,
  fontSize: Int,
  switching: SessionSwitching,
  splitActions: SplitActions,
  onBack: () -> Unit,
  onEnsureForeground: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  var showIme by remember { mutableStateOf(false) }
  val modifiers = remember { StickyModifiers() }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(theme.terminalBg)
      .imePadding(),
  ) {
    if (split == null) {
      TerminalHeader(
        sessionId = focusedId,
        manager = manager,
        switching = switching,
        onBack = onBack,
        menu = if (switching.sessions.size > 1) {
          listOf(TerminalMenuItem("Split view…", onClick = splitActions.onOpenSplit))
        } else {
          emptyList()
        },
      )
      TerminalBody(
        sessionId = focusedId,
        manager = manager,
        fontSize = fontSize,
        modifiers = modifiers,
        active = true,
        showIme = showIme,
        onShowImeChange = { showIme = it },
        onEnsureForeground = onEnsureForeground,
        modifier = Modifier.weight(1f),
      )
    } else {
      val stacked = split.stacked || forceStacked
      val (first, second) = split.panes(focusedId)
      val pane: @Composable (String, Modifier) -> Unit = { sessionId, modifier ->
        // Keyed by session so a pane's state follows its session, not its slot.
        key(sessionId) {
          SplitPane(
            sessionId = sessionId,
            focused = sessionId == focusedId,
            stacked = stacked,
            canChangeOrientation = !forceStacked,
            manager = manager,
            fontSize = fontSize,
            switching = switching,
            modifiers = modifiers,
            splitActions = splitActions,
            otherSessionId = if (sessionId == first) second else first,
            showIme = showIme,
            onShowImeChange = { showIme = it },
            onEnsureForeground = onEnsureForeground,
            modifier = modifier,
          )
        }
      }
      if (stacked) {
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
          pane(first, Modifier.weight(1f).fillMaxWidth())
          pane(second, Modifier.weight(1f).fillMaxWidth())
        }
      } else {
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
          pane(first, Modifier.weight(1f).fillMaxHeight())
          Box(Modifier.width(1.dp).fillMaxHeight().background(theme.border))
          pane(second, Modifier.weight(1f).fillMaxHeight())
        }
      }
    }
    TerminalControls(
      sessionId = focusedId,
      manager = manager,
      modifiers = modifiers,
      showIme = showIme,
      onToggleIme = { showIme = !showIme },
      onEnsureForeground = onEnsureForeground,
    )
  }
}

@Composable
private fun SplitPane(
  sessionId: String,
  focused: Boolean,
  stacked: Boolean,
  canChangeOrientation: Boolean,
  manager: SessionManager,
  fontSize: Int,
  switching: SessionSwitching,
  modifiers: StickyModifiers,
  splitActions: SplitActions,
  otherSessionId: String,
  showIme: Boolean,
  onShowImeChange: (Boolean) -> Unit,
  onEnsureForeground: () -> Unit,
  modifier: Modifier,
) {
  val theme = LocalTetherTheme.current
  val focus = { if (!focused) splitActions.onFocusCompanion() }
  Column(modifier = modifier) {
    // The focused pane is the one the keyboard and quick bar type into.
    Box(
      Modifier
        .fillMaxWidth()
        .height(2.dp)
        .background(if (focused) theme.accent else theme.border),
    )
    TerminalHeader(
      sessionId = sessionId,
      manager = manager,
      switching = switching,
      menu = buildList {
        add(TerminalMenuItem("Close this pane") { splitActions.onCloseSplit(otherSessionId) })
        add(TerminalMenuItem("Show only this session") { splitActions.onCloseSplit(sessionId) })
        if (canChangeOrientation) {
          add(TerminalMenuItem(if (stacked) "Side by side" else "Stack panes", onClick = splitActions.onToggleOrientation))
        }
      },
    )
    TerminalBody(
      sessionId = sessionId,
      manager = manager,
      fontSize = fontSize,
      modifiers = modifiers,
      active = focused,
      showIme = showIme,
      onShowImeChange = onShowImeChange,
      onActivate = focus,
      onEnsureForeground = onEnsureForeground,
      modifier = Modifier.weight(1f),
    )
  }
}

/**
 * Tabletop posture: the device stands half open like a laptop. The terminal
 * fills the upper half; the lower half is a control deck with the session
 * switcher and large quick keys. Nothing is drawn across the fold.
 */
@Composable
fun TabletopTerminal(
  sessionId: String,
  upperHeight: Dp,
  foldGap: Dp,
  manager: SessionManager,
  fontSize: Int,
  switching: SessionSwitching,
  onBack: () -> Unit,
  onEnsureForeground: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  var showIme by remember { mutableStateOf(false) }
  val modifiers = remember { StickyModifiers() }
  Column(modifier = Modifier.fillMaxSize().background(theme.terminalBg)) {
    Column(modifier = Modifier.fillMaxWidth().height(upperHeight)) {
      TerminalHeader(sessionId = sessionId, manager = manager, switching = switching, onBack = onBack)
      TerminalBody(
        sessionId = sessionId,
        manager = manager,
        fontSize = fontSize,
        modifiers = modifiers,
        active = true,
        showIme = showIme,
        onShowImeChange = { showIme = it },
        onEnsureForeground = onEnsureForeground,
        modifier = Modifier.weight(1f),
      )
    }
    Spacer(Modifier.height(foldGap))
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
        .background(theme.bgHeader),
    ) {
      SessionStrip(
        sessions = switching.sessions,
        currentId = sessionId,
        onSwitch = { switching.onSwitch(sessionId, it) },
      )
      TerminalControls(
        sessionId = sessionId,
        manager = manager,
        modifiers = modifiers,
        showIme = showIme,
        onToggleIme = { showIme = !showIme },
        onEnsureForeground = onEnsureForeground,
        deck = true,
      )
    }
  }
}

/** All sessions as chips, waiting ones first, for one-tap switching on the deck. */
@Composable
private fun SessionStrip(
  sessions: List<SessionUiModel>,
  currentId: String,
  onSwitch: (String) -> Unit,
) {
  val theme = LocalTetherTheme.current
  LazyRow(
    modifier = Modifier.fillMaxWidth(),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    items(switcherOrder(sessions), key = { it.session.id }) { model ->
      val current = model.session.id == currentId
      Row(
        modifier = Modifier
          .clip(RoundedCornerShape(50))
          .background(if (current) theme.accent.copy(alpha = 0.18f) else theme.bgActive)
          .clickable(enabled = !current) { onSwitch(model.session.id) }
          .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        StatusDot(status = model.status)
        Text(
          text = model.session.label,
          color = if (current) theme.accent else theme.textPrimary,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.width(120.dp),
        )
      }
    }
  }
}

/** Width of the collapsed sidebar. */
val SESSION_RAIL_WIDTH = 68.dp

/**
 * The session sidebar collapsed to a strip, so the terminals get the width.
 * Every session stays one tap away, with its status dot; sessions on screen
 * are outlined.
 */
@Composable
fun SessionRail(
  sessions: List<SessionUiModel>,
  onScreen: Set<String>,
  onOpenSession: (String) -> Unit,
  onExpand: () -> Unit,
  onNewSession: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val theme = LocalTetherTheme.current
  Column(
    modifier = modifier
      .fillMaxHeight()
      .width(SESSION_RAIL_WIDTH)
      .background(theme.bgSidebar)
      .padding(vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    RailButton(label = "»", description = "Show the session list", color = theme.textSecondary, onClick = onExpand)
    RailButton(label = "+", description = "New session", color = theme.accent, onClick = onNewSession)
    LazyColumn(
      modifier = Modifier.weight(1f),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(vertical = 4.dp),
    ) {
      items(switcherOrder(sessions), key = { it.session.id }) { model ->
        RailSession(
          model = model,
          onScreen = model.session.id in onScreen,
          onClick = { onOpenSession(model.session.id) },
        )
      }
    }
  }
}

@Composable
private fun RailButton(label: String, description: String, color: Color, onClick: () -> Unit) {
  val theme = LocalTetherTheme.current
  Box(
    modifier = Modifier
      .size(48.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(theme.bgActive)
      .clickable(onClickLabel = description, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, color = color, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun RailSession(model: SessionUiModel, onScreen: Boolean, onClick: () -> Unit) {
  val theme = LocalTetherTheme.current
  Box(
    modifier = Modifier
      .size(48.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(if (onScreen) theme.bgActive else theme.bgPrimary)
      .border(1.dp, if (onScreen) theme.accent else theme.border, RoundedCornerShape(12.dp))
      .clickable(onClickLabel = "Open ${model.session.label}", onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = railInitials(model.session.label),
      color = theme.textPrimary,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
    )
    StatusDot(
      status = model.status,
      size = 10.dp,
      modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
    )
  }
}

/** Two characters that identify a session on the rail: word initials, else the first two letters. */
fun railInitials(label: String): String {
  val words = label.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
  val initials = when {
    words.isEmpty() -> "?"
    words.size == 1 -> words[0].take(2)
    else -> "${words[0].first()}${words[1].first()}"
  }
  return initials.uppercase()
}
