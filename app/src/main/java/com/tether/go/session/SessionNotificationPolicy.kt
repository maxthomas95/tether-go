package com.tether.go.session

/**
 * Phone-owned alert policy, independent of the passive detector and transport.
 * Being visible only suppresses a session while the app is in the foreground;
 * a split view has two visible sessions.
 */
internal fun shouldNotifySession(
  session: Session,
  notificationsEnabled: Boolean,
  appForeground: Boolean,
  visibleSessionIds: Set<String>,
  connected: Boolean,
): Boolean = notificationsEnabled &&
  !session.notificationsMuted &&
  connected &&
  !(appForeground && session.id in visibleSessionIds)
