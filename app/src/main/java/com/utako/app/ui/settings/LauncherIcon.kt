package com.utako.app.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.os.Build
import android.util.Log
import androidx.annotation.DrawableRes
import com.utako.app.R

internal enum class LauncherIcon(val label: String, @DrawableRes val preview: Int, private val alias: String) {
    DEFAULT("Default", R.drawable.utako_logo, "LauncherDefault"),
    GLASS("Glass", R.drawable.ic_launcher_glass, "LauncherGlass"),
    ROUND("Round", R.drawable.ic_launcher_round, "LauncherRound");

    internal fun component(context: Context) = ComponentName(context, "com.utako.app.$alias")
}

private fun LauncherIcon.isEnabled(state: Int): Boolean =
    state == COMPONENT_ENABLED_STATE_ENABLED || state == COMPONENT_ENABLED_STATE_DEFAULT && this == LauncherIcon.DEFAULT

@Synchronized
internal fun currentLauncherIcon(context: Context): LauncherIcon = try {
    LauncherIcon.entries.firstOrNull {
        it.isEnabled(context.packageManager.getComponentEnabledSetting(it.component(context)))
    } ?: LauncherIcon.DEFAULT
} catch (e: RuntimeException) {
    Log.w("LauncherIcon", "Could not read launcher icon", e)
    LauncherIcon.DEFAULT
}

private data class LauncherChange(val component: ComponentName, val before: Int, val after: Int)

@Synchronized
internal fun setLauncherIcon(context: Context, style: LauncherIcon): Boolean = try {
    val manager = context.packageManager
    val changes = (listOf(style) + LauncherIcon.entries.filterNot { it == style }).mapNotNull { icon ->
        val component = icon.component(context)
        val before = manager.getComponentEnabledSetting(component)
        val selected = icon == style
        if (icon.isEnabled(before) == selected) return@mapNotNull null
        val after = when {
            icon == LauncherIcon.DEFAULT -> if (selected) COMPONENT_ENABLED_STATE_DEFAULT else COMPONENT_ENABLED_STATE_DISABLED
            selected -> COMPONENT_ENABLED_STATE_ENABLED
            else -> COMPONENT_ENABLED_STATE_DEFAULT
        }
        LauncherChange(component, before, after)
    }
    if (changes.isNotEmpty()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.setComponentEnabledSettings(changes.map {
                PackageManager.ComponentEnabledSetting(it.component, it.after, DONT_KILL_APP)
            })
        } else {
            val applied = mutableListOf<LauncherChange>()
            try {
                for (change in changes) {
                    applied += change
                    manager.setComponentEnabledSetting(change.component, change.after, DONT_KILL_APP)
                }
            } catch (e: RuntimeException) {
                // Restore original entries before undoing the new one. On rollback failure, leave it enabled.
                try {
                    for (change in applied.asReversed()) {
                        manager.setComponentEnabledSetting(change.component, change.before, DONT_KILL_APP)
                    }
                } catch (rollback: RuntimeException) {
                    e.addSuppressed(rollback)
                }
                throw e
            }
        }
    }
    true
} catch (e: RuntimeException) {
    Log.w("LauncherIcon", "Could not set launcher icon to ${style.label}", e)
    false
}
