package dev.fishpi.mobile.apphost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.LocalAppSession
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.domain.session.CaptchaVerification
import dev.fishpi.mobile.domain.session.Identity
import dev.fishpi.mobile.realtime.PendingRealtimeNavigation
import dev.fishpi.mobile.realtime.RealtimeNotifier
import dev.fishpi.mobile.ui.auth.CaptchaGateHost
import dev.fishpi.mobile.ui.auth.LocalIdentity
import dev.fishpi.mobile.ui.auth.LoginRoute
import dev.fishpi.mobile.ui.kit.*

private fun accountOwner(account: AppSession) = "account:${account.user.userId}:${account.user.userName}"

@Composable
fun RebuildApp(onDarkTheme: (Boolean) -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { SessionStore(context) }
    val themes = remember(context, store) { AppearanceHost(context, store) }
    val scope = rememberCoroutineScope()
    val accountStates = rememberSaveableStateHolder()
    var restoreOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    val identity = remember(store, scope, accountStates) {
        Identity(context, scope) { previous, next ->
            val before = previous?.let(::accountOwner) ?: restoreOwner
            val after = next?.let(::accountOwner)
            if (before != null && before != after) {
                PendingRealtimeNavigation.consume()
                RealtimeNotifier.clearAccountDeliveries(context)
                FishPiNotifier.clearVisible()
                accountStates.removeState(before)
            }
            restoreOwner = after; confirmLogout = false
        }
    }
    DisposableEffect(identity) { onDispose { identity.deactivate() } }
    LaunchedEffect(identity) {
        CaptchaVerification.install()
        identity.startup()
    }
    val current = identity.session
    themes.Provide(onDarkTheme) {
        CompositionLocalProvider(LocalIdentity provides identity) {
            KitTheme {
                when {
                    current == null && identity.restoring -> KitSurface(Modifier.fillMaxSize(), color = Kit.colors.bg, contentColor = Kit.colors.onBg) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                                dev.fishpi.mobile.ui.kit.KitBrandLoading("正在核验已保存账号")
                                KitButton("使用其他方式登录", identity::cancelAttempt, prominent = false)
                            }
                        }
                    }
                    current == null -> LoginRoute()
                    else -> key(current.handle) {
                        accountStates.SaveableStateProvider(accountOwner(current)) {
                            CompositionLocalProvider(LocalAppSession provides current) {
                                val auth: (@Composable () -> Unit)? = if (identity.adding) ({ LoginRoute() }) else null
                                AccountHost(session = current, store = store, appearance = themes, accounts = identity.saved,
                                    busy = identity.busy, auth = auth, onSwitchAccount = identity::chooseSaved,
                                    onAddAccount = identity::beginAdd, onLogout = { if (!identity.busy) confirmLogout = true })
                            }
                        }
                    }
                }
                CaptchaGateHost()
                if (confirmLogout && current != null) KitDialog(onDismissRequest = { confirmLogout = false }, title = "退出 @${current.user.userName}？", confirmLabel = "确认退出", onConfirm = { confirmLogout = false; identity.logout() }) {
                    Text("将移除此账号的本机登录；不会影响其他账号。", color = dev.fishpi.mobile.ui.kit.Kit.colors.muted)
                }
            }
        }
    }
}
