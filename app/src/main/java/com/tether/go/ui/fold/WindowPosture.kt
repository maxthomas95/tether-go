package com.tether.go.ui.fold

/**
 * The fold of the device where it crosses the app window, in window pixels.
 * A plain value so posture decisions can be unit tested without a device.
 */
data class Hinge(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  /** The fold line runs left to right, giving an upper and a lower half. */
  val isHorizontal: Boolean,
  /** The device is held partly open, like a laptop or a book. */
  val isHalfOpened: Boolean,
  /** The fold physically divides the window (dual-screen devices, or half-open). */
  val isSeparating: Boolean,
)

/** How the window should be laid out. Derived from the window, never the device model. */
enum class WindowPosture {
  /** Cover screen or a slab phone: one pane. */
  Compact,

  /** Unfolded flat, or a tablet: sidebar beside the terminal, with room to split. */
  Expanded,

  /** Half open with the fold horizontal: terminal above, control deck below. */
  Tabletop,

  /** Half open with the fold vertical: list on the left page, terminal on the right. */
  Book,
}

/** Width at which a second pane fits: Material's expanded breakpoint. */
const val EXPANDED_WIDTH_DP = 840f

/** Below this width a vertical fold leaves pages too narrow to hold a pane each. */
private const val MIN_BOOK_WIDTH_DP = 600f

fun resolvePosture(widthDp: Float, hinge: Hinge?): WindowPosture {
  val dividing = hinge != null && (hinge.isHalfOpened || hinge.isSeparating)
  return when {
    dividing && hinge.isHorizontal -> WindowPosture.Tabletop
    dividing && widthDp >= MIN_BOOK_WIDTH_DP -> WindowPosture.Book
    widthDp >= EXPANDED_WIDTH_DP -> WindowPosture.Expanded
    else -> WindowPosture.Compact
  }
}

/** Where two panes meet along one axis: the first pane's extent, then a gap nothing is drawn in. */
data class PaneSplit(val firstPx: Int, val gapPx: Int)

/**
 * Split a content area at the hinge so neither pane sits under it.
 * [contentStartPx] and [contentExtentPx] describe the content area along the
 * split axis in window pixels (it is usually inset from the window by system
 * bars). Returns null when the hinge does not cross the content area usefully,
 * in which case the caller should fall back to an even split.
 */
fun splitAtHinge(hinge: Hinge, contentStartPx: Int, contentExtentPx: Int): PaneSplit? {
  val hingeStart = if (hinge.isHorizontal) hinge.top else hinge.left
  val hingeEnd = if (hinge.isHorizontal) hinge.bottom else hinge.right
  val first = hingeStart - contentStartPx
  val gap = hingeEnd - hingeStart
  val second = contentExtentPx - first - gap
  if (first <= 0 || second <= 0) return null
  return PaneSplit(firstPx = first, gapPx = gap)
}
