package dev.fishpi.mobile.ui.preferences

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.*

@Composable
internal fun PreferencePage(title: String, onBack: () -> Unit, items: LazyListScope.() -> Unit) {
    BackHandler(onBack = onBack)
    KitPageColumn(background = Kit.colors.bg) {
        KitTopBar(title, onBack)
        LazyColumn(contentPadding = PaddingValues(horizontal = Kit.sizes.page, vertical = KitSpacing.md), verticalArrangement = Arrangement.spacedBy(KitSpacing.lg), content = items)
    }
}

@Composable
internal fun PrefGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            Modifier.padding(bottom = KitSpacing.xs),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Kit.colors.muted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

@Composable
internal fun PrefLink(name: String, detail: String = "", onClick: () -> Unit) {
    KitActionRow(null, name, detail.takeIf { it.isNotBlank() }, onClick, showDivider = false)
}

@Composable
internal fun PrefSwitch(name: String, value: Boolean, change: (Boolean) -> Unit) {
    KitSwitchRow(null, name, value, change, showDivider = false)
}
@Composable
fun PrefSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Kit.colors.muted,
        )
        content()
    }
}

