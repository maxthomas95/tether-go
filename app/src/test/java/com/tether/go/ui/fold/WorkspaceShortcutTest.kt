package com.tether.go.ui.fold

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceShortcutTest {
  @Test
  fun ctrlShiftLettersMapToWorkspaceActions() {
    fun shortcut(keyCode: Int) = workspaceShortcutFor(keyCode, ctrl = true, shift = true, alt = false)
    assertEquals(WorkspaceShortcut.SwitchSession, shortcut(KeyEvent.KEYCODE_P))
    assertEquals(WorkspaceShortcut.NextWaiting, shortcut(KeyEvent.KEYCODE_N))
    assertEquals(WorkspaceShortcut.OtherPane, shortcut(KeyEvent.KEYCODE_O))
    assertEquals(WorkspaceShortcut.ToggleSplit, shortcut(KeyEvent.KEYCODE_S))
    assertEquals(WorkspaceShortcut.ToggleSidebar, shortcut(KeyEvent.KEYCODE_B))
  }

  @Test
  fun keysTheRemoteProgramNeedsAreNeverTaken() {
    // Ctrl+P (history / Claude), Ctrl+N, Ctrl+S, Ctrl+B (tmux prefix) and Ctrl+O belong to the terminal.
    for (key in listOf(KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_O)) {
      assertNull(workspaceShortcutFor(key, ctrl = true, shift = false, alt = false))
      assertNull(workspaceShortcutFor(key, ctrl = false, shift = true, alt = false))
      assertNull(workspaceShortcutFor(key, ctrl = false, shift = false, alt = false))
      assertNull(workspaceShortcutFor(key, ctrl = true, shift = true, alt = true))
    }
    assertNull(workspaceShortcutFor(KeyEvent.KEYCODE_C, ctrl = true, shift = true, alt = false))
  }
}
