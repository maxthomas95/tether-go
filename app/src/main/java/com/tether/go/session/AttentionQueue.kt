package com.tether.go.session

/**
 * The order in which sessions that need the user are offered, mirroring
 * desktop Tether's attention queue: whoever has been waiting longest is first.
 * Built only from session status, never from terminal content.
 */
object AttentionQueue {
  fun waiting(sessions: List<SessionUiModel>): List<SessionUiModel> =
    sessions
      .filter { it.status.needsAttention }
      // A stable sort keeps list order for sessions with no recorded time.
      .sortedBy { it.waitingSinceMillis ?: Long.MAX_VALUE }

  /** Waiting sessions other than the ones already on screen. */
  fun waitingElsewhere(sessions: List<SessionUiModel>, onScreen: Set<String>): List<SessionUiModel> =
    waiting(sessions).filterNot { it.session.id in onScreen }

  /**
   * The session to jump to from [currentId]: the next one in the queue after
   * it, wrapping round, or the head of the queue when the current session is
   * not waiting. Null when nothing else is waiting.
   */
  fun next(sessions: List<SessionUiModel>, currentId: String?): SessionUiModel? {
    val queue = waiting(sessions)
    val others = queue.filterNot { it.session.id == currentId }
    if (others.isEmpty()) return null
    val position = queue.indexOfFirst { it.session.id == currentId }
    if (position < 0) return others.first()
    return queue[(position + 1) % queue.size]
  }
}
