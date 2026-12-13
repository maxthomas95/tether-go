package com.tether.go.ui.terminal

import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.VTermKey

/** Where quick-bar input goes. The terminal emulator in the app; a recorder in tests. */
interface KeySink {
  fun key(modifiers: Int, vtermKey: Int)

  fun character(modifiers: Int, codePoint: Int)

  /** Pasted text, wrapped in bracketed-paste markers when the remote asked for them. */
  fun paste(text: String)
}

/** What a quick-bar key does. Every action ends as bytes on PTY stdin, nothing else. */
sealed interface QuickAction {
  /** A named key (arrows, Esc, Enter). Sticky modifiers apply. */
  data class Key(val vtermKey: Int) : QuickAction

  /** A printable character. Sticky modifiers apply. */
  data class Character(val char: Char) : QuickAction

  /** A fixed chord such as Ctrl+C. Sticky modifiers are left alone. */
  data class Chord(val modifiers: Int, val char: Char) : QuickAction

  /** The Android clipboard's text, as a paste. */
  data object Paste : QuickAction
}

class QuickKeySpec(
  val label: String,
  /** Spoken by screen readers; the label is often a symbol. */
  val description: String,
  val action: QuickAction,
)

/** One place on the bar: a key, or a sticky modifier toggle. */
sealed interface QuickSlot {
  data class Key(val spec: QuickKeySpec) : QuickSlot

  data class Modifier(val key: ModifierKey) : QuickSlot
}

private fun key(label: String, description: String, action: QuickAction) =
  QuickSlot.Key(QuickKeySpec(label, description, action))

/**
 * The bar's keys between the tool buttons and Enter: what answering an agent
 * and editing a prompt need most. Agent prompts are menus (arrows, Enter) and
 * Esc backs out; Tab and Ctrl cover the shell. Every key is on screen at once,
 * so there is nothing to scroll for.
 */
val BAR_KEY_GROUPS: List<List<QuickSlot>> = listOf(
  listOf(
    key("Esc", "Escape", QuickAction.Key(VTermKey.ESCAPE)),
    key("Tab", "Tab", QuickAction.Key(VTermKey.TAB)),
    QuickSlot.Modifier(ModifierKey.Ctrl),
  ),
  listOf(
    key("↑", "Up", QuickAction.Key(VTermKey.UP)),
    key("↓", "Down", QuickAction.Key(VTermKey.DOWN)),
  ),
)

/** Enter ends the bar, wider and in the accent color: it sends. */
val ENTER_KEY = QuickKeySpec("⏎", "Enter", QuickAction.Key(VTermKey.ENTER))

/** The "more keys" panel: three rows of six, by what they are for. */
val MORE_KEY_GROUPS: List<List<QuickSlot>> = listOf(
  // Answering an agent: menu digits and yes/no.
  listOf(
    key("1", "1", QuickAction.Character('1')),
    key("2", "2", QuickAction.Character('2')),
    key("3", "3", QuickAction.Character('3')),
    key("Y", "y", QuickAction.Character('y')),
    key("N", "n", QuickAction.Character('n')),
    // A bare line feed (what Ctrl+J types): Claude Code and Codex both read it
    // as "new line without sending", which a touch keyboard's Enter cannot say.
    // It is sent as the character, not as Ctrl+J, which the emulator would
    // encode as an escape sequence.
    key("⇧⏎", "New line without sending", QuickAction.Chord(0, '\n')),
  ),
  // Interrupting, and what else a touch keyboard lacks.
  listOf(
    key("^C", "Control C", QuickAction.Chord(VTERM_MOD_CTRL, 'c')),
    key("^D", "Control D", QuickAction.Chord(VTERM_MOD_CTRL, 'd')),
    key("/", "Slash", QuickAction.Character('/')),
    key("Paste", "Paste from the clipboard", QuickAction.Paste),
    QuickSlot.Modifier(ModifierKey.Alt),
    QuickSlot.Modifier(ModifierKey.Shift),
  ),
  // Moving around.
  listOf(
    key("←", "Left", QuickAction.Key(VTermKey.LEFT)),
    key("→", "Right", QuickAction.Key(VTermKey.RIGHT)),
    key("Home", "Home", QuickAction.Key(VTermKey.HOME)),
    key("End", "End", QuickAction.Key(VTermKey.END)),
    key("PgUp", "Page up", QuickAction.Key(VTermKey.PAGEUP)),
    key("PgDn", "Page down", QuickAction.Key(VTermKey.PAGEDOWN)),
  ),
)

/** Every key the bar and the panel offer, for tests and the tabletop deck. */
val ALL_QUICK_KEYS: List<QuickKeySpec> =
  (BAR_KEY_GROUPS + MORE_KEY_GROUPS).flatten().filterIsInstance<QuickSlot.Key>().map { it.spec } + ENTER_KEY

/**
 * Send [action] to [sink]. [clipboard] is read only for [QuickAction.Paste].
 * One-shot sticky modifiers are used up by the keys they apply to.
 */
fun sendQuickAction(
  action: QuickAction,
  sink: KeySink,
  modifiers: StickyModifiers,
  clipboard: () -> String?,
) {
  when (action) {
    is QuickAction.Key -> sink.key(modifiers.consumeMask(), action.vtermKey)
    is QuickAction.Character -> sink.character(modifiers.consumeMask(), action.char.code)
    is QuickAction.Chord -> sink.character(action.modifiers, action.char.code)
    QuickAction.Paste -> clipboard()?.takeIf { it.isNotEmpty() }?.let(sink::paste)
  }
}

/** The terminal emulator as a [KeySink]. */
fun TerminalEmulator.asKeySink(): KeySink = object : KeySink {
  override fun key(modifiers: Int, vtermKey: Int) = dispatchKey(modifiers, vtermKey)

  override fun character(modifiers: Int, codePoint: Int) = dispatchCharacter(modifiers, codePoint)

  override fun paste(text: String) = pasteText(text)
}

/** Type [text] into the PTY one code point at a time (dictated text, quick replies). */
fun KeySink.typeText(text: String) {
  var index = 0
  while (index < text.length) {
    val codePoint = text.codePointAt(index)
    character(0, codePoint)
    index += Character.charCount(codePoint)
  }
}
