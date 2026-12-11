package dev.fishpi.mobile.realtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.account.AccountRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RealtimeBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext
        if (!SessionStore(app).getNotificationPrefs().keepAlive) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (AccountRepository.get(app).hasSavedSelection()) RealtimeKeepAliveService.start(app)
            } finally {
                result.finish()
            }
        }
    }
}
