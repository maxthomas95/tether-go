package com.tether.go.ui.fold

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/**
 * The fold where it crosses this window, kept current as the device is opened,
 * closed or rotated. Null on devices without a fold, on the cover screen, and
 * when the window does not span the fold.
 */
@Composable
fun rememberHinge(): Hinge? {
  val activity = LocalContext.current.findActivity() ?: return null
  val hinge by produceState<Hinge?>(initialValue = null, activity) {
    WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { layout ->
      value = layout.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.toHinge()
    }
  }
  return hinge
}

private fun FoldingFeature.toHinge() = Hinge(
  left = bounds.left,
  top = bounds.top,
  right = bounds.right,
  bottom = bounds.bottom,
  isHorizontal = orientation == FoldingFeature.Orientation.HORIZONTAL,
  isHalfOpened = state == FoldingFeature.State.HALF_OPENED,
  isSeparating = isSeparating,
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
