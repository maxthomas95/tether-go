package com.tether.go.session

import com.tether.go.cli.LaunchCommandBuilder
import org.connectbot.terminal.TerminalDimensions

/** What only a live runtime knows about a session; shown in its details. */
data class SessionRuntimeInfo(
  val connectedSinceMillis: Long?,
  val ptySize: TerminalDimensions?,
  val hostKeyFingerprint: String?,
  /** The next launch resumes the app-managed conversation instead of pinning it. */
  val resuming: Boolean,
)

/** One line of the session details sheet. [code] values are shown monospaced. */
data class SessionDetailRow(val label: String, val value: String, val code: Boolean = false)

/** Stands in for every environment variable value wherever a session is described. */
const val HIDDEN_ENV_VALUE = "…"

/**
 * The command the session types to launch its CLI, with every environment
 * variable value replaced: variables often hold tokens, and the details sheet
 * can be read over a shoulder or caught in a screenshot. Null when the saved
 * launch settings no longer build a valid command.
 */
fun redactedLaunchCommand(session: Session, resume: Boolean): String? = try {
  val profile = session.launchProfile(resume = resume)
  LaunchCommandBuilder.build(profile.copy(env = profile.env.mapValues { HIDDEN_ENV_VALUE }))
} catch (_: IllegalArgumentException) {
  null
}

/**
 * The rows of the session details sheet. Pure so the "names, never values"
 * rule for environment variables is covered by tests.
 */
fun sessionDetailRows(
  model: SessionUiModel,
  info: SessionRuntimeInfo?,
  nowMillis: Long,
): List<SessionDetailRow> {
  val session = model.session
  val connected = model.status.isLive && model.status != SessionStatus.Connecting
  return buildList {
    add(SessionDetailRow("Status", model.statusLine))
    add(SessionDetailRow("Host", session.endpointLabel, code = true))
    info?.hostKeyFingerprint?.let { add(SessionDetailRow("Host key", it, code = true)) }
    add(SessionDetailRow("Working directory", session.workingDir?.takeIf { it.isNotBlank() } ?: "Login directory (~)", code = true))
    model.git?.let { add(SessionDetailRow("Git", it.label, code = true)) }
    add(
      SessionDetailRow(
        "Launch command",
        redactedLaunchCommand(session, resume = info?.resuming == true) ?: "Cannot be built from the saved settings",
        code = true,
      ),
    )
    val flags = session.flags.map { it.trim() }.filter { it.isNotEmpty() }
    add(SessionDetailRow("Flags", if (flags.isEmpty()) "None" else flags.joinToString(" "), code = flags.isNotEmpty()))
    val envNames = session.env.keys.map { it.trim() }.filter { it.isNotEmpty() }.sorted()
    add(
      SessionDetailRow(
        "Environment variables",
        if (envNames.isEmpty()) "None" else envNames.joinToString(", ") + " (values hidden)",
        code = envNames.isNotEmpty(),
      ),
    )
    val explicit = session.resumeToolSessionId
    val managed = session.toolSessionId
    add(
      when {
        explicit != null -> SessionDetailRow("Conversation", "Always resumes $explicit", code = true)
        managed != null -> SessionDetailRow("Conversation", managed, code = true)
        else -> SessionDetailRow("Conversation", "Not tracked for this CLI")
      },
    )
    if (connected) {
      info?.ptySize?.let { add(SessionDetailRow("Terminal size", "${it.columns} columns × ${it.rows} rows")) }
      info?.connectedSinceMillis?.let {
        add(SessionDetailRow("Connected for", formatElapsed(nowMillis - it)))
      }
    }
    add(SessionDetailRow("Notifications", if (session.notificationsMuted) "Muted" else "On"))
  }
}

/** "45 s", "12 min", "3 h 05 min", "2 d 4 h": coarse on purpose. */
fun formatElapsed(millis: Long): String {
  val seconds = (millis / 1000).coerceAtLeast(0)
  val minutes = seconds / 60
  val hours = minutes / 60
  val days = hours / 24
  return when {
    days > 0 -> "$days d ${hours % 24} h"
    hours > 0 -> "$hours h ${(minutes % 60).toString().padStart(2, '0')} min"
    minutes > 0 -> "$minutes min"
    else -> "$seconds s"
  }
}

/**
 * A label for a copy of [label] that no session in [existing] has: "api (2)",
 * then "api (3)". Copying "api (2)" continues that series when "api" exists;
 * a label that merely ends in a number, like "release (2024)", is kept whole.
 */
fun duplicateLabel(label: String, existing: Collection<String>): String {
  val seriesBase = Regex("""^(.*) \((\d+)\)$""").matchEntire(label)?.groupValues?.get(1)
  val base = seriesBase?.takeIf { it in existing } ?: label
  var n = 2
  while ("$base ($n)" in existing) n++
  return "$base ($n)"
}
