package com.tether.go.ui.terminal

import org.connectbot.terminal.VTermKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickKeysTest {
  private class Recorder : KeySink {
    val events = ArrayList<String>()

    override fun key(modifiers: Int, vtermKey: Int) {
      events += "key($modifiers,$vtermKey)"
    }

    override fun character(modifiers: Int, codePoint: Int) {
      events += "char($modifiers,${String(Character.toChars(codePoint))})"
    }

    override fun paste(text: String) {
      events += "paste($text)"
    }
  }

  private fun send(action: QuickAction, modifiers: StickyModifiers = StickyModifiers(), clipboard: String? = null): List<String> {
    val recorder = Recorder()
    sendQuickAction(action, recorder, modifiers) { clipboard }
    return recorder.events
  }

  @Test
  fun aModifierTappedOnceAppliesToOneKey() {
    val modifiers = StickyModifiers()
    modifiers.cycle(ModifierKey.Ctrl)
    assertEquals(ModifierState.Once, modifiers.stateOf(ModifierKey.Ctrl))
    assertTrue(modifiers.isCtrlActive())

    assertEquals(listOf("char($VTERM_MOD_CTRL,/)"), send(QuickAction.Character('/'), modifiers))
    assertEquals(ModifierState.Off, modifiers.stateOf(ModifierKey.Ctrl))
    assertEquals(listOf("char(0,/)"), send(QuickAction.Character('/'), modifiers))
  }

  @Test
  fun aModifierTappedTwiceStaysUntilReleased() {
    val modifiers = StickyModifiers()
    modifiers.cycle(ModifierKey.Shift)
    modifiers.cycle(ModifierKey.Shift)
    assertEquals(ModifierState.Locked, modifiers.stateOf(ModifierKey.Shift))

    repeat(2) {
      assertEquals(listOf("key($VTERM_MOD_SHIFT,${VTermKey.TAB})"), send(QuickAction.Key(VTermKey.TAB), modifiers))
    }
    modifiers.cycle(ModifierKey.Shift)
    assertFalse(modifiers.isShiftActive())
  }

  @Test
  fun modifiersCombineAndOnlyTheOneShotOnesClear() {
    val modifiers = StickyModifiers()
    modifiers.cycle(ModifierKey.Alt)
    modifiers.cycle(ModifierKey.Ctrl)
    modifiers.cycle(ModifierKey.Ctrl)
    assertEquals(VTERM_MOD_ALT or VTERM_MOD_CTRL, modifiers.mask())

    // The terminal calls this after a typed key.
    modifiers.clearTransients()
    assertEquals(VTERM_MOD_CTRL, modifiers.mask())
  }

  @Test
  fun aFixedChordLeavesStickyModifiersAlone() {
    val modifiers = StickyModifiers()
    modifiers.cycle(ModifierKey.Alt)
    assertEquals(listOf("char($VTERM_MOD_CTRL,c)"), send(QuickAction.Chord(VTERM_MOD_CTRL, 'c'), modifiers))
    assertEquals(ModifierState.Once, modifiers.stateOf(ModifierKey.Alt))
  }

  @Test
  fun pasteSendsTheClipboardAsOnePaste() {
    assertEquals(listOf("paste(git status\nls)"), send(QuickAction.Paste, clipboard = "git status\nls"))
  }

  @Test
  fun pasteWithNothingOnTheClipboardSendsNothing() {
    assertEquals(emptyList<String>(), send(QuickAction.Paste, clipboard = null))
    assertEquals(emptyList<String>(), send(QuickAction.Paste, clipboard = ""))
  }

  @Test
  fun typedTextGoesCodePointByCodePoint() {
    val recorder = Recorder()
    recorder.typeText("ok 👍")
    assertEquals(listOf("char(0,o)", "char(0,k)", "char(0, )", "char(0,👍)"), recorder.events)
  }

  @Test
  fun theNewLineKeyIsALineFeedNotEnter() {
    val newLine = ALL_QUICK_KEYS.single { it.description == "New line without sending" }
    assertEquals(listOf("char(0,\n)"), send(newLine.action))
  }

  @Test
  fun everyKeyHasADistinctLabelAndADescription() {
    val all = ALL_QUICK_KEYS
    assertEquals(all.size, all.map { it.label }.toSet().size)
    assertTrue(all.all { it.description.isNotBlank() })
  }

  @Test
  fun everyModifierIsOnTheBarOrInThePanelExactlyOnce() {
    val modifiers = (BAR_KEY_GROUPS + MORE_KEY_GROUPS).flatten().filterIsInstance<QuickSlot.Modifier>().map { it.key }
    assertEquals(ModifierKey.entries.toList(), modifiers.sortedBy { it.ordinal })
  }

  @Test
  fun panelGroupsAreFullRowsOfSix() {
    // Each group fills one row on a folded phone; a short group leaves a gap.
    assertTrue(MORE_KEY_GROUPS.all { it.size == 6 })
  }

  @Test
  fun answeringKeysStayOneTapAway() {
    // Esc, the menu arrows and Enter answer most agent prompts without the panel.
    val bar = BAR_KEY_GROUPS.flatten().filterIsInstance<QuickSlot.Key>().map { it.spec.description } + ENTER_KEY.description
    assertTrue(bar.containsAll(listOf("Escape", "Up", "Down", "Enter")))
  }
}
