package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.AppLauncherIcon

/**
 * Switches between the four VISH PLAYER launcher <activity-alias> entries safely
 * via [PackageManager.setComponentEnabledSetting], ensuring exactly one alias
 * remains enabled at all times while preserving MainActivity, deep links, PiP,
 * playback notifications, and update compatibility.
 */
object LauncherIconManager {

    fun componentNameFor(context: Context, icon: AppLauncherIcon): ComponentName =
        ComponentName(context.packageName, icon.aliasClassName)

    fun isAliasEnabled(context: Context, icon: AppLauncherIcon): Boolean {
        val pm = context.packageManager
        val component = componentNameFor(context, icon)
        return when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> readManifestDefaultEnabled(pm, component, icon)
        }
    }

    fun getActiveLauncherIcon(context: Context): AppLauncherIcon {
        val pm = context.packageManager
        for (icon in AppLauncherIcon.entries) {
            val state = pm.getComponentEnabledSetting(componentNameFor(context, icon))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return icon
            }
        }
        return AppLauncherIcon.entries.firstOrNull { isAliasEnabled(context, it) }
            ?: AppLauncherIcon.MINIMAL_MATERIAL
    }

    /**
     * Enables [targetIcon] first, then disables all other launcher aliases with
     * [PackageManager.DONT_KILL_APP] so there is never a window with zero active
     * launcher icons.
     */
    fun applyLauncherIcon(context: Context, targetIcon: AppLauncherIcon): Boolean {
        val pm = context.packageManager
        val targetComponent = componentNameFor(context, targetIcon)
        val alreadyActive = isAliasEnabled(context, targetIcon) &&
            AppLauncherIcon.entries.all { entry ->
                if (entry == targetIcon) true else !isAliasEnabled(context, entry)
            }
        if (alreadyActive) return true

        return try {
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppLauncherIcon.entries.forEach { entry ->
                if (entry != targetIcon) {
                    pm.setComponentEnabledSetting(
                        componentNameFor(context, entry),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    fun getLauncherLaunchIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)

    @Suppress("DEPRECATION")
    private fun readManifestDefaultEnabled(
        pm: PackageManager,
        component: ComponentName,
        icon: AppLauncherIcon
    ): Boolean {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getActivityInfo(
                    component,
                    PackageManager.ComponentInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
                )
            } else {
                pm.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
            }
            info.enabled
        } catch (_: Exception) {
            icon == AppLauncherIcon.MINIMAL_MATERIAL
        }
    }
}
