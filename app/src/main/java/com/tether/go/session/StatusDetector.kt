package com.tether.go.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Inferred activity state for a connected session (a passive, render-free signal). */
enum class DetectedState { Starting, Running, Waiting, Idle }

/**
 * Passive status detection, ported from desktop Tether's `StatusDetector`.
 *
 * Observes a *copy* of each session's PTY output and infers whether the CLI is
 * running, waiting for the user, or idle — without parsing or altering what the
 * terminal renders (preserving the dumb-pipe invariant). Detection layers:
 *  1. OSC 9 notification sequence (Claude Code emits this at end-of-turn) -> Waiting.
 *  2. BEL (0x07) -> a coalesced bell signal.
 *  3. Silence: no output for [waitingTimeoutMs] -> Waiting, [idleTimeoutMs] -> Idle.
 * Output flowing -> Running. No remote hooks are used; we are only an SSH client,
 * so unlike desktop there is no end-of-turn hook signal to lean on.
 *
 * A wait inferred from silence is a guess, so it decays to Idle. A wait the CLI
 * announced with an OSC 9 notification is not: the session stays Waiting until
 * the user types into it ([noteUserInput]), however long that takes, so a
 * prompt asked ten minutes ago is still in the attention queue.
 *
 * All methods must be called on the same (Main) thread that backs [scope].
 */
class StatusDetector(
  private val scope: CoroutineScope,
  private val waitingTimeoutMs: Long = 3_000,
  private val idleTimeoutMs: Long = 30_000,
  private val debounceMs: Long = 500,
  private val bellCoalesceMs: Long = 2_000,
  private val resizeRepaintMs: Long = 1_500,
  private val now: () -> Long = { System.currentTimeMillis() },
) {
  private val esc = Char(27)
  private val bel = Char(7)
  // ESC ] 9 ; <text> (BEL | ESC \) — built from interpolated control chars so the
  // source carries no literal control bytes.
  private val oscNotification = Regex("$esc\\]9;[^$bel$esc]*(?:$bel|$esc\\\\)")
  private val bufferMax = 4096

  private val states = HashMap<String, DetectedState>()
  private val buffers = HashMap<String, String>()
  private val lastBellAt = HashMap<String, Long>()
  private val lastResizeAt = HashMap<String, Long>()
  /** Sessions that announced they need the user and have not been typed into since. */
  private val unanswered = HashSet<String>()
  private val silenceJobs = HashMap<String, Job>()
  private val debounceJobs = HashMap<String, Job>()

  private var onStateChange: ((String, DetectedState) -> Unit)? = null
  private var onBell: ((String) -> Unit)? = null

  fun setOnStateChange(callback: (String, DetectedState) -> Unit) {
    onStateChange = callback
  }

  fun setOnBell(callback: (String) -> Unit) {
    onBell = callback
  }

  fun register(sessionId: String) {
    states[sessionId] = DetectedState.Starting
  }

  /** Reset to Starting and clear buffers/timers — call on each (re)connect. */
  fun reset(sessionId: String) {
    silenceJobs.remove(sessionId)?.cancel()
    debounceJobs.remove(sessionId)?.cancel()
    buffers.remove(sessionId)
    unanswered.remove(sessionId)
    states[sessionId] = DetectedState.Starting
    onStateChange?.invoke(sessionId, DetectedState.Starting)
  }

  fun unregister(sessionId: String) {
    states.remove(sessionId)
    buffers.remove(sessionId)
    lastBellAt.remove(sessionId)
    lastResizeAt.remove(sessionId)
    unanswered.remove(sessionId)
    silenceJobs.remove(sessionId)?.cancel()
    debounceJobs.remove(sessionId)?.cancel()
  }

  /** The passive tap: called for every chunk of PTY output. */
  fun feedData(sessionId: String, data: String) {
    if (!states.containsKey(sessionId)) return

    if (data.indexOf(bel) != -1) {
      val t = now()
      val last = lastBellAt[sessionId] ?: 0L
      if (t - last >= bellCoalesceMs) {
        lastBellAt[sessionId] = t
        onBell?.invoke(sessionId)
      }
    }

    val combined = (buffers[sessionId] ?: "") + data
    val buffer = if (combined.length > bufferMax) combined.takeLast(bufferMax) else combined
    buffers[sessionId] = buffer

    val announced = oscNotification.containsMatchIn(buffer)
    if (!announced && isRepaintAfterResize(sessionId)) return

    silenceJobs.remove(sessionId)?.cancel()

    if (announced) {
      unanswered.add(sessionId)
      transition(sessionId, DetectedState.Waiting)
      buffers[sessionId] = ""
    } else {
      transition(sessionId, DetectedState.Running)
    }

    silenceJobs[sessionId] = scope.launch {
      delay(waitingTimeoutMs)
      val current = states[sessionId]
      if (current == DetectedState.Running || current == DetectedState.Starting) {
        transition(sessionId, DetectedState.Waiting)
      }
      delay((idleTimeoutMs - waitingTimeoutMs).coerceAtLeast(0))
      decayToIdle(sessionId)
    }
  }

  /**
   * The size tap: called when the terminal view changes the PTY size (a fold,
   * a rotation, a split, the keyboard). The remote program repaints in
   * response; for a session at rest that repaint is not activity, and must not
   * turn into a fresh "waiting" once it goes quiet.
   */
  fun noteResize(sessionId: String) {
    if (states.containsKey(sessionId)) lastResizeAt[sessionId] = now()
  }

  private fun isRepaintAfterResize(sessionId: String): Boolean {
    val resizedAt = lastResizeAt[sessionId] ?: return false
    if (now() - resizedAt >= resizeRepaintMs) return false
    val state = states[sessionId]
    // Only while no transition is pending: a session that is working keeps
    // its normal cadence.
    return (state == DetectedState.Waiting || state == DetectedState.Idle) && debounceJobs[sessionId] == null
  }

  /**
   * The input tap: called with each chunk sent to the remote PTY. It only
   * observes; the bytes go to SSH unchanged. Typing answers an announced wait,
   * so the session may decay to Idle again. Replies the terminal emulator
   * sends by itself (cursor position, device attributes) are not the user.
   */
  fun noteUserInput(sessionId: String, data: ByteArray) {
    if (isTerminalReply(data)) return
    // What the remote prints next answers the user, even right after a resize
    // (opening the keyboard resizes the PTY just before typing starts).
    lastResizeAt.remove(sessionId)
    if (!unanswered.remove(sessionId)) return
    // The remote usually echoes, which restarts the silence timer. If it does
    // not, the wait still has to end.
    if (silenceJobs[sessionId]?.isActive == true) return
    silenceJobs[sessionId] = scope.launch {
      delay(idleTimeoutMs)
      decayToIdle(sessionId)
    }
  }

  private fun decayToIdle(sessionId: String) {
    if (sessionId in unanswered) return
    val current = states[sessionId]
    if (current == DetectedState.Waiting || current == DetectedState.Running) {
      transition(sessionId, DetectedState.Idle)
    }
  }

  fun stateOf(sessionId: String): DetectedState = states[sessionId] ?: DetectedState.Starting

  private fun transition(sessionId: String, newState: DetectedState) {
    if (states[sessionId] == newState) return
    debounceJobs.remove(sessionId)?.cancel()
    debounceJobs[sessionId] = scope.launch {
      delay(debounceMs)
      setState(sessionId, newState)
      debounceJobs.remove(sessionId)
    }
  }

  private fun setState(sessionId: String, state: DetectedState) {
    val current = states[sessionId] ?: return
    if (current == state) return
    states[sessionId] = state
    onStateChange?.invoke(sessionId, state)
  }
}

private const val ESC_BYTE: Byte = 27

/**
 * Whether [data], a chunk bound for the remote PTY, is a report the terminal
 * emulator generated in reply to a query (cursor position, device attributes,
 * status, window size, focus change, OSC/DCS answers) rather than something
 * the user typed. Key presses never end in these final bytes, apart from a
 * modified F3, which is rare enough to misread.
 */
internal fun isTerminalReply(data: ByteArray): Boolean {
  if (data.size < 3 || data[0] != ESC_BYTE) return false
  return when (data[1].toInt().toChar()) {
    ']', 'P' -> true
    '[' -> {
      val final = data.last().toInt().toChar()
      val params = data.copyOfRange(2, data.size - 1)
      when {
        params.isEmpty() -> final == 'I' || final == 'O'
        final in "Rcnty" -> params.all { byte ->
          val c = byte.toInt().toChar()
          c in '0'..'9' || c in ";?>=$"
        }
        else -> false
      }
    }
    else -> false
  }
}
