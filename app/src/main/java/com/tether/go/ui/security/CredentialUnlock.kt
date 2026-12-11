package com.tether.go.ui.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import com.tether.go.ssh.CredentialAccess
import com.tether.go.ssh.CredentialAccessProbe
import com.tether.go.ssh.KeystoreCredentialAccessProbe
import com.tether.go.ssh.ensureCredentialAccess
import com.tether.go.ssh.unavailableMessage
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

private const val TAG = "TetherCredentials"
private const val PROMPT_TITLE = "Unlock saved SSH credentials"
private const val PROMPT_SUBTITLE = "Tether Go keeps passwords and private keys encrypted on this phone"

/**
 * Gate in front of everything that reads or writes stored credentials. The
 * Keystore only releases them for a few minutes after the user authenticates,
 * so a screen that needs one asks here first; the system prompt appears only
 * when they are actually locked.
 */
interface CredentialUnlock {
  suspend fun ensure(): CredentialAccess

  /**
   * Run [action] once credentials are usable. When they are already usable it
   * runs before this returns. [onUnavailable] gets a message for the user if
   * they declined the prompt or the device has no screen lock.
   */
  fun withCredentials(onUnavailable: (String) -> Unit = {}, action: () -> Unit)
}

/** Used where no activity is attached (previews): storage is assumed usable. */
private object AlwaysReady : CredentialUnlock {
  override suspend fun ensure(): CredentialAccess = CredentialAccess.Ready
  override fun withCredentials(onUnavailable: (String) -> Unit, action: () -> Unit) = action()
}

val LocalCredentialUnlock = staticCompositionLocalOf<CredentialUnlock> { AlwaysReady }

/** Must be created while the activity is being constructed (it registers a result launcher). */
class ActivityCredentialUnlock(
  private val activity: ComponentActivity,
  private val probe: CredentialAccessProbe = KeystoreCredentialAccessProbe(
    isDeviceSecure = {
      (activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure
    },
  ),
) : CredentialUnlock {
  private var pending: CancellableContinuation<Boolean>? = null

  private val confirmCredential =
    activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      finish(result.resultCode == Activity.RESULT_OK)
    }

  override suspend fun ensure(): CredentialAccess = ensureCredentialAccess(probe, ::authenticate)

  override fun withCredentials(onUnavailable: (String) -> Unit, action: () -> Unit) {
    if (probe.check() == CredentialAccess.Ready) {
      action()
      return
    }
    activity.lifecycleScope.launch {
      val access = ensure()
      access.unavailableMessage()?.let(onUnavailable) ?: action()
    }
  }

  private suspend fun authenticate(): Boolean {
    // One prompt at a time: a second request while one is showing is declined.
    if (pending != null) return false
    return suspendCancellableCoroutine { continuation ->
      pending = continuation
      val signal = CancellationSignal()
      continuation.invokeOnCancellation {
        signal.cancel()
        if (pending === continuation) pending = null
      }
      val shown = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          showBiometricPrompt(signal)
        } else {
          showLegacyCredentialScreen()
        }
      }
      shown.onFailure { error ->
        Log.w(TAG, "Credential prompt could not be shown", error)
        finish(false)
      }
    }
  }

  @RequiresApi(Build.VERSION_CODES.R)
  private fun showBiometricPrompt(signal: CancellationSignal) {
    BiometricPrompt.Builder(activity)
      .setTitle(PROMPT_TITLE)
      .setSubtitle(PROMPT_SUBTITLE)
      // Matches the key policy in SecureStringStore: strong biometric or the screen lock.
      .setAllowedAuthenticators(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
          BiometricManager.Authenticators.DEVICE_CREDENTIAL,
      )
      .build()
      .authenticate(
        signal,
        activity.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = finish(true)
          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            Log.i(TAG, "Credential prompt ended without authentication (code $errorCode)")
            finish(false)
          }
        },
      )
  }

  private fun showLegacyCredentialScreen() {
    val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    @Suppress("DEPRECATION")
    val intent = keyguard.createConfirmDeviceCredentialIntent(PROMPT_TITLE, PROMPT_SUBTITLE)
    if (intent == null) finish(false) else confirmCredential.launch(intent)
  }

  private fun finish(authenticated: Boolean) {
    val continuation = pending ?: return
    pending = null
    if (continuation.isActive) continuation.resume(authenticated)
  }
}

/**
 * A wrapper for click handlers that need stored credentials: runs the action
 * behind the gate and tells the user why when it could not run.
 */
@Composable
fun rememberCredentialAction(): (action: () -> Unit) -> Unit {
  val unlock = LocalCredentialUnlock.current
  val context = LocalContext.current
  return remember(unlock, context) {
    { action ->
      unlock.withCredentials(
        onUnavailable = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
        action = action,
      )
    }
  }
}
