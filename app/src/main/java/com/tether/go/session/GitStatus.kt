package com.tether.go.session

import com.tether.go.cli.ShellQuote

/**
 * The git state of a session's working directory, read from the host over a
 * separate exec channel. It never comes from the terminal stream.
 */
data class GitSummary(
  /** Branch name; null when HEAD is detached. */
  val branch: String?,
  /** Short commit id, shown when HEAD is detached. */
  val shortCommit: String?,
  /** Changed, conflicted and untracked entries. */
  val changed: Int,
  val ahead: Int,
  val behind: Int,
  /** The status output was cut off, so [changed] is a lower bound. */
  val changedIsLowerBound: Boolean = false,
) {
  val isDirty: Boolean get() = changed > 0

  /** "main", "main · 3 changed · ↑1 ↓2", "detached a1b2c3d". */
  val label: String
    get() = buildString {
      append(branch ?: "detached ${shortCommit ?: "HEAD"}")
      if (changed > 0) append(" · $changed${if (changedIsLowerBound) "+" else ""} changed")
      if (ahead > 0 || behind > 0) {
        append(" ·")
        if (ahead > 0) append(" ↑$ahead")
        if (behind > 0) append(" ↓$behind")
      }
    }
}

/**
 * The read-only command that reports a directory's git state.
 * `--no-optional-locks` stops `git status` from refreshing the index, so
 * running it never writes to the repository or races the agent's own git
 * commands. Errors (not a repository, git missing, directory gone) produce no
 * output, which [parseGitStatus] reads as "no git state".
 */
fun gitStatusCommand(workingDir: String?): String {
  val status = "git --no-optional-locks status --porcelain=v2 --branch 2>/dev/null"
  val dir = workingDir?.trim()?.takeIf { it.isNotEmpty() } ?: return status
  return "cd ${ShellQuote.quotePathPreservingHome(dir)} 2>/dev/null && $status"
}

/**
 * Parse `git status --porcelain=v2 --branch`. Returns null when the output has
 * no branch header, which is what a directory outside any repository gives.
 */
fun parseGitStatus(stdout: String, truncated: Boolean = false): GitSummary? {
  var head: String? = null
  var oid: String? = null
  var ahead = 0
  var behind = 0
  var changed = 0
  for (line in stdout.lineSequence()) {
    when {
      line.startsWith("# branch.head ") -> head = line.removePrefix("# branch.head ").trim()
      line.startsWith("# branch.oid ") -> oid = line.removePrefix("# branch.oid ").trim()
      line.startsWith("# branch.ab ") -> {
        val parts = line.removePrefix("# branch.ab ").trim().split(' ')
        ahead = parts.firstOrNull { it.startsWith("+") }?.drop(1)?.toIntOrNull() ?: 0
        behind = parts.firstOrNull { it.startsWith("-") }?.drop(1)?.toIntOrNull() ?: 0
      }
      // Ordinary, renamed/copied, unmerged and untracked entries.
      line.startsWith("1 ") || line.startsWith("2 ") || line.startsWith("u ") || line.startsWith("? ") -> changed++
    }
  }
  val headName = head ?: return null
  val detached = headName == "(detached)"
  return GitSummary(
    branch = headName.takeUnless { detached },
    shortCommit = oid?.takeIf { it.length >= 7 && it != "(initial)" }?.take(7),
    changed = changed,
    ahead = ahead,
    behind = behind,
    changedIsLowerBound = truncated,
  )
}
