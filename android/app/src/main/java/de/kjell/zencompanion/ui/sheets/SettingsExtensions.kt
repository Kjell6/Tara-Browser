package de.kjell.zencompanion.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.engine.Extension
import de.kjell.zencompanion.engine.ExtensionStore
import de.kjell.zencompanion.engine.ExtensionUpdate
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.SiteAccess
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenListValue
import de.kjell.zencompanion.ui.theme.ZenSwitchListItem
import de.kjell.zencompanion.ui.theme.zenListItemColors

/** Every extension, the way to more of them, userscripts and updates. */
@Composable
internal fun SettingsExtensionsBody(onOpen: (Extension) -> Unit) {
    val installed by Extensions.installed.collectAsState()
    val stopped by Extensions.stopped.collectAsState()
    val updates by Extensions.updates.collectAsState()
    val all = installed.orEmpty()

    if (stopped) {
        ZenListGroup {
            ZenListItem(
                headline = stringResource(R.string.extensions_stopped),
                supportingText = stringResource(R.string.extensions_stopped_subtitle),
                onClick = Extensions::restart,
                leadingContent = {
                    Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
            )
        }
    }

    ZenListGroup {
        ZenListItem(
            headline = stringResource(R.string.extensions_browse),
            supportingText = stringResource(R.string.extensions_browse_subtitle),
            onClick = { Extensions.tabs?.openPage(ExtensionStore.HOME) },
            leadingContent = { Icon(Icons.Outlined.Storefront, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
        )
    }

    if (installed != null) {
        Section(stringResource(R.string.extensions_installed_section)) {
            if (all.isEmpty()) ZenListItem(headline = stringResource(R.string.extensions_empty))
            all.forEach { extension ->
                ZenListItem(
                    headline = extension.name,
                    supportingText = when {
                        updates[extension.id] == ExtensionUpdate.NEEDS_APPROVAL ->
                            stringResource(R.string.extension_update_approval)
                        extension.offReason != null -> stringResource(extension.offReason)
                        else -> null
                    },
                    onClick = { onOpen(extension) },
                    leadingContent = { ExtensionIcon(extension.icon) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ZenListValue(
                                stringResource(if (extension.isOn) R.string.extension_state_on else R.string.extension_state_off),
                            )
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                )
            }
        }
    }

    UserscriptsSection(all.firstOrNull { it.id == ExtensionStore.USERSCRIPTS_ID })

    if (all.isNotEmpty()) UpdatesSection(updates)

    Footer(stringResource(R.string.extensions_footer))
}

/** A manager made for it does this better than the app could: Violentmonkey, unchanged from the store. */
@Composable
private fun UserscriptsSection(manager: Extension?) {
    Section(stringResource(R.string.extensions_userscripts_section)) {
        // Without the part that would open its settings instead of the scripts.
        val dashboard = manager?.optionsUrl?.substringBefore('#')
        ZenListItem(
            headline = stringResource(
                if (manager == null) R.string.extensions_userscripts_get else R.string.extensions_userscripts_open,
            ),
            supportingText = when {
                manager == null -> stringResource(R.string.extensions_userscripts_get_subtitle)
                dashboard == null -> stringResource(R.string.extensions_userscripts_off)
                else -> null
            },
            enabled = manager == null || dashboard != null,
            onClick = { Extensions.tabs?.openPage(dashboard ?: ExtensionStore.USERSCRIPTS) },
            leadingContent = { Icon(Icons.Outlined.Code, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
        )
    }
}

@Composable
private fun UpdatesSection(updates: Map<String, ExtensionUpdate>) {
    var auto by remember { mutableStateOf(Extensions.updatesItself) }
    Section(stringResource(R.string.extensions_updates_section)) {
        ZenSwitchListItem(
            headline = stringResource(R.string.extensions_update_auto),
            supportingText = stringResource(R.string.extensions_update_auto_subtitle),
            checked = auto,
            icon = Icons.Outlined.Update,
            onCheckedChange = {
                auto = it
                Extensions.updatesItself = it
            },
        )
        val checking = updates.values.any { it == ExtensionUpdate.CHECKING }
        ZenListItem(
            headline = stringResource(R.string.extensions_update_check),
            supportingText = when {
                checking -> stringResource(R.string.extension_update_checking)
                updates.isEmpty() -> null
                updates.values.any { it == ExtensionUpdate.NEEDS_APPROVAL } -> stringResource(R.string.extension_update_approval)
                updates.values.any { it == ExtensionUpdate.FAILED } -> stringResource(R.string.extension_update_failed)
                updates.values.any { it == ExtensionUpdate.UPDATED } -> stringResource(R.string.extension_update_updated)
                else -> stringResource(R.string.extension_update_current)
            },
            enabled = !checking,
            onClick = Extensions::checkForUpdates,
            leadingContent = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
        )
    }
}

/** One extension: its switch, what it may do, its options, its update and its end. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsExtensionBody(id: String, onGone: () -> Unit) {
    val installed by Extensions.installed.collectAsState()
    val updates by Extensions.updates.collectAsState()
    val busy by Extensions.busy.collectAsState()
    val extension = installed.orEmpty().firstOrNull { it.id == id }
    // Removed here or elsewhere: there is nothing left to show.
    LaunchedEffect(installed, extension) { if (installed != null && extension == null) onGone() }
    if (extension == null) return
    val free = id !in busy
    var asksToRemove by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtensionIcon(extension.icon, 48.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            extension.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(
                extension.developer?.let { stringResource(R.string.extension_version_by, extension.version, it) }
                    ?: stringResource(R.string.extension_version, extension.version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    ZenListGroup {
        ZenSwitchListItem(
            headline = stringResource(R.string.extension_use),
            supportingText = extension.offReason?.let { stringResource(it) },
            checked = extension.isOn,
            enabled = free && (extension.isOn || extension.canTurnOn),
            onCheckedChange = { Extensions.turn(extension, it) },
        )
        extension.optionsUrl?.let { address ->
            OutsideRow(R.string.extension_options, Icons.Outlined.Settings) { Extensions.tabs?.openPage(address) }
        }
        extension.storeUrl?.let { address ->
            OutsideRow(R.string.extension_store_page, Icons.Outlined.Storefront) { Extensions.tabs?.openPage(address) }
        }
        UpdateRow(extension, updates[id], free)
    }

    val fixed = accessLines(
        // What can be taken back stands in the section below.
        extension.requiredSites - extension.optionalSites.toSet(),
        extension.requiredPermissions - extension.optionalPermissions.toSet(),
        namesUnknown = false,
    )
    val hasChoices = extension.optionalSites.isNotEmpty() || extension.optionalPermissions.isNotEmpty() ||
        extension.optionalData.isNotEmpty()
    Section(stringResource(R.string.extension_access_section)) {
        if (fixed.isEmpty()) ZenListItem(headline = stringResource(R.string.extension_access_nothing))
        fixed.forEach { ZenListItem(headline = it) }
    }
    if (fixed.isNotEmpty()) Footer(stringResource(R.string.extension_access_fixed))

    if (hasChoices) {
        OptionalAccess(extension, free)
        Footer(stringResource(R.string.extension_access_reload))
    }

    if (extension.requiredData.any { it != "none" }) {
        Section(stringResource(R.string.extension_data_section)) {
            extension.requiredData.filter { it != "none" }.forEach { ZenListItem(headline = dataText(it)) }
        }
    }

    ZenListGroup {
        ZenListItem(
            headline = stringResource(R.string.extension_remove),
            enabled = free,
            onClick = { asksToRemove = true },
            leadingContent = {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            colors = zenListItemColors(headlineColor = MaterialTheme.colorScheme.error),
        )
    }

    if (asksToRemove) {
        AlertDialog(
            onDismissRequest = { asksToRemove = false },
            title = { Text(stringResource(R.string.extension_remove_title, extension.name)) },
            text = { Text(stringResource(R.string.extension_remove_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asksToRemove = false
                        Extensions.remove(extension)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.extension_remove_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { asksToRemove = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun UpdateRow(extension: Extension, update: ExtensionUpdate?, free: Boolean) {
    ZenListItem(
        headline = stringResource(
            if (update == ExtensionUpdate.NEEDS_APPROVAL) R.string.extension_update_review else R.string.extension_update,
        ),
        supportingText = when (update) {
            ExtensionUpdate.CHECKING -> stringResource(R.string.extension_update_checking)
            ExtensionUpdate.UPDATED -> stringResource(R.string.extension_update_updated)
            ExtensionUpdate.CURRENT -> stringResource(R.string.extension_update_current)
            ExtensionUpdate.FAILED -> stringResource(R.string.extension_update_failed)
            ExtensionUpdate.NEEDS_APPROVAL -> stringResource(R.string.extension_update_approval)
            null -> null
        },
        enabled = free && update != ExtensionUpdate.CHECKING,
        onClick = { Extensions.reviewUpdate(extension) },
        leadingContent = { Icon(Icons.Outlined.Update, contentDescription = null) },
    )
}

/** What the reader can give and take back while the extension stays on. */
@Composable
private fun OptionalAccess(extension: Extension, free: Boolean) {
    Section(stringResource(R.string.extension_optional_section)) {
        val (everywhere, named) = extension.optionalSites.partition { SiteAccess.of(listOf(it)).everySite }
        if (everywhere.isNotEmpty()) {
            ZenSwitchListItem(
                headline = stringResource(R.string.extension_sites_all),
                checked = everywhere.any { it in extension.grantedSites },
                enabled = free,
                onCheckedChange = { Extensions.allowSites(extension, everywhere, it) },
            )
        }
        // The same host over http and https is one choice.
        named.groupBy { SiteAccess.of(listOf(it)).sites.firstOrNull() }.forEach { (site, patterns) ->
            if (site == null) return@forEach
            ZenSwitchListItem(
                headline = siteLine(site),
                checked = patterns.any { it in extension.grantedSites },
                enabled = free,
                onCheckedChange = { Extensions.allowSites(extension, patterns, it) },
            )
        }
        extension.optionalPermissions.forEach { permission ->
            val text = permissionText(permission, namesUnknown = permission in extension.grantedPermissions)
                ?: return@forEach
            ZenSwitchListItem(
                headline = text,
                checked = permission in extension.grantedPermissions,
                enabled = free,
                onCheckedChange = { Extensions.allowPermission(extension, permission, it) },
            )
        }
        extension.optionalData.forEach { kind ->
            ZenSwitchListItem(
                headline = dataText(kind),
                supportingText = stringResource(R.string.extension_data_section),
                checked = kind in extension.grantedData,
                enabled = free,
                onCheckedChange = { Extensions.allowData(extension, kind, it) },
            )
        }
    }
}

@Composable
private fun OutsideRow(title: Int, icon: ImageVector, onClick: () -> Unit) {
    ZenListItem(
        headline = stringResource(title),
        onClick = onClick,
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
    )
}

@Composable
private fun Section(title: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionLabel(title)
        ZenListGroup(content = rows)
    }
}

@Composable
private fun Footer(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
