package com.tether.go.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupSummaryTest {
  @Test
  fun anOpenGroupShowsWhatIsLiveOrElseWhatIsSaved() {
    assertEquals("2 active", groupSummary(activeCount = 2, total = 5, collapsed = false))
    assertEquals("5 saved", groupSummary(activeCount = 0, total = 5, collapsed = false))
  }

  @Test
  fun aFoldedGroupCarriesBothNumbers() {
    assertEquals("5 sessions · 2 active", groupSummary(activeCount = 2, total = 5, collapsed = true))
    assertEquals("1 session · 1 active", groupSummary(activeCount = 1, total = 1, collapsed = true))
    assertEquals("3 saved", groupSummary(activeCount = 0, total = 3, collapsed = true))
  }
}
