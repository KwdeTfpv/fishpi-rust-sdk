package dev.fishpi.mobile.ui.shell

import dev.fishpi.mobile.ui.kit.KitSurface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.Kit

internal val LocalHomeLayout = staticCompositionLocalOf { HomeLayout.A }
internal val LocalSelectLayout = staticCompositionLocalOf<(HomeLayout) -> Unit> { error("Missing layout owner") }

@Composable
internal fun LayoutPicker() {
    val layout = LocalHomeLayout.current
    val selectLayout = LocalSelectLayout.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("页面布局", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.fillMaxWidth().background(Kit.colors.soft, RoundedCornerShape(16.dp)).padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HomeLayout.entries.forEach { item ->
                val label = when (item) {
                    HomeLayout.A -> "鱼塘客厅"
                    HomeLayout.B -> "像素纪元"
                    HomeLayout.C -> "水镜"
                }
                LayoutSegment(item.name, label, item == layout, Modifier.weight(1f)) { selectLayout(item) }
            }
        }
    }
}

@Composable
private fun LayoutSegment(letter: String, label: String, selected: Boolean, modifier: Modifier = Modifier, select: () -> Unit) {
    KitSurface(
        modifier = modifier.heightIn(min = 46.dp).selectable(selected = selected, role = Role.RadioButton, onClick = select),
        shape = RoundedCornerShape(13.dp),
        color = if (selected) Kit.colors.surface else Color.Transparent,
        contentColor = if (selected) Kit.colors.accent else Kit.colors.muted,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(letter, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
