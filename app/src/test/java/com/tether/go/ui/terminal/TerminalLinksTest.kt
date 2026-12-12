package com.tether.go.ui.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalLinksTest {
  @Test
  fun webLinksOpen() {
    assertTrue(isOpenableTerminalLink("https://github.com/owner/repo/pull/18"))
    assertTrue(isOpenableTerminalLink("http://localhost:3000/health?x=1#top"))
    assertTrue(isOpenableTerminalLink("  HTTPS://Example.com  "))
  }

  @Test
  fun otherSchemesNeverLeaveTheTerminal() {
    for (url in listOf(
      "file:///sdcard/Download/key.pem",
      "content://com.android.contacts/contacts/1",
      "intent://scan/#Intent;scheme=zxing;end",
      "tel:+15555550100",
      "sms:+15555550100",
      "market://details?id=com.example",
      "javascript:alert(1)",
      "ssh://host",
    )) {
      assertFalse(url, isOpenableTerminalLink(url))
    }
  }

  @Test
  fun malformedOrHostlessLinksDoNotOpen() {
    assertFalse(isOpenableTerminalLink(""))
    assertFalse(isOpenableTerminalLink("not a url"))
    assertFalse(isOpenableTerminalLink("https://"))
    assertFalse(isOpenableTerminalLink("https:///path-only"))
    assertFalse(isOpenableTerminalLink("example.com"))
  }
}
