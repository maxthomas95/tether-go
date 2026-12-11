package com.tether.go.session

import com.tether.go.cli.CliToolId
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionStatusLineTest {
  private fun model(status: SessionStatus, message: String) = SessionUiModel(
    session = Session(
      id = "s",
      label = "s",
      hostId = null,
      host = "host",
      port = 22,
      username = "dev",
      cliTool = CliToolId.CLAUDE,
      customBinary = null,
      workingDir = null,
      flags = emptyList(),
      env = emptyMap(),
      privateKeyId = null,
      createdAtMillis = 0,
      updatedAtMillis = 0,
    ),
    status = status,
    statusMessage = message,
    hostKeyPrompt = null,
  )

  @Test
  fun aLiveSessionShowsItsAgentStateNotTheTransportMessage() {
    val transport = "xterm-256color shell connected"
    assertEquals("Waiting for you", model(SessionStatus.Waiting, transport).statusLine)
    assertEquals("Idle", model(SessionStatus.Idle, transport).statusLine)
    assertEquals("Running", model(SessionStatus.Running, transport).statusLine)
  }

  @Test
  fun connectingAndFailedSessionsKeepTheTransportMessage() {
    assertEquals("Authenticating", model(SessionStatus.Connecting, "Authenticating").statusLine)
    assertEquals("Disconnected", model(SessionStatus.Disconnected, "Disconnected").statusLine)
    assertEquals("Connection refused", model(SessionStatus.Error, "Connection refused").statusLine)
  }
}
