package de.kjell.zencompanion.supporter

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** The system call behind the icon picker. */
interface AppIconSwitching {
    /** The id of the launcher alias that is enabled now. */
    fun currentIconId(): String?

    /** Switches the launcher to [choice]'s alias. Throws when Android refuses. */
    suspend fun setIcon(choice: AppIconChoice)
}

/**
 * Switches between the manifest's launcher activity-aliases: the chosen alias
 * is enabled and every other one disabled. `DONT_KILL_APP` keeps the running
 * app and its open settings sheet alive; the launcher redraws on its own.
 */
class LiveAppIconSwitcher(context: Context) : AppIconSwitching {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager

    private fun component(choice: AppIconChoice): ComponentName =
        ComponentName(appContext.packageName, "$ManifestNamespace.${choice.alias}")

    override fun currentIconId(): String? {
        for (choice in AppIconChoice.all) {
            val state = packageManager.getComponentEnabledSetting(component(choice))
            val enabled = when (state) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> choice.isFree
                else -> false
            }
            if (enabled) return choice.id
        }
        return AppIconChoice.standard.id
    }

    override suspend fun setIcon(choice: AppIconChoice) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // All at once, so the launcher sees a single change.
            packageManager.setComponentEnabledSettings(
                AppIconChoice.all.map {
                    PackageManager.ComponentEnabledSetting(
                        component(it),
                        if (it.id == choice.id) {
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        } else {
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        },
                        PackageManager.DONT_KILL_APP,
                    )
                },
            )
            return
        }
        // Enable the new entry first, so a launcher never sees zero launchers.
        packageManager.setComponentEnabledSetting(
            component(choice),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (other in AppIconChoice.all) {
            if (other.id == choice.id) continue
            packageManager.setComponentEnabledSetting(
                component(other),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private companion object {
        /** Alias names follow the namespace; the screenshot build has another package id. */
        const val ManifestNamespace = "de.kjell.zencompanion"
    }
}
