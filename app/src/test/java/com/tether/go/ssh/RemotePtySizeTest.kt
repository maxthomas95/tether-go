package com.tether.go.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemotePtySizeTest {
  private val default = 32 to 96
  private val folded = 40 to 48
  private val unfolded = 44 to 68

  @Test
  fun sizeRequestedBeforeTheChannelOpensBecomesThePtySize() {
    val size = RemotePtySize()

    // The terminal view lays out while SSH is still connecting.
    assertNull(size.request(unfolded))

    assertEquals(unfolded, size.sizeForNewPty(default))
    assertNull(size.channelOpened(unfolded))
    // The view reporting the same grid again must not resend it.
    assertNull(size.request(unfolded))
  }

  @Test
  fun fallbackIsUsedOnlyUntilTheViewReportsASize() {
    val size = RemotePtySize()

    assertEquals(default, size.sizeForNewPty(default))
    assertNull(size.channelOpened(default))

    assertEquals(unfolded, size.request(unfolded))
    assertEquals(unfolded, size.sizeForNewPty(default))
  }

  @Test
  fun sizeThatArrivesWhileThePtyIsOpeningIsSentOnceTheChannelIsOpen() {
    val size = RemotePtySize()
    val openingWith = size.sizeForNewPty(default)

    assertNull(size.request(unfolded))

    assertEquals(unfolded, size.channelOpened(openingWith))
    assertNull(size.request(unfolded))
  }

  @Test
  fun foldingAndUnfoldingSendsEachNewGridOnce() {
    val size = RemotePtySize()
    size.request(unfolded)
    size.channelOpened(size.sizeForNewPty(default))

    assertEquals(folded, size.request(folded))
    assertNull(size.request(folded))
    assertEquals(unfolded, size.request(unfolded))
  }

  @Test
  fun reconnectReopensAtTheLastRequestedSizeWithoutTheViewAskingAgain() {
    val size = RemotePtySize()
    size.request(unfolded)
    size.channelOpened(size.sizeForNewPty(default))
    size.request(folded)

    size.channelClosed()

    // The same view is still on screen and will not report its grid again.
    assertEquals(folded, size.sizeForNewPty(default))
    assertNull(size.channelOpened(folded))
    assertNull(size.request(folded))
  }

  @Test
  fun nothingIsSentWhileTheChannelIsClosed() {
    val size = RemotePtySize()
    size.request(unfolded)
    size.channelOpened(unfolded)
    size.channelClosed()

    assertNull(size.request(folded))
    assertEquals(folded, size.sizeForNewPty(default))
  }
}
