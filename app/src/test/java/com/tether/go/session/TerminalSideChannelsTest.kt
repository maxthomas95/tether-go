package com.tether.go.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalSideChannelsTest {
  @Test
  fun clipboardCopiesNeedTheSettingAndSomeText() {
    assertEquals("git status", terminalClipboardText("git status", enabled = true))
    assertNull(terminalClipboardText("git status", enabled = false))
    assertNull(terminalClipboardText("", enabled = true))
  }

  @Test
  fun anOversizedClipboardCopyIsDroppedNotTruncated() {
    val atLimit = "x".repeat(TERMINAL_CLIPBOARD_MAX_CHARS)
    assertEquals(atLimit, terminalClipboardText(atLimit, enabled = true))
    assertNull(terminalClipboardText(atLimit + "x", enabled = true))
  }

  @Test
  fun aReplyIsOneTrimmedLine() {
    assertEquals("yes, go ahead", replyLine("  yes, go ahead \n"))
    assertEquals("run the tests", replyLine("run the tests"))
  }

  @Test
  fun aReplyCannotCarryControlCharacters() {
    val esc = Char(27)
    assertEquals("first second[31m", replyLine("first\r\n second$esc[31m\u0007"))
    assertEquals("ab", replyLine("a\u0003b\u007f"))
  }

  @Test
  fun anEmptyReplySendsNothing() {
    assertNull(replyLine(null))
    assertNull(replyLine(""))
    assertNull(replyLine(" \n\t "))
  }

  @Test
  fun aReplyIsCapped() {
    assertEquals(REPLY_MAX_CHARS, replyLine("y".repeat(REPLY_MAX_CHARS + 50))!!.length)
  }
}
