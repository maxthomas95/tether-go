package com.tether.go.session

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.tether.go.chats.ClaudeChatCatalog
import com.tether.go.cli.CliToolId
import com.tether.go.cli.LaunchCommandBuilder
import com.tether.go.cli.NativeResume
import com.tether.go.ssh.SshAuthMaterial
import com.tether.go.ssh.SshConnectionRequest
import com.tether.go.ssh.SshConnectionTarget
import com.tether.go.ssh.SshHostKeyPrompt
import com.tether.go.ssh.SshHostStore
import com.tether.go.ssh.SshStoredAuthResolver
import com.tether.go.ssh.SshTerminalPhase
import com.tether.go.ssh.SshTerminalSession
import com.tether.go.ssh.SshTerminalState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.connectbot.terminal.TerminalDimensions
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.TerminalEmulatorFactory
import java.util.UUID

/** A row in the session list: durable metadata plus live runtime status. */
data class SessionUiModel(
  val session: Session,
  val status: SessionStatus,
  val statusMessage: String,
  val hostKeyPrompt: SshHostKeyPrompt?,
  /** When the session last started waiting for the user; null unless it is waiting now. */
  val waitingSinceMillis: Long? = null,
  /** Git state of the working directory on the host; null when unknown or not a repository. */
  val git: GitSummary? = null,
) {
  /**
   * What the list says under a session: the state the user cares about. The
   * transport's own wording ("xterm-256color shell connected") is only useful
   * while connecting or after a failure.
   */
  val statusLine: String
    get() = when (status) {
      SessionStatus.Waiting -> "Waiting for you"
      SessionStatus.Idle -> "Idle"
      SessionStatus.Running -> "Running"
      SessionStatus.Connecting, SessionStatus.Disconnected, SessionStatus.Error -> statusMessage
    }
}

/** The shortest gap between two automatic git reads for one session. */
private const val GIT_REFRESH_MIN_INTERVAL_MS = 10_000L

/** Gap between a reply's text and its Enter, so a TUI does not read them as one paste. */
private const val REPLY_ENTER_DELAY_MS = 150L

/**
 * Sink for phone-owned notifications. Implemented by the foreground service so
 * the manager stays free of Android notification APIs (and unit-testable).
 */
interface SessionNotifier {
  fun notifyWaiting(session: Session, isBell: Boolean)
  fun cancel(sessionId: String)
}

/**
 * Terminal colors + initial geometry used to construct a session's emulator.
 * A plain class (not a data class): instances are always rebuilt from the
 * active theme and never compared, so value equality is neither needed nor
 * meaningful for the [ansiPalette] array member.
 */
class TerminalAppearance(
  val foreground: Color,
  val background: Color,
  val ansiPalette: IntArray,
  val initialRows: Int = 32,
  val initialCols: Int = 96,
)

/** Everything the New Session flow gathers before a session exists. */
data class SessionDraft(
  val label: String,
  val hostId: String?,
  val host: String,
  val port: Int,
  val username: String,
  val cliTool: CliToolId,
  val customBinary: String?,
  val workingDir: String?,
  val flags: List<String>,
  val env: Map<String, String>,
  val privateKeyId: String?,
  /** A native session id the user typed in; always launched with the CLI's resume selector. */
  val resumeToolSessionId: String? = null,
  /**
   * Conversation picked from a host's chat list. Fresh Claude sessions get a
   * pinned id instead, unless the launch already selects a conversation.
   */
  val toolSessionId: String? = null,
  val resumeToolSession: Boolean = false,
)

/**
 * Owns every phone-owned session for the lifetime of the app process. Each
 * session gets its own [SshTerminalSession] transport and a persistent
 * `termlib` [TerminalEmulator] so its scrollback survives navigating away from
 * and back to the terminal. Sessions stay connected while the app is open and
 * are torn down when the manager's [scope] is cancelled (app intentionally
 * closed), matching the v0.1 phone-owned lifecycle.
 */
class SessionManager(
  private val scope: CoroutineScope,
  private val hostStore: SshHostStore,
  private val authResolver: SshStoredAuthResolver,
  private val store: SessionStore,
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private class Runtime(
    var session: Session,
    val sshSession: SshTerminalSession,
  ) {
    var terminal: TerminalEmulator? = null
    val state = MutableStateFlow(SshTerminalState())
    var launchError: String? = null
    var launchSent: Boolean = false
    var collectJob: Job? = null
    /** The conversation's transcript is known to exist, so launch with resume. */
    var resumeKnown: Boolean = false
    /** When the current connection reached its shell; null while not connected. */
    var connectedSinceMillis: Long? = null
    /** The grid last sent to the remote PTY. */
    var ptySize: TerminalDimensions? = null
    /** Git state from the last read; cleared when the connection ends. */
    var git: GitSummary? = null
    var gitJob: Job? = null
    var gitReadAtMillis: Long? = null
  }

  private val runtimes = LinkedHashMap<String, Runtime>()
  private val states = HashMap<String, SshTerminalState>()

  private val _sessions = MutableStateFlow<List<SessionUiModel>>(emptyList())
  val sessions: StateFlow<List<SessionUiModel>> = _sessions.asStateFlow()

  private val emptySshState: StateFlow<SshTerminalState> =
    MutableStateFlow(SshTerminalState()).asStateFlow()

  private val detector = StatusDetector(scope)
  private val detectedStates = HashMap<String, DetectedState>()

  /** Wired by the foreground service; null in tests / before the service binds. */
  var notifier: SessionNotifier? = null

  /** Where OSC 52 copy requests go; null drops them. */
  var clipboardSink: TerminalClipboardSink? = null
  var notificationsEnabled: Boolean = true

  /** Sessions whose terminals are on screen right now (two in a split view). */
  private val visibleSessionIds = LinkedHashSet<String>()
  private val waitingSince = HashMap<String, Long>()
  private var appForeground: Boolean = true

  init {
    detector.setOnStateChange { sessionId, detected ->
      detectedStates[sessionId] = detected
      if (detected == DetectedState.Waiting) {
        if (sessionId !in waitingSince) waitingSince[sessionId] = clock()
        maybeNotify(sessionId, isBell = false)
      } else {
        waitingSince.remove(sessionId)
      }
      // The agent just stopped: the moment its edits and commits are visible.
      if (detected == DetectedState.Waiting || detected == DetectedState.Idle) refreshGit(sessionId)
      recompute()
    }
    detector.setOnBell { sessionId -> maybeNotify(sessionId, isBell = true) }
    store.loadSessions().forEach { session ->
      addRuntime(session)
    }
    recompute()
  }

  /**
   * A session's terminal came on screen or left it. A visible session does not
   * ping the user while the app is in the foreground.
   */
  fun setSessionVisible(sessionId: String, visible: Boolean) {
    if (visible) {
      visibleSessionIds += sessionId
      notifier?.cancel(sessionId)
    } else {
      visibleSessionIds -= sessionId
    }
  }

  fun setAppForeground(foreground: Boolean) {
    appForeground = foreground
  }

  fun isMuted(sessionId: String): Boolean =
    runtimes[sessionId]?.session?.notificationsMuted ?: false

  /** Persist per-session notification controls without changing its connection. */
  fun setMuted(sessionId: String, muted: Boolean) {
    val runtime = runtimes[sessionId] ?: return
    if (runtime.session.notificationsMuted != muted) {
      // Mute is a preference, not session activity: keep its timestamp/order.
      // Publish after the store accepts the update; synchronous failures leave
      // the runtime unchanged. SharedPreferences still flushes asynchronously.
      val updated = runtime.session.copy(notificationsMuted = muted)
      store.upsertSession(updated)
      runtime.session = updated
      recompute()
    }
    // Also clear an already-posted alert when the session is muted again.
    if (muted) notifier?.cancel(sessionId)
  }

  /** Number of sessions holding (or establishing) a live connection. */
  fun connectedCount(): Int = _sessions.value.count {
    it.status.isLive
  }

  /** Drop all live connections (used when the app is intentionally closed). */
  fun disconnectAll() {
    runtimes.keys.toList().forEach { disconnect(it) }
  }

  fun sshStateFor(sessionId: String): StateFlow<SshTerminalState> =
    runtimes[sessionId]?.state ?: emptySshState

  fun terminalFor(sessionId: String): TerminalEmulator? = runtimes[sessionId]?.terminal

  fun sessionMetadata(sessionId: String): Session? = runtimes[sessionId]?.session

  /** Create, persist, and immediately connect + launch a new session. */
  fun createSession(
    draft: SessionDraft,
    auth: SshAuthMaterial,
    appearance: TerminalAppearance,
    terminalSize: TerminalDimensions,
  ): Result<String> {
    val now = clock()
    val session = Session(
      id = UUID.randomUUID().toString(),
      label = draft.label.trim().ifEmpty { defaultLabel(draft) },
      hostId = draft.hostId,
      host = draft.host,
      port = draft.port,
      username = draft.username,
      cliTool = draft.cliTool,
      customBinary = draft.customBinary,
      workingDir = draft.workingDir,
      flags = draft.flags,
      env = draft.env,
      privateKeyId = draft.privateKeyId,
      resumeToolSessionId = draft.resumeToolSessionId,
      createdAtMillis = now,
      updatedAtMillis = now,
      // Pin fresh Claude conversations to an id we choose (desktop does the
      // same) so reconnecting after a dropped connection can resume them. An
      // explicit resume, or manual flags that already pick a conversation,
      // must stay the only session selector on the command line.
      toolSessionId = draft.toolSessionId
        ?: UUID.randomUUID().toString().takeIf { draft.shouldPinToolSession() },
    )
    val resumeKnown = draft.resumeToolSession && draft.toolSessionId != null
    // Reject invalid intent before persistence, terminal allocation, or SSH.
    try {
      LaunchCommandBuilder.build(session.launchProfile(resume = resumeKnown))
    } catch (error: IllegalArgumentException) {
      return Result.failure(error)
    }
    store.upsertSession(session)
    val runtime = addRuntime(session)
    runtime.resumeKnown = resumeKnown
    connectRuntime(runtime, auth, appearance, terminalSize)
    recompute()
    return Result.success(session.id)
  }

  /** Reconnect an existing session using stored (private-key) auth if available. */
  fun reconnect(
    sessionId: String,
    appearance: TerminalAppearance,
    terminalSize: TerminalDimensions,
  ): Boolean {
    val runtime = runtimes[sessionId] ?: return false
    if (!prepareLaunch(runtime)) return false
    val auth = resolveStoredAuth(runtime.session) ?: return false
    connectRuntime(runtime, auth, appearance, terminalSize)
    return true
  }

  /**
   * Whether a session has a stored credential to reconnect with, so the user
   * need not type a password. Nothing is decrypted here: this is read while
   * drawing, and the credential may be locked until the user authenticates.
   */
  fun canReconnectSilently(sessionId: String): Boolean =
    runtimes[sessionId]?.session?.let { authResolver.hasStoredAuth(it.hostId, it.privateKeyId) } ?: false

  fun connectWithPassword(
    sessionId: String,
    password: String,
    appearance: TerminalAppearance,
    terminalSize: TerminalDimensions,
  ) {
    val runtime = runtimes[sessionId] ?: return
    if (!prepareLaunch(runtime)) return
    connectRuntime(runtime, SshAuthMaterial.Password(password), appearance, terminalSize)
  }

  fun disconnect(sessionId: String) {
    runtimes[sessionId]?.sshSession?.disconnect(message = "Disconnected")
  }

  /**
   * Type [text] into a connected session and press Enter, exactly as if it
   * had been entered on the keyboard: the bytes go to PTY stdin and nothing
   * else changes. Used by the notification's Reply action. Returns false when
   * there is nothing to send or the session is not connected.
   */
  fun sendLine(sessionId: String, text: CharSequence?): Boolean {
    val line = replyLine(text) ?: return false
    val runtime = runtimes[sessionId] ?: return false
    if (runtime.state.value.phase != SshTerminalPhase.Connected) return false
    val bytes = line.toByteArray(Charsets.UTF_8)
    detector.noteUserInput(sessionId, bytes)
    runtime.sshSession.sendInput(bytes)
    // Enter goes separately: a TUI reads text and Enter arriving in one chunk
    // as a paste, and would insert a line break instead of submitting.
    scope.launch {
      delay(REPLY_ENTER_DELAY_MS)
      runtime.sshSession.sendInput(byteArrayOf('\r'.code.toByte()))
    }
    return true
  }

  fun removeSession(sessionId: String) {
    val runtime = runtimes.remove(sessionId) ?: return
    runtime.collectJob?.cancel()
    runtime.gitJob?.cancel()
    runtime.sshSession.disconnect(message = "Session removed")
    detector.unregister(sessionId)
    notifier?.cancel(sessionId)
    states.remove(sessionId)
    detectedStates.remove(sessionId)
    waitingSince.remove(sessionId)
    visibleSessionIds -= sessionId
    store.deleteSession(sessionId)
    recompute()
  }

  fun rename(sessionId: String, label: String) {
    val runtime = runtimes[sessionId] ?: return
    val trimmed = label.trim().ifEmpty { return }
    runtime.session = runtime.session.copy(label = trimmed, updatedAtMillis = clock())
    store.upsertSession(runtime.session)
    recompute()
  }

  fun respondToHostKeyPrompt(sessionId: String, promptId: Long, accepted: Boolean) {
    runtimes[sessionId]?.sshSession?.respondToHostKeyPrompt(promptId, accepted)
  }

  fun resize(sessionId: String, size: TerminalDimensions) {
    val runtime = runtimes[sessionId] ?: return
    runtime.ptySize = size
    runtime.sshSession.resize(size)
  }

  /**
   * Read the session's git branch and change count from the host. This runs
   * `git status` on a separate, read-only exec channel of the live
   * connection; the PTY and its byte stream are not involved, and nothing is
   * installed or written on the host. Skipped when a read is in flight or
   * one finished within [GIT_REFRESH_MIN_INTERVAL_MS], unless [force].
   */
  fun refreshGit(sessionId: String, force: Boolean = false) {
    val runtime = runtimes[sessionId] ?: return
    if (runtime.state.value.phase != SshTerminalPhase.Connected) return
    if (runtime.gitJob?.isActive == true) return
    val last = runtime.gitReadAtMillis
    if (!force && last != null && clock() - last < GIT_REFRESH_MIN_INTERVAL_MS) return
    runtime.gitJob = scope.launch {
      val result = runtime.sshSession.exec(gitStatusCommand(runtime.session.workingDir)) ?: return@launch
      runtime.gitReadAtMillis = clock()
      val summary = parseGitStatus(result.stdout, truncated = result.truncated)
      if (summary != runtime.git) {
        runtime.git = summary
        recompute()
      }
    }
  }

  /** Facts only the live runtime knows, for the session details sheet. */
  fun runtimeInfo(sessionId: String): SessionRuntimeInfo? {
    val runtime = runtimes[sessionId] ?: return null
    return SessionRuntimeInfo(
      connectedSinceMillis = runtime.connectedSinceMillis,
      ptySize = runtime.ptySize,
      hostKeyFingerprint = runtime.state.value.hostKey?.sha256Fingerprint,
      resuming = runtime.resumeKnown,
    )
  }

  /**
   * Save a copy of a session: same host, credential, CLI, directory, flags
   * and environment, but its own conversation. An explicit resume id is not
   * copied, and a Claude copy gets a fresh pinned conversation id, so the two
   * never write to one transcript. The copy is saved disconnected; opening it
   * connects with the usual credential checks. Returns the new session's id.
   */
  fun duplicate(sessionId: String): String? {
    val source = runtimes[sessionId]?.session ?: return null
    val now = clock()
    val copy = source.copy(
      id = UUID.randomUUID().toString(),
      label = duplicateLabel(source.label, runtimes.values.map { it.session.label }),
      createdAtMillis = now,
      updatedAtMillis = now,
      notificationsMuted = false,
      resumeToolSessionId = null,
      toolSessionId = UUID.randomUUID().toString().takeIf {
        source.cliTool == CliToolId.CLAUDE && !NativeResume.mayHaveSessionSelector(source.cliTool, source.flags)
      },
    )
    store.upsertSession(copy)
    addRuntime(copy)
    recompute()
    return copy.id
  }

  /** Disconnect every live session on [host]. The sessions stay saved. */
  fun disconnectHost(host: String) {
    runtimes.values.filter { it.session.host == host }.forEach { disconnect(it.session.id) }
  }

  /** Remove the sessions on [host] that are not connected or connecting. Returns how many. */
  fun removeEnded(host: String): Int {
    val ended = _sessions.value.filter { it.session.host == host && !it.status.isLive }.map { it.session.id }
    ended.forEach(::removeSession)
    return ended.size
  }

  // ── internals ──────────────────────────────────────────────────────────

  private fun addRuntime(session: Session): Runtime {
    val runtime = Runtime(session, SshTerminalSession(scope, hostStore))
    runtimes[session.id] = runtime
    detector.register(session.id)
    runtime.collectJob = scope.launch {
      runtime.sshSession.state.collect { state ->
        // A pending initial transport emission must not erase a launch error.
        if (runtime.launchError != null) return@collect
        states[session.id] = state
        runtime.state.value = state
        if (state.phase != SshTerminalPhase.Connected) {
          runtime.connectedSinceMillis = null
          // Do not show a branch nobody can vouch for any more.
          runtime.gitJob?.cancel()
          runtime.git = null
          runtime.gitReadAtMillis = null
        } else if (runtime.connectedSinceMillis == null) {
          runtime.connectedSinceMillis = clock()
        }
        if (state.phase == SshTerminalPhase.Connected && !runtime.launchSent) {
          runtime.launchSent = true
          scope.launch { sendLaunchCommand(runtime) }
        }
        if (state.phase == SshTerminalPhase.Disconnected) {
          runtime.launchSent = false
          // Stop the passive detector so a stale silence timer can't fire a
          // notification after the connection has dropped.
          detector.reset(session.id)
          waitingSince.remove(session.id)
        }
        recompute()
      }
    }
    return runtime
  }

  /**
   * Preflight the launch before any transport work. The command itself is
   * built again once the shell is open, when the resume probe has run; whether
   * it resumes or pins does not change what this validates.
   */
  private fun prepareLaunch(runtime: Runtime): Boolean = try {
    LaunchCommandBuilder.build(runtime.session.launchProfile(resume = runtime.resumeKnown))
    true
  } catch (error: IllegalArgumentException) {
    val message = "Cannot launch session: ${error.message}"
    runtime.launchError = message
    val state = SshTerminalState(message = message, error = message)
    states[runtime.session.id] = state
    runtime.state.value = state
    recompute()
    false
  }

  private fun connectRuntime(
    runtime: Runtime,
    auth: SshAuthMaterial,
    appearance: TerminalAppearance,
    terminalSize: TerminalDimensions,
  ) {
    runtime.launchError = null
    val terminal = ensureTerminal(runtime, appearance)
    runtime.launchSent = false
    detector.reset(runtime.session.id)
    val sessionId = runtime.session.id
    runtime.sshSession.connect(
      request = SshConnectionRequest(
        target = SshConnectionTarget(
          host = runtime.session.host,
          port = runtime.session.port,
          username = runtime.session.username,
        ),
        auth = auth,
      ),
      terminalSize = terminalSize,
      output = { bytes ->
        terminal.writeInput(bytes)
        // Passive side-channel: feed a byte-preserving copy to the detector.
        // ISO-8859-1 maps each byte 1:1 so control bytes (ESC/BEL) stay intact.
        detector.feedData(sessionId, String(bytes, Charsets.ISO_8859_1))
      },
    )
  }

  private fun ensureTerminal(runtime: Runtime, appearance: TerminalAppearance): TerminalEmulator {
    runtime.terminal?.let { return it }
    val terminal = TerminalEmulatorFactory.create(
      initialRows = appearance.initialRows,
      initialCols = appearance.initialCols,
      defaultForeground = appearance.foreground,
      defaultBackground = appearance.background,
      onKeyboardInput = { data ->
        // Passive side-channel: typing answers a session that was waiting.
        // The bytes go to the PTY unchanged.
        detector.noteUserInput(runtime.session.id, data)
        runtime.sshSession.sendInput(data)
      },
      onResize = { size ->
        detector.noteResize(runtime.session.id)
        runtime.ptySize = size
        runtime.sshSession.resize(size)
      },
      // OSC 52: the remote program asks to copy text (yank in vim/tmux, an
      // agent's "copy" action). Write-only; the sink applies the user's setting.
      onClipboardCopy = { text -> clipboardSink?.copy(runtime.session, text) },
    )
    terminal.applyColorScheme(
      ansiColors = appearance.ansiPalette,
      defaultForeground = appearance.foreground.toArgb(),
      defaultBackground = appearance.background.toArgb(),
    )
    runtime.terminal = terminal
    return terminal
  }

  /**
   * Type the launch command into the new shell. A Claude session with a pinned
   * id resumes when its transcript exists on the host (checked over a separate
   * exec channel; the PTY stream is untouched), else starts with that id. An
   * explicit resume id needs no probe: it always resumes.
   */
  private suspend fun sendLaunchCommand(runtime: Runtime) {
    val session = runtime.session
    val id = session.toolSessionId
    val resume = when {
      id == null || session.resumeToolSessionId != null -> false
      runtime.resumeKnown || session.cliTool != CliToolId.CLAUDE -> true
      else -> runtime.sshSession.exec(ClaudeChatCatalog.transcriptExistsCommand(id))
        ?.let { ClaudeChatCatalog.transcriptExists(it.stdout) } == true
    }
    if (resume) runtime.resumeKnown = true
    // Already validated by prepareLaunch / createSession before connecting.
    val command = try {
      LaunchCommandBuilder.build(session.launchProfile(resume = resume))
    } catch (_: IllegalArgumentException) {
      return
    }
    if (command.isNotBlank()) {
      runtime.sshSession.sendInput((command + "\n").toByteArray(Charsets.UTF_8))
    }
    refreshGit(session.id, force = true)
  }

  private fun resolveStoredAuth(session: Session): SshAuthMaterial? =
    authResolver.resolve(session.hostId, session.privateKeyId)

  private fun recompute() {
    _sessions.value = runtimes.values.map { runtime ->
      val state = states[runtime.session.id] ?: SshTerminalState()
      // While connected, the passive detector drives running/waiting/idle;
      // otherwise the SSH phase decides (connecting/disconnected/error).
      val status = if (state.phase == SshTerminalPhase.Connected) {
        when (detectedStates[runtime.session.id] ?: DetectedState.Starting) {
          DetectedState.Starting, DetectedState.Running -> SessionStatus.Running
          DetectedState.Waiting -> SessionStatus.Waiting
          DetectedState.Idle -> SessionStatus.Idle
        }
      } else {
        state.toSessionStatus()
      }
      SessionUiModel(
        session = runtime.session,
        status = status,
        statusMessage = state.message,
        hostKeyPrompt = state.hostKeyPrompt,
        waitingSinceMillis = waitingSince[runtime.session.id].takeIf { status == SessionStatus.Waiting },
        git = runtime.git,
      )
    }
  }

  private fun maybeNotify(sessionId: String, isBell: Boolean) {
    val session = runtimes[sessionId]?.session ?: return
    val eligible = shouldNotifySession(
      session = session,
      notificationsEnabled = notificationsEnabled,
      appForeground = appForeground,
      visibleSessionIds = visibleSessionIds,
      connected = states[sessionId]?.phase == SshTerminalPhase.Connected,
    )
    if (!eligible) return
    notifier?.notifyWaiting(session, isBell)
  }

  private fun defaultLabel(draft: SessionDraft): String {
    val dir = draft.workingDir?.trim()?.takeIf { it.isNotEmpty() }?.substringAfterLast('/')
    return dir ?: draft.host
  }
}

/**
 * Whether a fresh launch gets an app-chosen conversation id. Only Claude has a
 * pin flag, and it must be the only session selector on the command line.
 */
internal fun SessionDraft.shouldPinToolSession(): Boolean =
  toolSessionId == null &&
    cliTool == CliToolId.CLAUDE &&
    resumeToolSessionId == null &&
    !NativeResume.mayHaveSessionSelector(cliTool, flags)

internal fun SshTerminalState.toSessionStatus(): SessionStatus = when (phase) {
  SshTerminalPhase.Disconnected -> if (error != null) SessionStatus.Error else SessionStatus.Disconnected
  SshTerminalPhase.Connecting,
  SshTerminalPhase.Authenticating,
  SshTerminalPhase.OpeningPty,
  -> SessionStatus.Connecting
  SshTerminalPhase.Connected -> SessionStatus.Running
}
