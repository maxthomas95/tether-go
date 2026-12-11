package com.tether.go.ui.fold

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WindowPostureTest {
  // Pixel 9 Pro Fold inner display, portrait: 2076 x 2152 px, fold down the middle.
  private fun verticalFold(halfOpened: Boolean, separating: Boolean = halfOpened) =
    Hinge(left = 1038, top = 0, right = 1038, bottom = 2152, isHorizontal = false, isHalfOpened = halfOpened, isSeparating = separating)

  // The same device rotated: the fold runs left to right.
  private fun horizontalFold(halfOpened: Boolean) =
    Hinge(left = 0, top = 1038, right = 2152, bottom = 1038, isHorizontal = true, isHalfOpened = halfOpened, isSeparating = halfOpened)

  @Test
  fun coverScreenAndSlabPhonesAreCompact() {
    assertEquals(WindowPosture.Compact, resolvePosture(widthDp = 411f, hinge = null))
    assertEquals(WindowPosture.Compact, resolvePosture(widthDp = 839f, hinge = null))
  }

  @Test
  fun unfoldedFlatIsExpandedEvenThoughAFoldIsReported() {
    assertEquals(WindowPosture.Expanded, resolvePosture(widthDp = 852f, hinge = verticalFold(halfOpened = false)))
    assertEquals(WindowPosture.Expanded, resolvePosture(widthDp = 883f, hinge = horizontalFold(halfOpened = false)))
    assertEquals(WindowPosture.Expanded, resolvePosture(widthDp = 1280f, hinge = null))
  }

  @Test
  fun halfOpenWithAHorizontalFoldIsTabletop() {
    assertEquals(WindowPosture.Tabletop, resolvePosture(widthDp = 883f, hinge = horizontalFold(halfOpened = true)))
  }

  @Test
  fun halfOpenWithAVerticalFoldIsBook() {
    assertEquals(WindowPosture.Book, resolvePosture(widthDp = 852f, hinge = verticalFold(halfOpened = true)))
  }

  @Test
  fun aSeparatingFoldDividesTheWindowEvenWhenFlat() {
    // Dual-screen devices report a flat fold that still splits the window.
    assertEquals(
      WindowPosture.Book,
      resolvePosture(widthDp = 1100f, hinge = verticalFold(halfOpened = false, separating = true)),
    )
  }

  @Test
  fun aVerticalFoldInANarrowWindowDoesNotMakeTwoPages() {
    // For example the app in a narrow split-screen slot that the fold crosses.
    assertEquals(WindowPosture.Compact, resolvePosture(widthDp = 420f, hinge = verticalFold(halfOpened = true)))
  }

  @Test
  fun panesMeetAtTheHingeMeasuredFromTheContentArea() {
    // Content starts below a 120 px status bar and is 1980 px tall.
    val split = splitAtHinge(horizontalFold(halfOpened = true), contentStartPx = 120, contentExtentPx = 1980)
    assertEquals(PaneSplit(firstPx = 918, gapPx = 0), split)
  }

  @Test
  fun aPhysicalGapIsKeptClearOfBothPanes() {
    val gapped = Hinge(left = 1000, top = 0, right = 1084, bottom = 1800, isHorizontal = false, isHalfOpened = false, isSeparating = true)
    assertEquals(PaneSplit(firstPx = 1000, gapPx = 84), splitAtHinge(gapped, contentStartPx = 0, contentExtentPx = 2084))
  }

  @Test
  fun aHingeOutsideTheContentAreaGivesNoSplit() {
    assertNull(splitAtHinge(horizontalFold(halfOpened = true), contentStartPx = 1100, contentExtentPx = 900))
    assertNull(splitAtHinge(horizontalFold(halfOpened = true), contentStartPx = 0, contentExtentPx = 1038))
  }
}
