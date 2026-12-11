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

/**
 * Answering an agent: its prompts are menus (arrows, Enter, a digit), yes/no
 * questions, or a text box. These lead the bar so they are on screen without
 * scrolling on a folded phone.
 */
val ANSWER_KEYS: List<QuickKeySpec> = listOf(
  QuickKeySpec("Esc", "Escape", QuickAction.Key(VTermKey.ESCAPE)),
  QuickKeySpec("↑", "Up", QuickAction.Key(VTermKey.UP)),
  QuickKeySpec("↓", "Down", QuickAction.Key(VTermKey.DOWN)),
  QuickKeySpec("⏎", "Enter", QuickAction.Key(VTermKey.ENTER)),
  QuickKeySpec("1", "1", QuickAction.Character('1')),
  QuickKeySpec("2", "2", QuickAction.Character('2')),
  QuickKeySpec("3", "3", QuickAction.Character('3')),
  QuickKeySpec("Y", "y", QuickAction.Character('y')),
  QuickKeySpec("N", "n", QuickAction.Character('n')),
  // A bare line feed (what Ctrl+J types): Claude Code and Codex both read it
  // as "new line without sending", which a touch keyboard's Enter cannot say.
  // It is sent as the character, not as Ctrl+J, which the emulator would
  // encode as an escape sequence.
  QuickKeySpec("⇧⏎", "New line without sending", QuickAction.Chord(0, '\n')),
)

/** Everything else a touch keyboard lacks. The sticky modifiers sit in front of these. */
val CONTROL_KEYS: List<QuickKeySpec> = listOf(
  QuickKeySpec("Tab", "Tab", QuickAction.Key(VTermKey.TAB)),
  QuickKeySpec("←", "Left", QuickAction.Key(VTermKey.LEFT)),
  QuickKeySpec("→", "Right", QuickAction.Key(VTermKey.RIGHT)),
  QuickKeySpec("PgUp", "Page up", QuickAction.Key(VTermKey.PAGEUP)),
  QuickKeySpec("PgDn", "Page down", QuickAction.Key(VTermKey.PAGEDOWN)),
  QuickKeySpec("Home", "Home", QuickAction.Key(VTermKey.HOME)),
  QuickKeySpec("End", "End", QuickAction.Key(VTermKey.END)),
  QuickKeySpec("^C", "Control C", QuickAction.Chord(VTERM_MOD_CTRL, 'c')),
  QuickKeySpec("^D", "Control D", QuickAction.Chord(VTERM_MOD_CTRL, 'd')),
  QuickKeySpec("/", "Slash", QuickAction.Character('/')),
  QuickKeySpec("Paste", "Paste from the clipboard", QuickAction.Paste),
)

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
