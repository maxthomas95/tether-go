package com.tether.go.cli

/**
 * A launch profile describes how to start an agent CLI inside a remote PTY:
 * which tool, where, with which flags and environment. It mirrors the desktop
 * session-creation concepts (working directory, CLI tool, flags, env vars).
 */
data class LaunchProfile(
  val cliTool: CliToolId,
  val customBinary: String? = null,
  val workingDir: String? = null,
  val flags: List<String> = emptyList(),
  val env: Map<String, String> = emptyMap(),
  /** Explicit, user-supplied native resume id. Wins over [toolSession]. */
  val resumeToolSessionId: String? = null,
  /** App-managed conversation id: pinned when fresh, resumed when it exists. */
  val toolSession: ToolSessionLaunch? = null,
)

/**
 * A tool-native conversation id to attach at launch. [resume] continues an
 * existing transcript; otherwise the id is pinned for a fresh conversation
 * (Claude only) so a later reconnect can resume it, matching desktop Tether.
 */
data class ToolSessionLaunch(
  val id: String,
  val resume: Boolean,
)

object LaunchCommandBuilder {
  /**
   * Build the single shell command line Tether Go types into the remote PTY.
   *
   * This is deliberately just string assembly: Tether Go produces the same
   * command a user would type by hand (`cd <dir> && env 'FOO=bar' claude --flags`)
   * and writes it to stdin. It never wraps the CLI in a parser or intercepts
   * its output — the dumb-pipe invariant is preserved.
   *
   * The returned command has no trailing newline; the caller submits it.
   */
  fun build(profile: LaunchProfile): String {
    val parts = mutableListOf<String>()

    profile.workingDir?.trim()?.takeIf { it.isNotEmpty() }?.let { dir ->
      parts += "cd ${ShellQuote.quotePathPreservingHome(dir)} &&"
    }

    val assignments = profile.env.entries
      .filter { it.key.isNotBlank() }
      .map { (name, value) -> ShellQuote.quoteEnvAssignment(name.trim(), value) }
    if (assignments.isNotEmpty()) {
      parts += "env"
      parts += assignments
    }

    parts += CliToolRegistry.binaryFor(profile.cliTool, profile.customBinary)

    val resumeId = profile.resumeToolSessionId
    if (resumeId == null) {
      parts += toolSessionArgs(profile.cliTool, profile.toolSession)
      // Default / manual deliberately preserves the existing raw shell flags.
      profile.flags.map { it.trim() }.filter { it.isNotEmpty() }.forEach { parts += it }
    } else {
      // An explicit resume id is the only session selector on the command
      // line; the app-managed pin is never emitted alongside it.
      val manualArgs = PosixLiteralArguments.parse(profile.flags.joinToString(" "))
      parts += NativeResume.buildArgs(profile.cliTool, manualArgs, resumeId).map(ShellQuote::quoteArg)
    }

    return parts.joinToString(" ")
  }

  /**
   * CLI-native resume / pin arguments, ported from desktop Tether's
   * `buildCliArgs` (`src/shared/cli-tools.ts`). They go before user flags, as
   * Codex's `resume <id>` is a subcommand.
   */
  private fun toolSessionArgs(cliTool: CliToolId, toolSession: ToolSessionLaunch?): List<String> {
    val session = toolSession ?: return emptyList()
    val id = ShellQuote.quoteArgIfNeeded(session.id)
    return when {
      cliTool == CliToolId.CLAUDE && session.resume -> listOf("--resume", id)
      cliTool == CliToolId.CLAUDE -> listOf("--session-id", id)
      !session.resume -> emptyList()
      cliTool == CliToolId.CODEX -> listOf("resume", id)
      cliTool == CliToolId.COPILOT -> listOf("--resume", id)
      cliTool == CliToolId.OPENCODE -> listOf("--session", id)
      else -> emptyList()
    }
  }
}
