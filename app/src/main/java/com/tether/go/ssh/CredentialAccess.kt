package com.tether.go.ssh

/**
 * Whether credentials held in secure storage (saved passwords, private keys,
 * passphrases) can be read or written at this moment.
 */
enum class CredentialAccess {
  /** The Keystore will encrypt and decrypt. */
  Ready,

  /** The device has not been unlocked recently enough; the user must authenticate. */
  Locked,

  /** The device has no PIN, pattern or password, so nothing can be stored securely. */
  NoScreenLock,
}

fun interface CredentialAccessProbe {
  fun check(): CredentialAccess
}

/**
 * Make stored credentials usable, asking the user to authenticate only when
 * they are locked. [authenticate] shows the system prompt and returns whether
 * the user passed it. The probe is asked again afterwards rather than trusting
 * the prompt, so the result always reflects what the Keystore will do.
 */
suspend fun ensureCredentialAccess(
  probe: CredentialAccessProbe,
  authenticate: suspend () -> Boolean,
): CredentialAccess = when (val current = probe.check()) {
  CredentialAccess.Locked -> if (authenticate()) probe.check() else CredentialAccess.Locked
  CredentialAccess.Ready, CredentialAccess.NoScreenLock -> current
}

/** What to tell the user when credentials stayed unavailable; null when they are ready. */
fun CredentialAccess.unavailableMessage(): String? = when (this) {
  CredentialAccess.Ready -> null
  CredentialAccess.Locked -> "Saved credentials are locked. Unlock with your fingerprint or screen lock to use them."
  CredentialAccess.NoScreenLock -> "Set a screen lock on this phone to save or use SSH credentials."
}
