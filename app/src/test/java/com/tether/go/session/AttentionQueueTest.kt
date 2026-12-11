package com.tether.go.session

import com.tether.go.cli.CliToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttentionQueueTest {
  private fun model(id: String, status: SessionStatus, waitingSince: Long? = null) = SessionUiModel(
    session = Session(
      id = id,
      label = id,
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
    statusMessage = "",
    hostKeyPrompt = null,
    waitingSinceMillis = waitingSince,
  )

  private val sessions = listOf(
    model("running", SessionStatus.Running),
    model("late", SessionStatus.Waiting, waitingSince = 300),
    model("early", SessionStatus.Waiting, waitingSince = 100),
    model("down", SessionStatus.Disconnected),
    model("middle", SessionStatus.Waiting, waitingSince = 200),
  )

  @Test
  fun longestWaitingComesFirst() {
    assertEquals(listOf("early", "middle", "late"), AttentionQueue.waiting(sessions).map { it.session.id })
  }

  @Test
  fun fromASessionThatIsNotWaitingJumpToTheHeadOfTheQueue() {
    assertEquals("early", AttentionQueue.next(sessions, currentId = "running")?.session?.id)
    assertEquals("early", AttentionQueue.next(sessions, currentId = null)?.session?.id)
  }

  @Test
  fun fromAWaitingSessionStepThroughTheQueueAndWrap() {
    assertEquals("middle", AttentionQueue.next(sessions, currentId = "early")?.session?.id)
    assertEquals("late", AttentionQueue.next(sessions, currentId = "middle")?.session?.id)
    assertEquals("early", AttentionQueue.next(sessions, currentId = "late")?.session?.id)
  }

  @Test
  fun nothingToJumpToWhenOnlyTheCurrentSessionWaits() {
    val one = listOf(model("only", SessionStatus.Waiting, waitingSince = 5), model("idle", SessionStatus.Idle))
    assertNull(AttentionQueue.next(one, currentId = "only"))
    assertNull(AttentionQueue.next(listOf(model("idle", SessionStatus.Idle)), currentId = "idle"))
  }

  @Test
  fun sessionsOnScreenAreNotCountedAsWaitingElsewhere() {
    val elsewhere = AttentionQueue.waitingElsewhere(sessions, onScreen = setOf("early", "late"))
    assertEquals(listOf("middle"), elsewhere.map { it.session.id })
  }

  @Test
  fun sessionsWithoutARecordedTimeKeepListOrderAfterTimedOnes() {
    val mixed = listOf(
      model("untimed-a", SessionStatus.Waiting),
      model("timed", SessionStatus.Waiting, waitingSince = 50),
      model("untimed-b", SessionStatus.Waiting),
    )
    assertEquals(listOf("timed", "untimed-a", "untimed-b"), AttentionQueue.waiting(mixed).map { it.session.id })
  }
}
