package com.tether.go.ui.terminal

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URI

/**
 * Whether a link the remote program put on screen may be handed to another
 * app. Only web links: a terminal must not be able to make a tap dial a
 * number, open a file, or start an arbitrary app through a custom scheme.
 */
fun isOpenableTerminalLink(url: String): Boolean {
  val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
  val scheme = uri.scheme?.lowercase() ?: return false
  return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
}

/** Open a tapped OSC 8 hyperlink in the browser, or say why not. */
fun Context.openTerminalLink(url: String) {
  if (!isOpenableTerminalLink(url)) {
    Toast.makeText(this, "Only web links can be opened from the terminal", Toast.LENGTH_SHORT).show()
    return
  }
  val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  try {
    startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
  }
}
