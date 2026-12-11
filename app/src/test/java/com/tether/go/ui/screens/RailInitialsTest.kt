package com.tether.go.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class RailInitialsTest {
  @Test
  fun initialsComeFromTheFirstTwoWords() {
    assertEquals("PT", railInitials("Paginate the orders endpoint"))
    assertEquals("DA", railInitials("demo-api"))
    assertEquals("WE", railInitials("web"))
    assertEquals("X", railInitials("x"))
    assertEquals("?", railInitials("  --  "))
    assertEquals("ÉB", railInitials("été bleu"))
  }
}
