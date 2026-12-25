package dev.fishpi.mobile.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import dev.fishpi.mobile.FishPiApplication

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("update-install", Context.MODE_PRIVATE)
        val session = intent.getIntExtra("session", -1)
        if (session < 0 || session != prefs.getInt("session", -1)) return
        val tag = intent.getStringExtra("updateTag") ?: return
        val sha = intent.getStringExtra("updateSha") ?: return
        val updates = (context.applicationContext as FishPiApplication).updates
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pending = status == PackageInstaller.STATUS_PENDING_USER_ACTION
        if (pending) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
            if (confirm != null) {
                updates.confirm(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
        }
        prefs.edit().remove("session").apply()
        val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val message = when {
            pending -> "无法取得系统安装确认，请重试"
            detail.contains("VERSION_DOWNGRADE", ignoreCase = true) -> "系统不允许覆盖安装较低版本，安装包已保留"
            intent.getBooleanExtra("rollback", false) && status == PackageInstaller.STATUS_FAILURE_CONFLICT ->
                "安装冲突，系统可能不允许降级，安装包已保留"
            else -> UpdateInstaller.statusMessage(status)
        }
        SessionStore(context).recordUpdateDownload("$tag · $message")
        if (status == PackageInstaller.STATUS_SUCCESS) {
            UpdateChecker.rememberTransfer(context, null)
            updates.installed()
        } else if (updates.state?.info?.sha256 == sha) {
            updates.installError(message)
        }
    }
}
