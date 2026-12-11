package com.tether.go.session

/**
 * Receives text a remote program asked to put on the clipboard (OSC 52).
 * Implemented by the foreground service so the manager stays free of Android
 * clipboard APIs.
 */
fun interface TerminalClipboardSink {
  fun copy(session: Session, text: String)
}

/** The most text one OSC 52 request may put on the clipboard. */
const val TERMINAL_CLIPBOARD_MAX_CHARS = 100_000

/**
 * What an OSC 52 copy request may place on the clipboard: the text itself
 * when copying is [enabled] and the text is non-empty and no longer than
 * [TERMINAL_CLIPBOARD_MAX_CHARS], else null. An oversized request is dropped
 * whole, never truncated: half a secret or half a command is worse than none.
 * The app never answers an OSC 52 read, so the remote cannot see the clipboard.
 */
fun terminalClipboardText(text: String, enabled: Boolean): String? =
  text.takeIf { enabled && it.isNotEmpty() && it.length <= TERMINAL_CLIPBOARD_MAX_CHARS }

/** The most text one notification reply may send. */
const val REPLY_MAX_CHARS = 2_000

/**
 * The line a notification reply types into a session, or null when there is
 * nothing to send. Control characters are removed: a reply is a line of text,
 * and must not be able to carry escape sequences or extra Enter presses.
 */
fun replyLine(text: CharSequence?): String? {
  val line = text?.filterNot { it.isISOControl() }?.trim()?.take(REPLY_MAX_CHARS)
  return line?.toString()?.takeIf { it.isNotEmpty() }
}
