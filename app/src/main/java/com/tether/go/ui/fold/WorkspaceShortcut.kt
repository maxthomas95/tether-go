package com.tether.go.ui.fold

import android.view.KeyEvent

/**
 * Hardware-keyboard shortcuts for moving around the workspace. They all use
 * Ctrl+Shift, which a terminal cannot tell apart from plain Ctrl for letters,
 * so taking them away from the remote program costs it nothing.
 */
enum class WorkspaceShortcut {
  /** Ctrl+Shift+P: the session switcher (desktop Tether's Ctrl+P). */
  SwitchSession,

  /** Ctrl+Shift+N: jump to the next session that is waiting. */
  NextWaiting,

  /** Ctrl+Shift+O: move focus to the other pane of a split. */
  OtherPane,

  /** Ctrl+Shift+S: open or close the split view. */
  ToggleSplit,

  /** Ctrl+Shift+B: collapse or expand the session sidebar. */
  ToggleSidebar,
}

fun workspaceShortcutFor(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): WorkspaceShortcut? {
  if (!ctrl || !shift || alt) return null
  return when (keyCode) {
    KeyEvent.KEYCODE_P -> WorkspaceShortcut.SwitchSession
    KeyEvent.KEYCODE_N -> WorkspaceShortcut.NextWaiting
    KeyEvent.KEYCODE_O -> WorkspaceShortcut.OtherPane
    KeyEvent.KEYCODE_S -> WorkspaceShortcut.ToggleSplit
    KeyEvent.KEYCODE_B -> WorkspaceShortcut.ToggleSidebar
    else -> null
  }
}
