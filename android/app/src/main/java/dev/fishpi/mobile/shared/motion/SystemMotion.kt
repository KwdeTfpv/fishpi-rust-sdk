package dev.fishpi.mobile.shared.motion

import android.content.Context
import android.provider.Settings

internal fun Context.systemMotionReduced(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
