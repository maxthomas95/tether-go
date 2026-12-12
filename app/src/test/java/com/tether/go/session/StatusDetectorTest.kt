package com.tether.go.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StatusDetectorTest {
  private val esc = Char(27).toString()
  private val bel = Char(7).toString()

  @Test
  fun outputFlowingSignalsRunning() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "regular output")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
  }

  @Test
  fun oscNotificationSignalsWaiting() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "done ${esc}]9;Claude is waiting$bel")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))
  }

  @Test
  fun silenceProgressesToWaitingThenIdle() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "x")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))

    advanceTimeBy(3_000) // silence -> waiting (after its debounce)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))

    advanceTimeBy(27_500) // total silence -> idle
    runCurrent()
    assertEquals(DetectedState.Idle, detector.stateOf("s"))
  }

  @Test
  fun bellFiresOnceAndCoalesces() = runTest {
    var clock = 10_000L
    val bells = mutableListOf<String>()
    val detector = StatusDetector(this, now = { clock })
    detector.setOnBell { bells.add(it) }
    detector.register("s")

    detector.feedData("s", "a${bel}b")  // fires
    clock = 10_500
    detector.feedData("s", "c$bel")     // within coalesce window -> suppressed
    clock = 13_000
    detector.feedData("s", "d$bel")     // outside window -> fires

    assertEquals(2, bells.size)
  }

  @Test
  fun anAnnouncedWaitDoesNotDecayToIdle() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "Allow this command? ${esc}]9;needs approval$bel")
    advanceTimeBy(10 * 60_000L)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))
  }

  @Test
  fun anAnnouncedWaitSurvivesARedrawUntilTheUserTypes() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "${esc}]9;needs approval$bel")
    advanceTimeBy(600)
    // Folding the phone resizes the PTY and the TUI repaints; that is not an answer.
    detector.feedData("s", "repainted screen")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
    advanceTimeBy(5 * 60_000L)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))
  }

  @Test
  fun typingAnswersAnAnnouncedWait() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "${esc}]9;needs approval$bel")
    advanceTimeBy(60_000)
    detector.noteUserInput("s", "y".toByteArray())
    // No echo from the remote: the wait still ends.
    advanceTimeBy(31_000)
    runCurrent()
    assertEquals(DetectedState.Idle, detector.stateOf("s"))
  }

  @Test
  fun typingThenOutputFollowsTheNormalCadence() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "${esc}]9;needs approval$bel")
    advanceTimeBy(600)
    detector.noteUserInput("s", "y".toByteArray())
    detector.feedData("s", "y\r\nworking")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
    advanceTimeBy(31_000)
    runCurrent()
    assertEquals(DetectedState.Idle, detector.stateOf("s"))
  }

  @Test
  fun terminalRepliesAreNotTheUserAnswering() = runTest {
    val detector = StatusDetector(this)
    detector.register("s")
    detector.feedData("s", "${esc}]9;needs approval$bel")
    advanceTimeBy(600)
    detector.noteUserInput("s", "${esc}[24;80R".toByteArray())
    advanceTimeBy(5 * 60_000L)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))
  }

  @Test
  fun terminalRepliesAreToldApartFromKeys() {
    fun reply(text: String) = isTerminalReply(text.toByteArray(Charsets.ISO_8859_1))
    // Reports the emulator sends by itself.
    assertEquals(true, reply("${esc}[24;80R"))
    assertEquals(true, reply("${esc}[?62;22c"))
    assertEquals(true, reply("${esc}[>0;0;0c"))
    assertEquals(true, reply("${esc}[0n"))
    assertEquals(true, reply("${esc}[8;24;80t"))
    assertEquals(true, reply("${esc}[I"))
    assertEquals(true, reply("${esc}]11;rgb:0000/0000/0000$bel"))
    // Things a person types or taps.
    assertEquals(false, reply("y"))
    assertEquals(false, reply("\r"))
    assertEquals(false, reply(esc))
    assertEquals(false, reply("${esc}[A"))
    assertEquals(false, reply("${esc}[1;5C"))
    assertEquals(false, reply("${esc}[15~"))
    assertEquals(false, reply("${esc}OP"))
    assertEquals(false, reply("${esc}[200~pasted text${esc}[201~"))
  }

  @Test
  fun aRepaintAfterAResizeDoesNotWakeAnIdleSession() = runTest {
    val detector = StatusDetector(this, now = { testScheduler.currentTime })
    detector.register("s")
    detector.feedData("s", "output")
    advanceTimeBy(40_000)
    runCurrent()
    assertEquals(DetectedState.Idle, detector.stateOf("s"))

    // Unfolding the phone resizes the PTY; the shell redraws its prompt.
    detector.noteResize("s")
    advanceTimeBy(200)
    detector.feedData("s", "redrawn prompt")
    advanceTimeBy(10_000)
    runCurrent()
    assertEquals(DetectedState.Idle, detector.stateOf("s"))
  }

  @Test
  fun outputLongAfterAResizeIsActivityAgain() = runTest {
    val detector = StatusDetector(this, now = { testScheduler.currentTime })
    detector.register("s")
    detector.feedData("s", "output")
    advanceTimeBy(40_000)
    detector.noteResize("s")
    advanceTimeBy(5_000)
    detector.feedData("s", "the agent started working")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
  }

  @Test
  fun outputAfterTypingIsActivityEvenRightAfterAResize() = runTest {
    val detector = StatusDetector(this, now = { testScheduler.currentTime })
    detector.register("s")
    detector.feedData("s", "output")
    advanceTimeBy(40_000)

    // Opening the keyboard resizes the PTY; the user then types a command.
    detector.noteResize("s")
    advanceTimeBy(300)
    detector.noteUserInput("s", "ls\r".toByteArray())
    detector.feedData("s", "the command's output")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
  }

  @Test
  fun anAnnouncementRightAfterAResizeStillCounts() = runTest {
    val detector = StatusDetector(this, now = { testScheduler.currentTime })
    detector.register("s")
    detector.feedData("s", "output")
    advanceTimeBy(40_000)
    detector.noteResize("s")
    advanceTimeBy(100)
    detector.feedData("s", "${esc}]9;needs approval$bel")
    advanceTimeBy(600)
    runCurrent()
    assertEquals(DetectedState.Waiting, detector.stateOf("s"))
  }

  @Test
  fun aResizeDoesNotHideARunningSessionsOutput() = runTest {
    val detector = StatusDetector(this, now = { testScheduler.currentTime })
    detector.register("s")
    detector.feedData("s", "working")
    advanceTimeBy(600)
    detector.noteResize("s")
    detector.feedData("s", "still working")
    advanceTimeBy(2_000)
    runCurrent()
    assertEquals(DetectedState.Running, detector.stateOf("s"))
  }
}
