package com.tether.go.session

import com.tether.go.cli.CliToolId
import org.connectbot.terminal.TerminalDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionDetailsTest {
  private val secret = "sk-live-do-not-show"

  private fun session(
    env: Map<String, String> = emptyMap(),
    flags: List<String> = emptyList(),
    toolSessionId: String? = "11111111-2222-3333-4444-555555555555",
    resumeId: String? = null,
  ) = Session(
    id = "s1",
    label = "api",
    hostId = null,
    host = "example.test",
    port = 2222,
    username = "dev",
    cliTool = CliToolId.CLAUDE,
    customBinary = null,
    workingDir = "/srv/api",
    flags = flags,
    env = env,
    privateKeyId = null,
    createdAtMillis = 0,
    updatedAtMillis = 0,
    toolSessionId = toolSessionId,
    resumeToolSessionId = resumeId,
  )

  private fun model(session: Session, status: SessionStatus = SessionStatus.Idle) =
    SessionUiModel(session = session, status = status, statusMessage = "", hostKeyPrompt = null)

  private fun rows(model: SessionUiModel, info: SessionRuntimeInfo? = null, now: Long = 0) =
    sessionDetailRows(model, info, now).associate { it.label to it.value }

  @Test
  fun environmentValuesNeverAppearAnywhere() {
    val model = model(session(env = mapOf("API_TOKEN" to secret, "MODE" to "fast")))
    val all = sessionDetailRows(model, null, 0).joinToString("\n") { "${it.label}=${it.value}" }
    assertFalse(all.contains(secret))
    assertFalse(all.contains("fast"))
    assertEquals("API_TOKEN, MODE (values hidden)", rows(model)["Environment variables"])
    assertTrue(rows(model).getValue("Launch command").contains("API_TOKEN=$HIDDEN_ENV_VALUE"))
  }

  @Test
  fun theLaunchCommandShowsDirectoryToolAndConversation() {
    val pinned = redactedLaunchCommand(session(), resume = false)!!
    assertTrue(pinned, pinned.startsWith("cd '/srv/api' && claude"))
    assertTrue(pinned.contains("--session-id 11111111-2222-3333-4444-555555555555"))
    val resumed = redactedLaunchCommand(session(), resume = true)!!
    assertTrue(resumed.contains("--resume 11111111-2222-3333-4444-555555555555"))
  }

  @Test
  fun anExplicitResumeIsCalledOut() {
    val values = rows(model(session(resumeId = "abc-123", toolSessionId = null)))
    assertEquals("Always resumes abc-123", values["Conversation"])
  }

  @Test
  fun liveFactsOnlyShowWhileConnected() {
    val info = SessionRuntimeInfo(
      connectedSinceMillis = 1_000,
      ptySize = TerminalDimensions(rows = 37, columns = 98),
      hostKeyFingerprint = "SHA256:abc",
      resuming = false,
    )
    val live = rows(model(session(), SessionStatus.Waiting), info, now = 1_000 + 65 * 60_000)
    assertEquals("98 columns × 37 rows", live["Terminal size"])
    assertEquals("1 h 05 min", live["Connected for"])
    assertEquals("SHA256:abc", live["Host key"])

    val ended = rows(model(session(), SessionStatus.Disconnected), info.copy(connectedSinceMillis = null), now = 5_000)
    assertNull(ended["Terminal size"])
    assertNull(ended["Connected for"])
  }

  @Test
  fun elapsedTimeIsCoarse() {
    assertEquals("0 s", formatElapsed(-5))
    assertEquals("45 s", formatElapsed(45_900))
    assertEquals("12 min", formatElapsed(12 * 60_000L + 59_000))
    assertEquals("3 h 00 min", formatElapsed(3 * 3_600_000L))
    assertEquals("2 d 4 h", formatElapsed(52 * 3_600_000L))
  }

  @Test
  fun duplicateLabelsCountUp() {
    assertEquals("api (2)", duplicateLabel("api", listOf("api")))
    assertEquals("api (3)", duplicateLabel("api", listOf("api", "api (2)")))
    assertEquals("api (3)", duplicateLabel("api (2)", listOf("api", "api (2)")))
    assertEquals("release (2024) (2)", duplicateLabel("release (2024)", listOf("release (2024)", "release (2)")))
  }
}
