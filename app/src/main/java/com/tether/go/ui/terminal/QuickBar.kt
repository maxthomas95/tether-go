package com.tether.go.ui.terminal

import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.go.R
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

/** Key dimensions: the bar under a terminal, or the tabletop deck's larger keys. */
internal enum class KeySize(val height: Dp, val fontSize: TextUnit, val iconSize: Dp) {
  Bar(height = 40.dp, fontSize = 14.sp, iconSize = 20.dp),
  Deck(height = 52.dp, fontSize = 17.sp, iconSize = 24.dp),
}

private val KEY_GAP = 4.dp
private val GROUP_GAP = 12.dp

/** On a wide pane the keys stop growing and sit centered, so they stay key-sized. */
private val KEYS_MAX_WIDTH = 560.dp

/**
 * The keys a touch keyboard lacks, under the terminal: one row that always fits
 * the width, with nothing to scroll for. The keyboard and voice tools lead,
 * then the keys that answer an agent and edit a prompt, Enter, and a toggle
 * for the "more keys" panel. The panel opens above the row as three fixed rows
 * (agent answers, control keys, navigation), and whether it is open is kept.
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
  var moreKeys by remember { mutableStateOf(settings.quickBarMoreKeys()) }
  val press: (QuickKeySpec) -> Unit = { key -> context.press(key, terminal, modifiers) }
  // A modifier set in the closed panel still applies; light the toggle so it is not a surprise.
  val panelModifierOn = MORE_KEY_GROUPS.flatten()
    .filterIsInstance<QuickSlot.Modifier>()
    .any { modifiers.stateOf(it.key) != ModifierState.Off }

  Column(modifier = Modifier.fillMaxWidth().background(theme.bgHeader)) {
    HorizontalDivider(thickness = 1.dp, color = theme.border)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (moreKeys) {
        MoreKeysPanel(modifiers = modifiers, press = press, size = KeySize.Bar)
      }
      QuickBarRow(
        terminal = terminal,
        modifiers = modifiers,
        showIme = showIme,
        onToggleIme = onToggleIme,
        press = press,
        size = KeySize.Bar,
      ) {
        ToolButton(
          icon = if (moreKeys) R.drawable.ic_quick_collapse else R.drawable.ic_quick_expand,
          description = if (moreKeys) "Hide more keys" else "Show more keys",
          selected = moreKeys || panelModifierOn,
          size = KeySize.Bar,
          modifier = Modifier.weight(1f),
          onClick = {
            moreKeys = !moreKeys
            settings.setQuickBarMoreKeys(moreKeys)
          },
        )
      }
    }
  }
}

/** Every key in large cells, for the lower half of a tabletop posture: the panel above the bar's row. */
@Composable
fun QuickKeyDeck(
  terminal: TerminalEmulator,
  modifiers: StickyModifiers,
  showIme: Boolean,
  onToggleIme: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  val context = LocalContext.current
  val press: (QuickKeySpec) -> Unit = { key -> context.press(key, terminal, modifiers) }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(theme.bgHeader)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    MoreKeysPanel(modifiers = modifiers, press = press, size = KeySize.Deck)
    QuickBarRow(
      terminal = terminal,
      modifiers = modifiers,
      showIme = showIme,
      onToggleIme = onToggleIme,
      press = press,
      size = KeySize.Deck,
    )
  }
}

/**
 * The always-on row: [keyboard][voice] · Esc Tab Ctrl · ↑ ↓ · Enter, then
 * [trailing] (the panel toggle on the bar). Keys share the width by weight,
 * so the row fits any screen without scrolling.
 */
@Composable
private fun QuickBarRow(
  terminal: TerminalEmulator,
  modifiers: StickyModifiers,
  showIme: Boolean,
  onToggleIme: () -> Unit,
  press: (QuickKeySpec) -> Unit,
  size: KeySize,
  trailing: @Composable RowScope.() -> Unit = {},
) {
  Row(
    modifier = Modifier
      .widthIn(max = KEYS_MAX_WIDTH)
      .fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(KEY_GAP),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ToolButton(
      icon = R.drawable.ic_quick_keyboard,
      description = if (showIme) "Hide keyboard" else "Show keyboard",
      selected = showIme,
      size = size,
      modifier = Modifier.weight(1f),
      onClick = onToggleIme,
    )
    VoiceInputButton(
      onTranscript = { text -> terminal.asKeySink().typeText(text) },
      large = size == KeySize.Deck,
      modifier = Modifier.weight(1f),
    )
    BAR_KEY_GROUPS.forEach { group ->
      GroupGap()
      group.forEach { slot -> Slot(slot, modifiers, press, size, Modifier.weight(1f)) }
    }
    GroupGap()
    QuickKey(
      label = ENTER_KEY.label,
      description = ENTER_KEY.description,
      style = KeyStyle.Primary,
      size = size,
      modifier = Modifier.weight(1.5f),
    ) { press(ENTER_KEY) }
    trailing()
  }
}

/** Extra space between groups, on top of the row's key gap. */
@Composable
private fun GroupGap() = Spacer(Modifier.width(GROUP_GAP - KEY_GAP * 2))

/**
 * The "more keys" groups, one row each, as wide as the bar's row so the two
 * read as one block of keys.
 */
@Composable
private fun MoreKeysPanel(
  modifiers: StickyModifiers,
  press: (QuickKeySpec) -> Unit,
  size: KeySize,
) {
  Column(
    modifier = Modifier
      .widthIn(max = KEYS_MAX_WIDTH)
      .fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(if (size == KeySize.Deck) 10.dp else 6.dp),
  ) {
    MORE_KEY_GROUPS.forEach { group ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KEY_GAP),
      ) {
        group.forEach { slot -> Slot(slot, modifiers, press, size, Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun Slot(
  slot: QuickSlot,
  modifiers: StickyModifiers,
  press: (QuickKeySpec) -> Unit,
  size: KeySize,
  modifier: Modifier,
) {
  when (slot) {
    is QuickSlot.Key -> QuickKey(slot.spec.label, description = slot.spec.description, size = size, modifier = modifier) {
      press(slot.spec)
    }
    is QuickSlot.Modifier -> ModifierToggle(slot.key, modifiers, size, modifier)
  }
}

/** Tap once for the next key, again to lock, again to release. */
@Composable
private fun ModifierToggle(
  key: ModifierKey,
  modifiers: StickyModifiers,
  size: KeySize,
  modifier: Modifier,
) {
  val state = modifiers.stateOf(key)
  QuickKey(
    label = key.name,
    description = key.name,
    stateDescription = when (state) {
      ModifierState.Off -> "Off"
      ModifierState.Once -> "On for the next key"
      ModifierState.Locked -> "Locked on"
    },
    style = when (state) {
      ModifierState.Off -> KeyStyle.Normal
      ModifierState.Once -> KeyStyle.Armed
      ModifierState.Locked -> KeyStyle.Locked
    },
    size = size,
    modifier = modifier,
    onClick = { modifiers.cycle(key) },
  )
}

private enum class KeyStyle {
  Normal,

  /** Enter: it sends, so it carries the accent. */
  Primary,

  /** A modifier on for the next key. */
  Armed,

  /** A modifier locked on: filled, with a dot so it is not mistaken for [Armed]. */
  Locked,
}

/** A keycap. Plain text keeps every label the same size; symbols get a spoken name. */
@Composable
private fun QuickKey(
  label: String,
  modifier: Modifier = Modifier,
  description: String = label,
  stateDescription: String? = null,
  style: KeyStyle = KeyStyle.Normal,
  size: KeySize,
  onClick: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  val view = LocalView.current
  val container = when (style) {
    KeyStyle.Normal -> theme.bgActive
    KeyStyle.Primary -> theme.accent
    KeyStyle.Armed -> theme.accent.copy(alpha = 0.16f)
    KeyStyle.Locked -> theme.accent.copy(alpha = 0.32f)
  }
  val content = when (style) {
    KeyStyle.Normal -> theme.textPrimary
    KeyStyle.Primary -> theme.btnPrimaryText
    KeyStyle.Armed, KeyStyle.Locked -> theme.accent
  }
  val shape = RoundedCornerShape(8.dp)
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .height(size.height)
      .clip(shape)
      .background(container)
      .then(if (style == KeyStyle.Armed) Modifier.border(BorderStroke(1.5.dp, theme.accent), shape) else Modifier)
      .clickable(role = Role.Button) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onClick()
      }
      .semantics {
        if (description != label) contentDescription = description
        if (stateDescription != null) this.stateDescription = stateDescription
      },
  ) {
    Text(
      text = label,
      color = content,
      // Arrows and ⏎ are thin glyphs; size them up to sit level with the words.
      fontSize = if (label.none { it.isLetterOrDigit() }) size.fontSize * 1.35f else size.fontSize,
      fontWeight = if (style == KeyStyle.Normal) FontWeight.Normal else FontWeight.SemiBold,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Clip,
    )
    if (style == KeyStyle.Locked) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .padding(bottom = 4.dp)
          .size(4.dp)
          .background(theme.accent, CircleShape),
      )
    }
  }
}

/** A tool, not a key (keyboard, panel): an icon on the bar's own background, lit when on. */
@Composable
private fun ToolButton(
  @DrawableRes icon: Int,
  description: String,
  selected: Boolean,
  size: KeySize,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val theme = LocalTetherTheme.current
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .height(size.height)
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) theme.accent.copy(alpha = 0.16f) else Color.Transparent)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { stateDescription = if (selected) "On" else "Off" },
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = description,
      tint = if (selected) theme.accent else theme.textSecondary,
      modifier = Modifier.size(size.iconSize),
    )
  }
}
