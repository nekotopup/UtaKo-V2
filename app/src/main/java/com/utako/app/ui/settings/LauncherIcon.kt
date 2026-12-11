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
    DEFAULT("Default", R.drawable.ic_launcher_preview, "LauncherDefault"),
    GLASS("Glass", R.drawable.ic_launcher_glass, "LauncherGlass"),
    ROUND("Round", R.drawable.ic_launcher_round, "LauncherRound"),
    MIDNIGHT("Midnight", R.drawable.ic_launcher_midnight, "LauncherMidnight"),
    SAKURA("Sakura", R.drawable.ic_launcher_sakura, "LauncherSakura"),
    OCEAN("Ocean", R.drawable.ic_launcher_ocean, "LauncherOcean"),
    FOREST("Forest", R.drawable.ic_launcher_forest, "LauncherForest"),
    SUNSET("Sunset", R.drawable.ic_launcher_sunset, "LauncherSunset"),
    MONO("Mono", R.drawable.ic_launcher_mono, "LauncherMono");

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

internal data class LauncherChange(val component: ComponentName, val before: Int, val after: Int)

/** First change enables the requested alias. Undo it only after every old alias was restored. */
internal fun applyLauncherChanges(changes: List<LauncherChange>, write: (ComponentName, Int) -> Unit) {
    val applied = mutableListOf<LauncherChange>()
    try {
        for (change in changes) {
            applied += change
            write(change.component, change.after)
        }
    } catch (e: RuntimeException) {
        try {
            for (change in applied.asReversed()) write(change.component, change.before)
        } catch (rollback: RuntimeException) {
            // Stop before undoing the new alias if restoring any old alias failed.
            e.addSuppressed(rollback)
        }
        throw e
    }
}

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
            applyLauncherChanges(changes) { component, state ->
                manager.setComponentEnabledSetting(component, state, DONT_KILL_APP)
            }
        }
    }
    true
} catch (e: RuntimeException) {
    Log.w("LauncherIcon", "Could not set launcher icon to ${style.label}", e)
    false
}
