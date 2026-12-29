package dev.fishpi.mobile

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.Intent
import androidx.core.view.WindowCompat
import dev.fishpi.mobile.apphost.RebuildApp
import dev.fishpi.mobile.domain.session.CaptchaVerification
import dev.fishpi.mobile.realtime.PendingRealtimeNavigation
import dev.fishpi.mobile.realtime.NavigationReceipts

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNavIntent(intent, restored = savedInstanceState != null)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        var darkTheme = true
        setContent {
            RebuildApp { dark ->
                if (darkTheme != dark) {
                    darkTheme = dark
                    bars.isAppearanceLightStatusBars = !dark
                    bars.isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        CaptchaVerification.setForeground(true)
    }

    override fun onPause() {
        dev.fishpi.mobile.ui.overlay.PlaybackSession.pauseCurrent()
        CaptchaVerification.setForeground(false)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavIntent(intent)
    }

    private fun handleNavIntent(intent: Intent?, restored: Boolean = false) {
        intent ?: return
        if (!restored && intent.action == dev.fishpi.mobile.apphost.UpdateDownloadService.OPEN) {
            (application as FishPiApplication).updates.openTransfer()
            return
        }
        runCatching { NavigationReceipts.read(this, intent, restored) }.getOrNull()?.let(PendingRealtimeNavigation::submit)
    }
}
