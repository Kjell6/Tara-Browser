package de.kjell.zencompanion.ui.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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

/** Every extension, and the ways to more of them. */
@Composable
internal fun SettingsExtensionsBody(onOpen: (Extension) -> Unit, onOpenUserScripts: () -> Unit) {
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
        FileRow(
            title = R.string.extensions_load_file,
            subtitle = R.string.extensions_load_file_subtitle,
            // Until then nobody knows whether the file replaces one.
            enabled = installed != null,
            onClick = rememberExtensionFile(),
        )
    }

    ZenListGroup {
        ZenListItem(
            headline = stringResource(R.string.userscripts_title),
            onClick = onOpenUserScripts,
            leadingContent = { Icon(Icons.Outlined.Code, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
        )
    }

    if (installed != null) {
        SettingsSection(
            stringResource(R.string.extensions_installed_section),
            action = {
                // One from a file never changes by itself: there is nothing to look up.
                val fromStore = all.filter { !it.isLocal }.map { it.id }.toSet()
                if (fromStore.isNotEmpty()) UpdateCheck(updates.filterKeys { it in fromStore })
            },
        ) {
            if (all.isEmpty()) ZenListItem(headline = stringResource(R.string.extensions_empty))
            all.forEach { extension ->
                ZenListItem(
                    headline = extension.name,
                    singleLineHeadline = true,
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
                                stringResource(
                                    when {
                                        !extension.isOn -> R.string.extension_state_off
                                        stopped -> R.string.extension_state_stopped
                                        else -> R.string.extension_state_on
                                    },
                                ),
                            )
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                )
            }
        }
    }
}

/** The phone's file screen, for an extension of the reader's own. */
@Composable
private fun rememberExtensionFile(replaces: Extension? = null): () -> Unit {
    // The one it was asked for, whatever is shown by the time the file comes.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) Extensions.loadFile(file, target)
    }
    // Any type: most file apps do not know what an .xpi file is, and would not let it be chosen.
    return {
        target = replaces?.id
        chooser.launch(arrayOf("*/*"))
    }
}

@Composable
private fun FileRow(title: Int, subtitle: Int?, enabled: Boolean, onClick: () -> Unit) {
    val loading by Extensions.loadingFile.collectAsState()
    ZenListItem(
        headline = stringResource(title),
        supportingText = subtitle?.let { stringResource(it) },
        enabled = enabled && !loading,
        onClick = onClick,
        leadingContent = { Icon(Icons.Outlined.FileOpen, contentDescription = null) },
    )
}

/**
 * What a check brought, and the button for one. Extensions look for updates
 * themselves once a day, so this stays small; what one of them needs stands in
 * its own row.
 */
@Composable
private fun UpdateCheck(updates: Map<String, ExtensionUpdate>) {
    val states = updates.values
    val checking = ExtensionUpdate.CHECKING in states
    val result = when {
        checking || states.isEmpty() -> null
        ExtensionUpdate.FAILED in states -> R.string.extensions_update_failed
        ExtensionUpdate.UPDATED in states -> R.string.extension_update_updated
        // One that waits for a yes says so in its own row.
        ExtensionUpdate.NEEDS_APPROVAL in states -> null
        else -> R.string.extension_update_current
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        result?.let {
            Text(
                text = stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        IconButton(onClick = Extensions::checkForUpdates, enabled = !checking) {
            if (checking) {
                val label = stringResource(R.string.extension_update_checking)
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp).semantics { contentDescription = label },
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.extensions_update_check),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** One extension: its switch, what it may do, its options, its update and its end. */
@Composable
internal fun SettingsExtensionBody(id: String, onGone: () -> Unit) {
    val installed by Extensions.installed.collectAsState()
    val updates by Extensions.updates.collectAsState()
    val busy by Extensions.busy.collectAsState()
    val stopped by Extensions.stopped.collectAsState()
    val extension = installed.orEmpty().firstOrNull { it.id == id }
    // Removed here or elsewhere: there is nothing left to show.
    LaunchedEffect(installed, extension) { if (installed != null && extension == null) onGone() }
    if (extension == null) return
    val free = id !in busy
    var asksToRemove by remember(id) { mutableStateOf(false) }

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
            if (extension.isLocal) {
                Text(
                    stringResource(if (extension.isUnsigned) R.string.extension_local_unsigned else R.string.extension_local),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    ZenListGroup {
        ZenSwitchListItem(
            headline = stringResource(R.string.extension_use),
            supportingText = (extension.offReason ?: R.string.extensions_stopped.takeIf { stopped && extension.isOn })
                ?.let { stringResource(it) },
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
        if (extension.isLocal) {
            FileRow(
                R.string.extension_reload_file,
                subtitle = R.string.extension_update_updated.takeIf { updates[id] == ExtensionUpdate.UPDATED },
                enabled = free,
                rememberExtensionFile(extension),
            )
        } else {
            UpdateRow(extension, updates[id], free)
        }
    }

    val fixed = accessLines(
        // What can be taken back stands in the section below.
        extension.requiredSites - extension.optionalSites.toSet(),
        extension.requiredPermissions - extension.optionalPermissions.toSet(),
        namesUnknown = false,
    )
    val hasChoices = extension.optionalSites.isNotEmpty() || extension.optionalPermissions.isNotEmpty() ||
        extension.optionalData.isNotEmpty()
    SettingsSection(stringResource(R.string.extension_access_section)) {
        if (fixed.isEmpty()) ZenListItem(headline = stringResource(R.string.extension_access_nothing))
        fixed.forEach { ZenListItem(headline = it) }
    }
    if (fixed.isNotEmpty()) SettingsNote(stringResource(R.string.extension_access_fixed))

    if (hasChoices) {
        OptionalAccess(extension, free)
        SettingsNote(stringResource(R.string.extension_access_reload))
    }

    if (extension.requiredData.any { it != "none" }) {
        SettingsSection(stringResource(R.string.extension_data_section)) {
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
        RemoveExtensionDialog(
            name = extension.name,
            onRemove = {
                asksToRemove = false
                Extensions.remove(extension)
            },
            onDismiss = { asksToRemove = false },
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
    SettingsSection(stringResource(R.string.extension_optional_section)) {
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
internal fun SettingsSection(title: String, action: @Composable () -> Unit = {}, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SettingsSectionLabel(title) }
            action()
        }
        ZenListGroup(content = rows)
    }
}

@Composable
internal fun SettingsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
