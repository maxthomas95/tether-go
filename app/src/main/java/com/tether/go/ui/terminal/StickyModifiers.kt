package com.tether.go.ui.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.connectbot.terminal.ModifierManager

enum class ModifierKey { Ctrl, Alt, Shift }

enum class ModifierState {
  Off,

  /** Applies to the next key, then turns itself off. */
  Once,

  /** Applies to every key until tapped off. */
  Locked,
}

/** libvterm's modifier bits (`VTermModifier`). */
const val VTERM_MOD_SHIFT = 1
const val VTERM_MOD_ALT = 2
const val VTERM_MOD_CTRL = 4

/**
 * On-screen Ctrl, Alt and Shift for a touch keyboard that has none. Tap once
 * for the next key only, again to lock, again to release. The terminal reads
 * this for typed keys (it implements termlib's [ModifierManager]); quick-bar
 * keys read it through [consumeMask].
 */
class StickyModifiers : ModifierManager {
  private var ctrl by mutableStateOf(ModifierState.Off)
  private var alt by mutableStateOf(ModifierState.Off)
  private var shift by mutableStateOf(ModifierState.Off)

  fun stateOf(key: ModifierKey): ModifierState = when (key) {
    ModifierKey.Ctrl -> ctrl
    ModifierKey.Alt -> alt
    ModifierKey.Shift -> shift
  }

  /** Off -> Once -> Locked -> Off. */
  fun cycle(key: ModifierKey) {
    val next = when (stateOf(key)) {
      ModifierState.Off -> ModifierState.Once
      ModifierState.Once -> ModifierState.Locked
      ModifierState.Locked -> ModifierState.Off
    }
    set(key, next)
  }

  /** The active modifiers as libvterm bits, without consuming one-shot ones. */
  fun mask(): Int =
    (if (shift != ModifierState.Off) VTERM_MOD_SHIFT else 0) or
      (if (alt != ModifierState.Off) VTERM_MOD_ALT else 0) or
      (if (ctrl != ModifierState.Off) VTERM_MOD_CTRL else 0)

  /** The active modifiers for one key press; one-shot modifiers are used up. */
  fun consumeMask(): Int = mask().also { clearTransients() }

  override fun isCtrlActive(): Boolean = ctrl != ModifierState.Off

  override fun isAltActive(): Boolean = alt != ModifierState.Off

  override fun isShiftActive(): Boolean = shift != ModifierState.Off

  override fun clearTransients() {
    ModifierKey.entries.forEach { key ->
      if (stateOf(key) == ModifierState.Once) set(key, ModifierState.Off)
    }
  }

  private fun set(key: ModifierKey, state: ModifierState) {
    when (key) {
      ModifierKey.Ctrl -> ctrl = state
      ModifierKey.Alt -> alt = state
      ModifierKey.Shift -> shift = state
    }
  }
}
