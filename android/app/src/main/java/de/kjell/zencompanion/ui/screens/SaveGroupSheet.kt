package de.kjell.zencompanion.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.sync.TabsToSave
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.BrowserRepository
import de.kjell.zencompanion.ui.components.PinDestination
import de.kjell.zencompanion.ui.components.PinDestinationPicker
import de.kjell.zencompanion.ui.components.PinDestinationPickerStyle
import de.kjell.zencompanion.ui.components.SaveKindMenuButton
import de.kjell.zencompanion.ui.sheets.ZenSheet
import de.kjell.zencompanion.ui.theme.ZenLoadingIndicator
import de.kjell.zencompanion.ui.theme.ZenTheme
import de.kjell.zencompanion.util.FriendlyError
import de.kjell.zencompanion.util.Haptics
import de.kjell.zencompanion.util.PageTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Save to Zen…" in a tab group's menu: the group's name, the space it goes to
 * and, where the desktop browser has them, a pinned or a normal group. The
 * group stays open in the app. Port of `SaveGroupSheet.swift`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SaveGroupSheet(
    group: OpenTab,
    repository: BrowserRepository,
    spaces: List<ZenSpaces.ZenSpace>,
    /** "Save shared link as", already pinned where normal tabs aren't synced. */
    preferredKind: SaveKind,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = remember { repository.browser() }
    // Its ids stay the same until the sheet closes: saving again after an
    // error completes the same folder.
    val save = remember { groupToSave(group) } ?: return
    var name by remember { mutableStateOf(save.folder?.name.orEmpty()) }
    var destination by remember {
        val last = repository.lastSpaceId()
        mutableStateOf(PinDestination(spaceId = (spaces.firstOrNull { it.id == last } ?: spaces.first()).id))
    }
    var chosenKind by remember { mutableStateOf(preferredKind) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var spaceMenuOpen by remember { mutableStateOf(false) }

    // A normal group only where the browser syncs one, for this very space.
    val offersNormal = browser.savesNormalGroups &&
        repository.cachedSnapshot?.normalTabsCapability == ZenSpaces.NormalTabsCapability.ENABLED &&
        spaces.firstOrNull { it.id == destination.spaceId }?.takesNormalTabs != false
    val kind = if (offersNormal) chosenKind else SaveKind.PINNED

    fun commit() {
        val folder = save.folder?.copy(name = name.trim()) ?: return
        if (saving || folder.name.isEmpty()) return
        saving = true
        error = null
        scope.launch {
            try {
                // Leaving the browser must not cut the write off.
                withContext(NonCancellable) {
                    repository.saveTabs(save.copy(folder = folder), destination.spaceId, null, kind)
                }
                Haptics.perform(context, Haptics.Kind.CONFIRM)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = FriendlyError.messageRes(e)
            }
            saving = false
        }
    }

    // System chrome, not the page's: see `SendToDeviceSheet`.
    ZenTheme(darkTheme = isSystemInDarkTheme(), jumps = true) {
        ZenSheet(onDismiss = onDismiss, skipPartiallyExpanded = true, dismissible = !saving) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.group_save_to_title, browser.displayName),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
                val saved = save.tabs.size
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.group_name)) },
                    supportingText = {
                        // "2 of 3 tabs" when private or empty tabs stay behind.
                        Text(
                            if (saved == group.pages.size) {
                                pluralStringResource(R.plurals.archive_tab_count, saved, saved)
                            } else {
                                stringResource(R.string.group_save_count, saved, group.pages.size)
                            },
                        )
                    },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (offersNormal) {
                        SaveKindMenuButton(
                            selected = kind,
                            onSelect = { chosenKind = it },
                            enabled = !saving,
                            medium = true,
                        )
                    }
                    PinDestinationPicker(
                        spaces = spaces,
                        selected = destination,
                        isSpaceMenuOpen = spaceMenuOpen,
                        isFolderMenuOpen = false,
                        onSelect = {
                            Haptics.perform(context, Haptics.Kind.SELECTION)
                            destination = it
                        },
                        onSpaceMenuOpenChange = { spaceMenuOpen = it },
                        onFolderMenuOpenChange = {},
                        onMenuWillOpen = {},
                        onMenuDidDismiss = {},
                        modifier = Modifier.weight(1f, fill = false),
                        style = PinDestinationPickerStyle.ShareCapsule,
                        hideFolders = true,
                        enabled = !saving,
                    )
                }
                error?.let {
                    Text(
                        text = stringResource(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    onClick = ::commit,
                    enabled = !saving && name.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.MediumContentPadding,
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                ) {
                    if (saving) {
                        ZenLoadingIndicator(
                            color = LocalContentColor.current,
                            modifier = Modifier.size(ButtonDefaults.MediumIconSize),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.group_save_to_title, browser.displayName),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A group as it can go to the desktop: private tabs and those without a web
 * address stay behind. Null when nothing is left.
 */
internal fun groupToSave(tab: OpenTab): TabsToSave? {
    val group = tab.group ?: return null
    val entries = tab.members.mapNotNull { entryToSave(it.pages) }
    if (entries.isEmpty()) return null
    return TabsToSave(TabsToSave.Folder(name = group.name), entries)
}

/** A Split View on its own; null unless both halves can be saved. */
internal fun splitToSave(tab: OpenTab): TabsToSave? {
    if (!tab.isSplit) return null
    val entry = entryToSave(tab.pages)?.takeIf { it.tabs.size == tab.pages.size } ?: return null
    return TabsToSave(folder = null, entries = listOf(entry))
}

private fun entryToSave(pages: List<OpenPage>): TabsToSave.Entry? = pages
    .filter { page ->
        page.privateProfile == null &&
            (page.url.startsWith("http://", ignoreCase = true) || page.url.startsWith("https://", ignoreCase = true))
    }
    .map { TabsToSave.Tab(url = it.url, title = PageTitle.headline(it.title, it.url)) }
    .takeIf { it.isNotEmpty() }
    ?.let { TabsToSave.Entry(tabs = it) }
