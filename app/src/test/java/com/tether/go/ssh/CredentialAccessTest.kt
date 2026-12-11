package com.tether.go.ssh

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CredentialAccessTest {
  /** A Keystore that unlocks when the user authenticates. */
  private class FakeKeystore(var access: CredentialAccess) : CredentialAccessProbe {
    var checks = 0
    override fun check(): CredentialAccess {
      checks += 1
      return access
    }
  }

  @Test
  fun readyCredentialsNeverShowThePrompt() = runTest {
    val keystore = FakeKeystore(CredentialAccess.Ready)
    var prompts = 0

    val access = ensureCredentialAccess(keystore) { prompts += 1; true }

    assertEquals(CredentialAccess.Ready, access)
    assertEquals(0, prompts)
  }

  @Test
  fun lockedCredentialsPromptOnceAndBecomeReady() = runTest {
    val keystore = FakeKeystore(CredentialAccess.Locked)
    var prompts = 0

    val access = ensureCredentialAccess(keystore) {
      prompts += 1
      keystore.access = CredentialAccess.Ready
      true
    }

    assertEquals(CredentialAccess.Ready, access)
    assertEquals(1, prompts)
  }

  @Test
  fun decliningThePromptLeavesCredentialsLocked() = runTest {
    val keystore = FakeKeystore(CredentialAccess.Locked)

    val access = ensureCredentialAccess(keystore) { false }

    assertEquals(CredentialAccess.Locked, access)
    // The Keystore is not asked again after a declined prompt.
    assertEquals(1, keystore.checks)
  }

  @Test
  fun aPassedPromptIsNotTrustedOverTheKeystore() = runTest {
    // For example a weak biometric the key policy does not accept.
    val keystore = FakeKeystore(CredentialAccess.Locked)

    val access = ensureCredentialAccess(keystore) { true }

    assertEquals(CredentialAccess.Locked, access)
    assertEquals(2, keystore.checks)
  }

  @Test
  fun aDeviceWithoutAScreenLockIsReportedWithoutPrompting() = runTest {
    val keystore = FakeKeystore(CredentialAccess.NoScreenLock)
    var prompts = 0

    val access = ensureCredentialAccess(keystore) { prompts += 1; true }

    assertEquals(CredentialAccess.NoScreenLock, access)
    assertEquals(0, prompts)
  }

  @Test
  fun onlyUnavailableStatesCarryAMessage() {
    assertNull(CredentialAccess.Ready.unavailableMessage())
    assertNotNull(CredentialAccess.Locked.unavailableMessage())
    assertNotNull(CredentialAccess.NoScreenLock.unavailableMessage())
  }
}
