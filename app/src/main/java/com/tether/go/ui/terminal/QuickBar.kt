package com.tether.go.ui.terminal

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.go.settings.SettingsStore
import com.tether.go.ui.components.VoiceInputButton
import com.tether.go.ui.theme.LocalTetherTheme
import org.connectbot.terminal.TerminalEmulator

/** The Android clipboard's text, or null when it holds none. */
internal fun Context.clipboardText(): String? {
  val clip = getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
  if (clip.itemCount == 0) return null
  return clip.getItemAt(0).coerceToText(this)?.toString()
}

/** Send [key] to [terminal]; the clipboard is read only for Paste. */
private fun Context.press(key: QuickKeySpec, terminal: TerminalEmulator, modifiers: StickyModifiers) {
  sendQuickAction(key.action, terminal.asKeySink(), modifiers) { clipboardText() }
}

/**
 * The keys a touch keyboard lacks, in two scrolling rows. The first row is for
 * answering an agent and is always shown; the second (modifiers, navigation,
 * paste) folds away to give the terminal the space, and the choice is kept.
 */
@Composable
fun TerminalQuickBar(
  terminal: TerminalEmulator,
  modifiers: StickyModifiers,
  showIme: Boolean,
  onToggleIme: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  val context = LocalContext.current
  val settings = remember { SettingsStore(context) }
  var secondRow by remember { mutableStateOf(settings.quickBarSecondRow()) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    QuickRow {
      QuickKey("⌨", description = "Keyboard", selected = showIme, onClick = onToggleIme)
      VoiceInputButton(onTranscript = { text -> terminal.asKeySink().typeText(text) })
      QuickKey(
        label = "⋯",
        description = if (secondRow) "Hide more keys" else "Show more keys",
        selected = secondRow,
        onClick = {
          secondRow = !secondRow
          settings.setQuickBarSecondRow(secondRow)
        },
      )
      ANSWER_KEYS.forEach { key ->
        QuickKey(key.label, description = key.description) { context.press(key, terminal, modifiers) }
      }
    }
    if (secondRow) {
      QuickRow {
        ModifierKey.entries.forEach { key -> ModifierToggle(key, modifiers) }
        CONTROL_KEYS.forEach { key ->
          QuickKey(key.label, description = key.description) { context.press(key, terminal, modifiers) }
        }
      }
    }
  }
}

@Composable
private fun QuickRow(content: @Composable RowScope.() -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
  )
}

/** Every key as a grid of large targets, for the lower half of a tabletop posture. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickKeyDeck(
  terminal: TerminalEmulator,
  modifiers: StickyModifiers,
  showIme: Boolean,
  onToggleIme: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  val context = LocalContext.current
  FlowRow(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    maxItemsInEachRow = DECK_KEYS_PER_ROW,
  ) {
    // Equal weights make every row a full-width run of same-sized keys.
    val cell = Modifier.weight(1f).height(DECK_KEY_HEIGHT)
    QuickKey("⌨", description = "Keyboard", selected = showIme, large = true, modifier = cell, onClick = onToggleIme)
    VoiceInputButton(onTranscript = { text -> terminal.asKeySink().typeText(text) }, modifier = cell)
    ANSWER_KEYS.forEach { key ->
      QuickKey(key.label, description = key.description, large = true, modifier = cell) {
        context.press(key, terminal, modifiers)
      }
    }
    ModifierKey.entries.forEach { key -> ModifierToggle(key, modifiers, large = true, modifier = cell) }
    CONTROL_KEYS.forEach { key ->
      QuickKey(key.label, description = key.description, large = true, modifier = cell) {
        context.press(key, terminal, modifiers)
      }
    }
    // Pad the last row so its keys keep the grid's width.
    val keys = 2 + ANSWER_KEYS.size + ModifierKey.entries.size + CONTROL_KEYS.size
    repeat((DECK_KEYS_PER_ROW - keys % DECK_KEYS_PER_ROW) % DECK_KEYS_PER_ROW) { Spacer(cell) }
  }
}

private const val DECK_KEYS_PER_ROW = 7
private val DECK_KEY_HEIGHT = 56.dp

@Composable
private fun ModifierToggle(
  key: ModifierKey,
  modifiers: StickyModifiers,
  modifier: Modifier = Modifier,
  large: Boolean = false,
) {
  val state = modifiers.stateOf(key)
  QuickKey(
    // A locked modifier is marked, so it is not mistaken for a one-shot one.
    label = if (state == ModifierState.Locked) "${key.name} ●" else key.name,
    description = key.name,
    stateDescription = when (state) {
      ModifierState.Off -> "Off"
      ModifierState.Once -> "On for the next key"
      ModifierState.Locked -> "Locked on"
    },
    selected = state != ModifierState.Off,
    large = large,
    modifier = modifier,
    onClick = { modifiers.cycle(key) },
  )
}

@Composable
private fun QuickKey(
  label: String,
  modifier: Modifier = Modifier,
  description: String = label,
  stateDescription: String? = null,
  selected: Boolean = false,
  large: Boolean = false,
  onClick: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier
      .height(if (large) 52.dp else 40.dp)
      .sizeIn(minWidth = if (large) 72.dp else 48.dp)
      .semantics { if (stateDescription != null) this.stateDescription = stateDescription },
    shape = RoundedCornerShape(8.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (selected) theme.accent.copy(alpha = 0.2f) else theme.bgActive,
      contentColor = if (selected) theme.accent else theme.textPrimary,
    ),
    contentPadding = ButtonDefaults.TextButtonContentPadding,
  ) {
    Text(
      text = label,
      fontSize = if (large) 17.sp else 14.sp,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Clip,
      // Symbols get a spoken name; plain labels read as they are.
      modifier = if (description == label) Modifier else Modifier.semantics { contentDescription = description },
    )
  }
}
