package com.tether.go.ui.fold

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitViewTest {
  @Test
  fun theNewlyOpenedCompanionTakesTheSecondPane() {
    val split = SplitView(companionId = "b")
    assertEquals("a" to "b", split.panes(focusedId = "a"))
  }

  @Test
  fun movingFocusKeepsBothPanesWhereTheyAre() {
    val split = SplitView(companionId = "b")
    val before = split.panes(focusedId = "a")

    // The user taps pane "b": navigation now points at "b".
    val after = split.focusCompanion(previousFocusId = "a")

    assertEquals("a", after.companionId)
    assertEquals(before, after.panes(focusedId = "b"))
    // And back again.
    assertEquals(before, after.focusCompanion(previousFocusId = "b").panes(focusedId = "a"))
  }

  @Test
  fun replacingTheFocusedSessionLeavesTheCompanionInPlace() {
    val split = SplitView(companionId = "b").focusCompanion(previousFocusId = "a")
    // Focus is on "b" in the second pane; the switcher replaces it with "c".
    assertEquals("a" to "c", split.panes(focusedId = "c"))
  }

  @Test
  fun orientationTogglesWithoutMovingSessions() {
    val split = SplitView(companionId = "b", stacked = true)
    val sideBySide = split.toggleOrientation()
    assertEquals(false, sideBySide.stacked)
    assertEquals(split.panes("a"), sideBySide.panes("a"))
  }

  @Test
  fun aSplitEndsWhenItsCompanionIsRemovedOrBecomesTheFocus() {
    val split = SplitView(companionId = "b")
    assertEquals(split, split.reconcile(focusedId = "a", existingIds = setOf("a", "b")))
    assertNull(split.reconcile(focusedId = "a", existingIds = setOf("a")))
    assertNull(split.reconcile(focusedId = "b", existingIds = setOf("a", "b")))
    assertNull(split.reconcile(focusedId = null, existingIds = setOf("a", "b")))
    assertNull((null as SplitView?).reconcile(focusedId = "a", existingIds = setOf("a")))
  }
}
