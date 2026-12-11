package com.tether.go.ui.fold

/**
 * A second session shown beside the focused one on a wide window.
 *
 * Navigation always points at the focused session, so everything that already
 * follows navigation (folding to the cover screen, a notification tap, the
 * back stack) keeps working with one session; this only remembers who shares
 * the screen and where.
 */
data class SplitView(
  /** The session in the pane that does not have focus. */
  val companionId: String,
  /** Panes are one above the other (full width each) instead of side by side. */
  val stacked: Boolean = true,
  /** The companion occupies the first pane (left, or top when stacked). */
  val companionFirst: Boolean = false,
) {
  /** Sessions in screen order: first pane, second pane. */
  fun panes(focusedId: String): Pair<String, String> =
    if (companionFirst) companionId to focusedId else focusedId to companionId

  /**
   * Focus moved to the companion's pane. Neither pane moves on screen:
   * [previousFocusId] becomes the companion, in the pane it was already in.
   */
  fun focusCompanion(previousFocusId: String): SplitView =
    copy(companionId = previousFocusId, companionFirst = !companionFirst)

  fun toggleOrientation(): SplitView = copy(stacked = !stacked)
}

/**
 * Drop a split that no longer makes sense: its companion was removed, nothing
 * is focused, or the companion itself became the focused session.
 */
fun SplitView?.reconcile(focusedId: String?, existingIds: Set<String>): SplitView? =
  this?.takeIf { focusedId != null && it.companionId != focusedId && it.companionId in existingIds }

/**
 * Which sessions were on screen, kept for the life of the process (the
 * foreground service owns it). Leaving the app with the back key closes the
 * activity; reopening it returns to the same sessions instead of an empty pane.
 */
class WorkspaceMemory {
  var focusedSessionId: String? = null
  var split: SplitView? = null
}
