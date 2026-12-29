package de.kjell.zencompanion.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.ui.DesktopSyncText
import de.kjell.zencompanion.ui.desktopsync.DesktopBrowserChoice
import de.kjell.zencompanion.ui.LocalDesktopBrowser
import de.kjell.zencompanion.data.BookmarksSaving
import de.kjell.zencompanion.data.BookmarksSource
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.EssentialsColumns
import de.kjell.zencompanion.data.BrowserControlsMode
import de.kjell.zencompanion.data.TabLayout
import de.kjell.zencompanion.data.PageMenuLayout
import de.kjell.zencompanion.data.TabSortOrder
import de.kjell.zencompanion.data.ForceDarkSchedule
import de.kjell.zencompanion.data.LaunchDestination
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.SearchEssentialsStore
import de.kjell.zencompanion.ui.screens.PageMenuNames
import de.kjell.zencompanion.data.SearchEngine
import de.kjell.zencompanion.data.SearchEngineValidation
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.supporter.SupporterStore
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.PreferencesState
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.components.DefaultBrowser
import de.kjell.zencompanion.ui.components.rememberDefaultBrowserRequest
import de.kjell.zencompanion.ui.components.rememberIsDefaultBrowser
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenSheetTopBar
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenListValue
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuCheck
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenSelectableMenuItem
import de.kjell.zencompanion.ui.theme.ZenSwitchListItem
import de.kjell.zencompanion.ui.theme.zenListItemColors

/**
 * Settings rows that only make sense with a Mozilla account. Signed out they
 * are gone rather than disabled: they would have nothing to change.
 */
internal object AccountOnlySettings {
    /** Saves a shared link as pinned or normal: needs a space to save into. */
    fun showsSaveKind(signedIn: Boolean): Boolean = signedIn

    /**
     * Essentials per row is no longer offered. Whoever chose a number keeps it,
     * and the row, until they go back to automatic.
     */
    fun showsEssentialsColumns(signedIn: Boolean, columns: EssentialsColumns): Boolean =
        signedIn && columns != EssentialsColumns.AUTOMATIC
}

/**
 * Native Material 3 Settings Bottom Sheet.
 *
 * Rows are grouped (default browser, account, save kind, browser, layout,
 * feedback, about) and
 * change in place, except the Browser group: its three rows (Search, Pages &
 * tabs, Privacy & blocking) each open a sub-screen, so the browser's many
 * options stay one tap away without crowding the main sheet.
 *
 * @param onDone dismisses the whole sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    /** Signed out the account card offers sign-in instead of email and sign-out. */
    signedIn: Boolean,
    email: String?,
    isDemo: Boolean,
    preferences: PreferencesState,
    normalTabsCapability: ZenSpaces.NormalTabsCapability,
    /** The synced spaces, for the Essentials page's Zen preview and its containers. */
    snapshot: ZenSpaces.ZenSnapshot,
    /** Sets up Desktop Sync with a browser. Only offered while signed out. */
    onSignIn: (DesktopBrowser) -> Unit,
    onSetSearchEngine: (SearchEngine) -> Unit,
    onAddSearchEngine: (String, String) -> SearchEngineValidation?,
    onDeleteSearchEngine: (String) -> Unit,
    onSetOpenSpaceLinksExternally: (Boolean) -> Unit,
    onSetEssentialsColumns: (EssentialsColumns) -> Unit,
    onSetSaveKind: (SaveKind) -> Unit,
    onSetBookmarkSourceEnabled: (BookmarksSource, Boolean) -> Unit,
    onSetBookmarksZenToolbarOnly: (Boolean) -> Unit,
    onSetLaunchDestination: (LaunchDestination) -> Unit,
    onSetPeekSpaceTabs: (Boolean) -> Unit,
    onSetKeptPageLifetime: (KeptPageLifetime) -> Unit,
    onSetForceDark: (Boolean) -> Unit,
    onSetForceDarkSchedule: (ForceDarkSchedule) -> Unit,
    onSetControlsMode: (BrowserControlsMode) -> Unit,
    onSetTabLayout: (TabLayout) -> Unit,
    onSetTabSortOrder: (TabSortOrder) -> Unit,
    onSetPageMenuLayout: (PageMenuLayout) -> Unit,
    onSetPageZoom: (Int) -> Unit,
    onSetRequestDesktopSite: (Boolean) -> Unit,
    onSetLinkPreviews: (Boolean) -> Unit,
    onSetOpenLinksInSheet: (Boolean) -> Unit,
    onSetImageSearch: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onDone: () -> Unit,
    /** Opens on the extensions: one's own page by its id, or their list for an empty one. */
    startsAtExtension: String? = null,
) {
    // No account behind the sync: there is nothing to sign out of.
    val onlyDisconnects = LocalDesktopBrowser.current?.usesMozillaAccount == false
    var showSignOutDialog by remember { mutableStateOf(false) }
    // Saved: a theme flip or a rotation recreates the activity, and the sheet
    // must come back on the page it was showing, not at its root.
    var page by rememberSaveable(stateSaver = SettingsPageSaver) {
        mutableStateOf(
            when {
                startsAtExtension == null -> SettingsPage.MAIN
                startsAtExtension.isEmpty() -> SettingsPage.EXTENSIONS
                else -> SettingsPage.EXTENSION
            },
        )
    }
    var extensionId by rememberSaveable { mutableStateOf(startsAtExtension.orEmpty()) }
    // Asked for another one while the sheet is up: "Settings" once it was added.
    var openedFor by rememberSaveable { mutableStateOf(startsAtExtension) }
    LaunchedEffect(startsAtExtension) {
        if (startsAtExtension == openedFor) return@LaunchedEffect
        openedFor = startsAtExtension
        if (startsAtExtension == null) return@LaunchedEffect
        extensionId = startsAtExtension
        page = if (startsAtExtension.isEmpty()) SettingsPage.EXTENSIONS else SettingsPage.EXTENSION
    }
    // Kept here, not inside each page: a page leaves the composition when
    // another opens, and Back must find it where it was left.
    val scrollStates = SettingsPage.entries.associateWith { rememberScrollState() }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = {
                Text(
                    text = stringResource(
                        when {
                            isDemo -> R.string.demo_exit
                            onlyDisconnects -> R.string.settings_disconnect_dialog_title
                            else -> R.string.settings_sign_out_dialog_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = if (isDemo) {
                null
            } else {
                {
                    Text(
                        text = stringResource(
                            if (onlyDisconnects) {
                                R.string.settings_disconnect_dialog_message
                            } else {
                                R.string.settings_sign_out_dialog_message
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        text = stringResource(
                            when {
                                isDemo -> R.string.demo_exit
                                onlyDisconnects -> R.string.home_disconnect
                                else -> R.string.settings_sign_out_confirm
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }, shapes = ButtonDefaults.shapes()) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }

    ZenSheet(
        onDismiss = onDone,
        skipPartiallyExpanded = true,
        // The settings pages sit on the grouped fill; their cards are cells.
        containerColor = LocalZenColors.current.grouped,
    ) {
        // Inside the sheet's content: the modal sheet's dialog owns Back at the
        // window level, so a handler composed outside it never sees the press
        // and Back closed the whole sheet instead of returning to the parent.
        // On the root page the handler is off and the sheet's own dismiss runs.
        BackHandler(enabled = page != SettingsPage.MAIN) {
            page = page.parent
        }

        when (page) {
            SettingsPage.MAIN -> Unit
            SettingsPage.SEARCH -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_search_engine),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsSearchBody(
                        preferences = preferences,
                        onSetSearchEngine = onSetSearchEngine,
                        onDeleteSearchEngine = onDeleteSearchEngine,
                        onOpenAddSearchEngine = { page = SettingsPage.ADD_ENGINE },
                        onSetImageSearch = onSetImageSearch,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.ESSENTIALS, SettingsPage.ZEN_ESSENTIALS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.essentials_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsEssentialsBody(snapshot = snapshot, signedIn = signedIn)
                }
                return@ZenSheet
            }
            SettingsPage.BOOKMARKS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_bookmarks),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsBookmarksBody(
                        preferences = preferences,
                        signedIn = signedIn || isDemo,
                        onSetEnabled = onSetBookmarkSourceEnabled,
                        onSetZenToolbarOnly = onSetBookmarksZenToolbarOnly,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.TABS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_tabs),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsTabsBody(
                        preferences = preferences,
                        onSetTabLayout = onSetTabLayout,
                        onSetTabSortOrder = onSetTabSortOrder,
                        onSetKeptPageLifetime = onSetKeptPageLifetime,
                        onSetLinkPreviews = onSetLinkPreviews,
                        onSetOpenLinksInSheet = onSetOpenLinksInSheet,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.PAGE_MENU -> {
                val context = LocalContext.current
                LaunchedEffect(Unit) { SearchEssentialsStore.load(context) }
                val essentials by SearchEssentialsStore.state.collectAsState()
                var isEditing by rememberSaveable { mutableStateOf(false) }
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.page_menu_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                    actions = {
                        IconButton(onClick = { isEditing = !isEditing }, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = if (isEditing) Icons.Outlined.Check else Icons.Outlined.Edit,
                                contentDescription = stringResource(
                                    if (isEditing) R.string.page_menu_finish else R.string.page_menu_edit,
                                ),
                            )
                        }
                    },
                ) {
                    SettingsPageMenuBody(
                        layout = preferences.pageMenuLayout,
                        names = PageMenuNames(
                            tabKind = preferences.saveKind
                                .takeIf { normalTabsCapability == ZenSpaces.NormalTabsCapability.ENABLED }
                                ?: SaveKind.PINNED,
                            bookmarks = BookmarksSaving.effectiveSources(context).isNotEmpty(),
                            essentials = essentials.acceptsAdditions(signedIn),
                            extensions = Extensions.installed.collectAsState().value,
                        ),
                        isEditing = isEditing,
                        scrollState = scrollStates.getValue(page),
                        onSetLayout = onSetPageMenuLayout,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.GLOBAL -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_global_site_settings),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsGlobalBody(
                        preferences = preferences,
                        onSetForceDark = onSetForceDark,
                        onSetForceDarkSchedule = onSetForceDarkSchedule,
                        onSetRequestDesktopSite = onSetRequestDesktopSite,
                        onSetPageZoom = onSetPageZoom,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.PRIVACY -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_privacy_blocking),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsPrivacyBody(onOpenRegionalFilters = { page = SettingsPage.REGIONAL_FILTERS })
                }
                return@ZenSheet
            }
            SettingsPage.EXTENSIONS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.extensions_page_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsExtensionsBody(
                        onOpen = {
                            extensionId = it.id
                            page = SettingsPage.EXTENSION
                        },
                        onOpenUserScripts = { page = SettingsPage.USERSCRIPTS },
                    )
                }
                return@ZenSheet
            }
            SettingsPage.USERSCRIPTS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.userscripts_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    LaunchedEffect(Unit) { scrollStates.getValue(SettingsPage.USERSCRIPT).scrollTo(0) }
                    SettingsUserScriptsBody(onEdit = { page = SettingsPage.USERSCRIPT })
                }
                return@ZenSheet
            }
            SettingsPage.USERSCRIPT, SettingsPage.USERSCRIPT_REVIEW -> {
                val isNew = !UserScriptDraft.isSaved
                if (page == SettingsPage.USERSCRIPT_REVIEW) {
                    LaunchedEffect(Unit) { scrollStates.getValue(SettingsPage.USERSCRIPT_REVIEW).scrollTo(0) }
                }
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(
                        when {
                            page == SettingsPage.USERSCRIPT_REVIEW -> R.string.userscript_review_title
                            isNew -> R.string.userscript_new_title
                            else -> R.string.userscript_edit_title
                        },
                    ),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    if (page == SettingsPage.USERSCRIPT_REVIEW) {
                        SettingsUserScriptReviewBody(onSaved = { page = SettingsPage.USERSCRIPTS })
                    } else {
                        SettingsUserScriptBody(
                            onReview = { page = SettingsPage.USERSCRIPT_REVIEW },
                            onGone = { page = SettingsPage.USERSCRIPTS },
                        )
                    }
                }
                return@ZenSheet
            }
            SettingsPage.EXTENSION -> {
                val installed by Extensions.installed.collectAsState()
                // The place on the page of the one before says nothing about this one.
                LaunchedEffect(extensionId) { scrollStates.getValue(SettingsPage.EXTENSION).scrollTo(0) }
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = installed?.firstOrNull { it.id == extensionId }?.name
                        ?: stringResource(R.string.extensions_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsExtensionBody(id = extensionId, onGone = { page = SettingsPage.EXTENSIONS })
                }
                return@ZenSheet
            }
            SettingsPage.REGIONAL_FILTERS -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.blocking_regional),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsRegionalFiltersBody()
                }
                return@ZenSheet
            }
            SettingsPage.ADD_ENGINE -> {
                // On success the screen calls onBack, which leads to Search.
                SettingsAddSearchEngineScreen(
                    onSubmit = onAddSearchEngine,
                    onBack = { page = page.parent },
                    onDone = onDone,
                )
                return@ZenSheet
            }
            SettingsPage.DESKTOP_SYNC -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.desktop_sync_title),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsDesktopSyncBody(
                        signedIn = signedIn,
                        email = email,
                        isDemo = isDemo,
                        preferences = preferences,
                        normalTabsCapability = normalTabsCapability,
                        onSignIn = onSignIn,
                        onSignOut = { showSignOutDialog = true },
                        onSetSaveKind = onSetSaveKind,
                        onSetBookmarkSourceEnabled = onSetBookmarkSourceEnabled,
                        onOpenEssentials = { page = SettingsPage.ZEN_ESSENTIALS },
                        onSetPeekSpaceTabs = onSetPeekSpaceTabs,
                        onSetEssentialsColumns = onSetEssentialsColumns,
                        onSetOpenSpaceLinksExternally = onSetOpenSpaceLinksExternally,
                    )
                }
                return@ZenSheet
            }
            SettingsPage.LICENSES -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_licenses),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SettingsLicensesBody()
                }
                return@ZenSheet
            }
            SettingsPage.SUPPORT -> {
                SettingsSubpage(
                    scrollState = scrollStates.getValue(page),
                    title = stringResource(R.string.settings_support_section),
                    onBack = { page = page.parent },
                    onDone = onDone,
                ) {
                    SupporterBody(store = SupporterStore.shared(LocalContext.current))
                }
                return@ZenSheet
            }
        }

        Column(Modifier.settingsSheetPage()) {
            SettingsTopBar(
                title = stringResource(R.string.settings_title),
                onBack = null,
                onDone = onDone,
            )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scrollStates.getValue(SettingsPage.MAIN))
                .padding(horizontal = 16.dp)
                .padding(
                    top = SheetContentTopSpacing,
                    bottom = SheetContentBottomSpacing,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            SettingsDefaultBrowserCard()

            SettingsDesktopSyncEntry(isDemo = isDemo, onOpen = { page = SettingsPage.DESKTOP_SYNC })

            ZenListGroup(modifier = Modifier.fillMaxWidth()) {
                SettingsControlsPicker(
                    selected = preferences.controlsMode,
                    onSelect = onSetControlsMode,
                )

                SettingsLaunchDestinationRow(
                    launchDestination = preferences.launchDestination,
                    signedIn = signedIn,
                    onSetLaunchDestination = onSetLaunchDestination,
                )

                SettingsNavRow(
                    title = stringResource(R.string.settings_tabs),
                    icon = Icons.Outlined.BookmarkBorder,
                    onClick = { page = SettingsPage.TABS },
                )

                SettingsNavRow(
                    title = stringResource(R.string.page_menu_title),
                    icon = Icons.Outlined.MoreVert,
                    onClick = { page = SettingsPage.PAGE_MENU },
                )
            }

            SettingsSavedSection(
                onOpenEssentials = { page = SettingsPage.ESSENTIALS },
                onOpenBookmarks = { page = SettingsPage.BOOKMARKS },
            )

            SettingsBrowserSection(
                onOpenSearch = { page = SettingsPage.SEARCH },
                onOpenPrivacy = { page = SettingsPage.PRIVACY },
                onOpenGlobal = { page = SettingsPage.GLOBAL },
                onOpenExtensions = { page = SettingsPage.EXTENSIONS },
            )

            SettingsSupportSection(onOpenSupport = { page = SettingsPage.SUPPORT })

            SettingsFeedbackSection()

            SettingsAboutSection(
                onOpenOnboarding = onOpenOnboarding,
                onOpenLicenses = { page = SettingsPage.LICENSES },
            )

            SettingsFooter()
        }
        }
    }
}

/**
 * The sheet's native top app bar: back on a sub-page, the title, and close.
 * Transparent on the sheet, with no insets of its own (the sheet has them).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(
    title: String,
    onBack: (() -> Unit)?,
    onDone: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    ZenSheetTopBar(title = title, onClose = onDone, onBack = onBack, actions = actions)
}

/** The connected browser at the top of the page, with the account under it. */
@Composable
private fun SettingsBrowserHeader(browser: DesktopBrowser, email: String?, isDemo: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        if (isDemo) {
            Icon(
                imageVector = Icons.Outlined.LaptopMac,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(64.dp),
            )
        } else {
            Image(
                painter = painterResource(browser.logo),
                contentDescription = null,
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .size(64.dp),
            )
        }
        Text(
            text = if (isDemo) stringResource(R.string.demo_account_name) else browser.displayName,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            // The address, or how a sync with no account is connected.
            text = if (isDemo) {
                stringResource(R.string.demo_account_caption)
            } else {
                DesktopSyncText.connection(browser)?.let { stringResource(it) } ?: email.orEmpty()
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Leaving the browser. The way to another one: signed out, all of them are on offer again. */
@Composable
private fun SettingsSignOutRow(
    browser: DesktopBrowser,
    isDemo: Boolean,
    onSignOut: () -> Unit,
) {
    ZenListGroup {
        ZenListItem(
            headline = stringResource(
                when {
                    isDemo -> R.string.demo_exit
                    browser.usesMozillaAccount -> R.string.home_sign_out
                    else -> R.string.home_disconnect
                },
            ),
            onClick = onSignOut,
            colors = zenListItemColors(headlineColor = MaterialTheme.colorScheme.error),
            leadingContent = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ExitToApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
        )
    }
}

/**
 * The first group on the root: make Tara Browser the system's browser (see
 * [rememberDefaultBrowserRequest] for how a tap works across Android versions
 * and makers). Once Tara Browser is the default the group is gone, as if the
 * setting did not exist; it comes back if another browser takes the role.
 */
@Composable
private fun SettingsDefaultBrowserCard() {
    var isDefault by rememberIsDefaultBrowser()
    val context = LocalContext.current
    val request = rememberDefaultBrowserRequest(
        onChanged = { isDefault = DefaultBrowser.isDefault(context) },
    )
    if (isDefault) return
    ZenListGroup(modifier = Modifier.fillMaxWidth()) {
        ZenListItem(
            headline = stringResource(R.string.settings_set_default_browser),
            supportingText = stringResource(R.string.settings_default_browser_subtitle),
            onClick = request,
            leadingContent = {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                )
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                )
            },
        )
    }
}

/**
 * Desktop Sync on the root: one row into the account page, with the line that
 * explains what it syncs. Signed out the page is the choice of browser.
 */
@Composable
private fun SettingsDesktopSyncEntry(isDemo: Boolean, onOpen: () -> Unit) {
    ZenListGroup(modifier = Modifier.fillMaxWidth()) {
        ZenListItem(
            headline = stringResource(R.string.desktop_sync_title),
            supportingText = when (val browser = LocalDesktopBrowser.current) {
                null -> stringResource(R.string.settings_desktop_sync_subtitle)
                else -> if (isDemo) {
                    stringResource(R.string.demo_account_name)
                } else {
                    stringResource(R.string.settings_desktop_sync_connected, browser.displayName)
                }
            },
            onClick = onOpen,
            leadingContent = {
                Icon(
                    imageVector = Icons.Outlined.Devices,
                    contentDescription = null,
                )
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                )
            },
        )
    }
}

/**
 * The Desktop Sync page: the browser and its account (or sign-in when signed
 * out), the choices that need an account, signing out, the disclaimer.
 */
@Composable
private fun SettingsDesktopSyncBody(
    signedIn: Boolean,
    email: String?,
    isDemo: Boolean,
    preferences: PreferencesState,
    normalTabsCapability: ZenSpaces.NormalTabsCapability,
    onSignIn: (DesktopBrowser) -> Unit,
    onSignOut: () -> Unit,
    onSetSaveKind: (SaveKind) -> Unit,
    onSetBookmarkSourceEnabled: (BookmarksSource, Boolean) -> Unit,
    onOpenEssentials: () -> Unit,
    onSetPeekSpaceTabs: (Boolean) -> Unit,
    onSetEssentialsColumns: (EssentialsColumns) -> Unit,
    onSetOpenSpaceLinksExternally: (Boolean) -> Unit,
) {
    val isDefaultBrowser by rememberIsDefaultBrowser()
    if (signedIn) {
        val browser = LocalDesktopBrowser.current ?: DesktopBrowser.ZEN
        SettingsBrowserHeader(browser = browser, email = email, isDemo = isDemo)
    } else {
        DesktopBrowserChoice(onPick = onSignIn)
    }

    if (signedIn) {
        // The Bookmarks page's Zen switch, and the Essentials page one tap
        // away; Back from there returns here.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsSectionLabel(stringResource(
                    R.string.settings_from_desktop_section,
                    (LocalDesktopBrowser.current ?: DesktopBrowser.ZEN).displayName,
                ))

            ZenListGroup {
                ZenSwitchListItem(
                    headline = DesktopSyncText.bookmarksTitle(),
                    supportingText = stringResource(R.string.settings_from_zen_bookmarks_subtitle),
                    icon = Icons.Outlined.BookmarkBorder,
                    checked = preferences.bookmarksZenEnabled,
                    onCheckedChange = { onSetBookmarkSourceEnabled(BookmarksSource.ZEN, it) },
                )
                SettingsNavRow(
                    title = stringResource(R.string.essentials_title),
                    icon = Icons.Outlined.GridView,
                    onClick = onOpenEssentials,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsSectionLabel(stringResource(R.string.settings_spaces_section))

            ZenListGroup {
                if (AccountOnlySettings.showsSaveKind(signedIn) &&
                    normalTabsCapability != ZenSpaces.NormalTabsCapability.ABSENT
                ) {
                    SettingsSaveKindRow(
                        saveKind = preferences.saveKind,
                        normalTabsCapability = normalTabsCapability,
                        onSetSaveKind = onSetSaveKind,
                    )
                }
                ZenSwitchListItem(
                    headline = stringResource(R.string.settings_peek_space_tabs),
                    icon = Icons.Outlined.Layers,
                    checked = preferences.peekSpaceTabs,
                    onCheckedChange = onSetPeekSpaceTabs,
                )
                // The default browser being Tara itself, there is nowhere else to go.
                if (!isDefaultBrowser) {
                    ZenSwitchListItem(
                        headline = stringResource(R.string.settings_open_space_links_externally),
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        checked = preferences.openSpaceLinksExternally,
                        onCheckedChange = onSetOpenSpaceLinksExternally,
                    )
                }
                if (AccountOnlySettings.showsEssentialsColumns(signedIn, preferences.essentialsColumns)) {
                    SettingsEssentialsColumnsRow(
                        preferences = preferences,
                        onSetEssentialsColumns = onSetEssentialsColumns,
                    )
                }
            }
        }
    }

    if (signedIn) {
        SettingsSignOutRow(
            browser = LocalDesktopBrowser.current ?: DesktopBrowser.ZEN,
            isDemo = isDemo,
            onSignOut = onSignOut,
        )
    }

    // The not-affiliated note, a quiet line at the end of the page.
    Text(
        text = DesktopSyncText.disclaimer(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SettingsSaveKindRow(
    saveKind: SaveKind,
    normalTabsCapability: ZenSpaces.NormalTabsCapability,
    onSetSaveKind: (SaveKind) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val displayed = if (normalTabsCapability == ZenSpaces.NormalTabsCapability.ENABLED) {
        saveKind
    } else {
        SaveKind.PINNED
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        ZenListItem(
            headline = stringResource(R.string.settings_save_kind),
            supportingText = DesktopSyncText.normalTabsOff()
                .takeIf { normalTabsCapability == ZenSpaces.NormalTabsCapability.DISABLED },
            onClick = { menuExpanded = true },
            leadingContent = {
                Icon(
                    imageVector = Icons.Outlined.PushPin,
                    contentDescription = null,
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZenListValue(stringResource(displayed.labelRes()))
                    Icon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                    )
                }
            },
        )

        // The value and its arrow sit at the row's end: the menu opens there.
        Box(modifier = Modifier.align(Alignment.BottomEnd)) {
            ZenMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                ZenMenuGroup(index = 0, count = 1) {
                    SaveKind.entries.forEachIndexed { index, kind ->
                        val enabled = kind != SaveKind.NORMAL ||
                            normalTabsCapability == ZenSpaces.NormalTabsCapability.ENABLED
                        ZenSelectableMenuItem(
                            selected = kind == displayed,
                            onClick = {
                                onSetSaveKind(kind)
                                menuExpanded = false
                            },
                            text = { Text(stringResource(kind.labelRes())) },
                            index = index,
                            count = SaveKind.entries.size,
                            enabled = enabled,
                            selectedLeadingIcon = { ZenMenuCheck() },
                        )
                    }
                }
            }
        }
    }
}

/**
 * What the app opens on a cold start: a new search tab, the tab switcher, the
 * page that was on screen last, or the spaces. Its own card below the save
 * kind choice.
 */
@Composable
private fun SettingsLaunchDestinationRow(
    launchDestination: LaunchDestination,
    signedIn: Boolean,
    onSetLaunchDestination: (LaunchDestination) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    // Spaces need an account: signed out the choice is the tab switcher.
    val displayed = if (!signedIn && launchDestination == LaunchDestination.SPACES) {
        LaunchDestination.TABS
    } else {
        launchDestination
    }
    val options = LaunchDestination.entries.filter { signedIn || it != LaunchDestination.SPACES }

    Box(modifier = Modifier.fillMaxWidth()) {
        ZenListItem(
            headline = stringResource(R.string.settings_launch_destination),
            onClick = { menuExpanded = true },
            leadingContent = {
                Icon(
                    imageVector = Icons.Outlined.Home,
                    contentDescription = null,
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZenListValue(stringResource(displayed.labelRes()))
                    Icon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                    )
                }
            },
        )

        // The value and its arrow sit at the row's end: the menu opens there.
        Box(modifier = Modifier.align(Alignment.BottomEnd)) {
            ZenMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                ZenMenuGroup(index = 0, count = 1) {
                    options.forEachIndexed { index, destination ->
                        ZenSelectableMenuItem(
                            selected = destination == displayed,
                            onClick = {
                                onSetLaunchDestination(destination)
                                menuExpanded = false
                            },
                            text = { Text(stringResource(destination.labelRes())) },
                            index = index,
                            count = options.size,
                            selectedLeadingIcon = { ZenMenuCheck() },
                        )
                    }
                }
            }
        }
    }
}

/** Which screen the sheet shows; [parent] is where Back leads. */
private enum class SettingsPage {
    MAIN, SEARCH, ESSENTIALS, BOOKMARKS, TABS, PAGE_MENU, GLOBAL, PRIVACY, REGIONAL_FILTERS, ADD_ENGINE, DESKTOP_SYNC, LICENSES,
    EXTENSIONS, EXTENSION, USERSCRIPTS, USERSCRIPT, USERSCRIPT_REVIEW, SUPPORT,

    /** The Essentials page opened from Desktop Sync. */
    ZEN_ESSENTIALS;

    val parent: SettingsPage
        get() = when (this) {
            ADD_ENGINE -> SEARCH
            REGIONAL_FILTERS -> PRIVACY
            ZEN_ESSENTIALS -> DESKTOP_SYNC
            EXTENSION, USERSCRIPTS -> EXTENSIONS
            USERSCRIPT -> USERSCRIPTS
            USERSCRIPT_REVIEW -> USERSCRIPT
            else -> MAIN
        }
}

/** The current route survives a configuration change as its name. */
private val SettingsPageSaver: Saver<SettingsPage, String> = Saver(
    save = { it.name },
    restore = { name -> SettingsPage.entries.firstOrNull { it.name == name } ?: SettingsPage.MAIN },
)

/**
 * The frame of a Browser sub-screen: back, title, done, then the page's own
 * groups in one scroll.
 */
@Composable
private fun SettingsSubpage(
    title: String,
    onBack: () -> Unit,
    onDone: () -> Unit,
    scrollState: ScrollState,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(Modifier.settingsSheetPage()) {
        SettingsTopBar(title = title, onBack = onBack, onDone = onDone, actions = actions)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(
                    top = SheetContentTopSpacing,
                    bottom = SheetContentBottomSpacing,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content()
        }
    }
}

private fun SaveKind.labelRes(): Int = when (this) {
    SaveKind.PINNED -> R.string.settings_save_kind_pinned
    SaveKind.NORMAL -> R.string.settings_save_kind_normal
}

private fun LaunchDestination.labelRes(): Int = when (this) {
    LaunchDestination.SEARCH -> R.string.settings_launch_destination_search
    LaunchDestination.TABS -> R.string.settings_launch_destination_tabs
    LaunchDestination.LAST_TAB -> R.string.settings_launch_destination_last_tab
    LaunchDestination.SPACES -> R.string.settings_launch_destination_spaces
}
