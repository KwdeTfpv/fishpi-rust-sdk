package dev.fishpi.mobile.apphost

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.ui.shell.HomeLayout

internal class LayoutBindings(context: Context) {
    private val prefs = context.getSharedPreferences("fishpi_ui_layout_bindings_v1", Context.MODE_PRIVATE)
    var layout by mutableStateOf(HomeLayout.A)
        private set

    init {
        read(prefs.getString("last", null))
    }

    fun choose(next: HomeLayout = layout) {
        layout = next
        prefs.edit().putString("last", encode()).apply()
    }

    private fun read(raw: String?): Boolean {
        if (raw == null) return false
        val next = HomeLayout.entries.find { it.name == raw.substringBefore(':') } ?: return false
        layout = next
        return true
    }

    private fun encode() = layout.name
}
