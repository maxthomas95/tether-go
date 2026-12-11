package com.tether.go.session

import com.tether.go.cli.CliToolId
import com.tether.go.cli.LaunchProfile
import com.tether.go.cli.ToolSessionLaunch

/**
 * Lifecycle status of a phone-owned session, surfaced in the UI as a status
 * dot. Connecting / Disconnected / Error come from the SSH transport; while
 * connected, the passive status side-channel distinguishes Running / Waiting /
 * Idle without changing the terminal stream.
 */
enum class SessionStatus {
  Connecting,
  Running,
  Waiting,
  Idle,
  Disconnected,
  Error;

  /** Includes connections being established and connected sessions at rest. */
  val isLive: Boolean
    get() = when (this) {
      Connecting, Running, Waiting, Idle -> true
      Disconnected, Error -> false
    }

  /** Desktop's attention filter includes Waiting only, not errors or saved sessions. */
  val needsAttention: Boolean
    get() = when (this) {
      Waiting -> true
      Connecting, Running, Idle, Disconnected, Error -> false
    }
}

/**
 * Persisted metadata for a phone-owned session. The live SSH connection and
 * terminal buffer are runtime-only state held by [SessionManager]; this record
 * is the durable part so the session list survives navigation and app restarts
 * and can be reconnected.
 */
data class Session(
  val id: String,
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
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val notificationsMuted: Boolean = false,
  /**
   * A native session id the user asked to resume explicitly. It always
   * launches with the CLI's resume selector and never falls back to starting
   * a new conversation. Takes precedence over [toolSessionId].
   */
  val resumeToolSessionId: String? = null,
  /**
   * CLI-native conversation id (a Claude session UUID) the app manages for
   * this session: pinned on a fresh launch, or picked from a host's chat list,
   * so a reconnect continues the same conversation instead of starting a new
   * one. Null for tools/sessions without one.
   */
  val toolSessionId: String? = null,
) {
  val endpointLabel: String get() = "$username@$host:$port"

  /**
   * [resume] picks `--resume <id>` over pinning a fresh conversation id for
   * the app-managed [toolSessionId]. An explicit [resumeToolSessionId] always
   * resumes, whatever [resume] says.
   */
  fun launchProfile(resume: Boolean = false): LaunchProfile = LaunchProfile(
    cliTool = cliTool,
    customBinary = customBinary,
    workingDir = workingDir,
    flags = flags,
    env = env,
    resumeToolSessionId = resumeToolSessionId,
    toolSession = toolSessionId?.let { ToolSessionLaunch(id = it, resume = resume) },
  )
}
