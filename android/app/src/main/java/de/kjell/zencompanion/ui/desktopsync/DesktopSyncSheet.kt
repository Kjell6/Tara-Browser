package de.kjell.zencompanion.ui.desktopsync

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.sync.ardia.ArdiaPhrase
import de.kjell.zencompanion.ui.DesktopSyncText
import de.kjell.zencompanion.ui.sheets.SheetContentBottomSpacing
import de.kjell.zencompanion.ui.sheets.ZenSheet
import de.kjell.zencompanion.ui.sheets.settingsSheetPage
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenListSectionLabel
import de.kjell.zencompanion.ui.theme.ZenLoadingIndicator
import de.kjell.zencompanion.ui.theme.ZenPageHeading
import de.kjell.zencompanion.ui.theme.ZenSheetTopBar

/**
 * Setting up Desktop Sync: which browser runs on the computer, then that
 * browser's own way in. Also where Settings switches to another one; the connected
 * browser goes once that one is set up. Zen's sign-in is a web page with a sheet of its own.
 *
 * Port of `DesktopSyncSheet.swift` and `ArdiaSetupView.swift`.
 */
@Composable
fun DesktopSyncSheet(
    connected: DesktopBrowser?,
    onZen: () -> Unit,
    /** Stores the finished Ardia account; throws when that fails. */
    onConnected: (AccountStore.AccountSnapshot) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val model: ArdiaSetupViewModel = viewModel(
        factory = viewModelFactory {
            initializer { ArdiaSetupViewModel(LiveArdiaJoining(context.applicationContext)) }
        },
    )
    val state by model.state.collectAsState()
    var showsArdia by rememberSaveable { mutableStateOf(false) }

    fun close() {
        model.close()
        onDismiss()
    }

    ZenSheet(
        onDismiss = ::close,
        skipPartiallyExpanded = true,
        dismissOnBackPress = !showsArdia,
        dismissible = !state.isConnecting,
    ) {
        BackHandler(enabled = showsArdia) {
            if (state.isConnecting) model.cancel() else showsArdia = false
        }
        Column(Modifier.settingsSheetPage()) {
            if (showsArdia) {
                ZenSheetTopBar(
                    title = DesktopBrowser.ARDIA.displayName,
                    onClose = null,
                    onBack = { if (state.isConnecting) model.cancel() else showsArdia = false },
                )
                ArdiaSetupPage(
                    state = state,
                    model = model,
                    onConnect = {
                        model.connect { account ->
                            onConnected(account)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                ZenSheetTopBar(title = stringResource(R.string.desktop_sync_title), onClose = ::close)
                BrowserPicker(
                    connected = connected,
                    onPick = {
                        when (it) {
                            DesktopBrowser.ZEN -> onZen()
                            DesktopBrowser.ARDIA -> showsArdia = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BrowserPicker(
    connected: DesktopBrowser?,
    onPick: (DesktopBrowser) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = SheetContentBottomSpacing),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ZenPageHeading(stringResource(R.string.desktop_sync_pick_title))
        ZenListGroup {
            DesktopBrowser.entries.forEach { browser ->
                ZenListItem(
                    headline = browser.displayName,
                    supportingText = stringResource(
                        if (browser == connected) R.string.desktop_sync_connected else DesktopSyncText.howToConnect(browser),
                    ),
                    onClick = { onPick(browser) }.takeIf { browser != connected },
                    leadingContent = {
                        Icon(
                            if (browser.usesMozillaAccount) Icons.Outlined.Person else Icons.Outlined.Folder,
                            contentDescription = null,
                        )
                    },
                    trailingContent = {
                        if (browser == connected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                )
            }
        }
        Note(
            if (connected != null) {
                stringResource(R.string.desktop_sync_switch_note, connected.displayName)
            } else {
                stringResource(R.string.desktop_sync_pick_note)
            },
        )
        Note(DesktopSyncText.disclaimer(null))
    }
}

@Composable
private fun ArdiaSetupPage(
    state: ArdiaSetupViewModel.State,
    model: ArdiaSetupViewModel,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) model.picked(folder.toString())
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ardia_setup_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            ZenListSectionLabel(stringResource(R.string.ardia_setup_folder))
            ZenListGroup {
                ZenListItem(
                    headline = when {
                        state.folder == null -> stringResource(R.string.ardia_setup_folder_choose)
                        else -> state.folderName ?: stringResource(R.string.ardia_setup_folder_chosen)
                    },
                    onClick = { picker.launch(null) },
                    enabled = !state.isConnecting,
                    leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                    trailingContent = {
                        if (state.folder == null) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                        } else {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
            }
            Note(stringResource(R.string.ardia_setup_folder_hint))

            ZenListSectionLabel(stringResource(R.string.ardia_setup_phrase))
            PhraseField(state, onChange = model::setPhrase, onPaste = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                    ?.let { model.setPhrase(it.toString()) }
                focus.clearFocus()
            })
            Note(stringResource(R.string.ardia_setup_phrase_kept))

            state.errorRes?.let { Problem(stringResource(it)) }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .heightIn(min = 56.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.isConnecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ZenLoadingIndicator(modifier = Modifier.size(28.dp))
                    Text(
                        text = stringResource(R.string.ardia_setup_connecting),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                Button(
                    onClick = {
                        focus.clearFocus()
                        onConnect()
                    },
                    enabled = state.canConnect,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ardia_setup_connect),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhraseField(
    state: ArdiaSetupViewModel.State,
    onChange: (String) -> Unit,
    onPaste: () -> Unit,
) {
    OutlinedTextField(
        value = state.phrase,
        onValueChange = onChange,
        enabled = !state.isConnecting,
        placeholder = { Text(stringResource(R.string.ardia_setup_phrase_placeholder)) },
        isError = state.phraseProblem != null,
        supportingText = {
            val problem = state.phraseProblem
            Text(if (problem == null) count(state.wordCount) else problemText(problem))
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        minLines = 4,
        maxLines = 8,
        // A password field for the keyboard: it must not learn or suggest the words.
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = onPaste, enabled = !state.isConnecting, shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.ardia_setup_phrase_paste), modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun count(words: Int): String =
    stringResource(R.string.ardia_setup_phrase_count, words, ArdiaPhrase.WORD_COUNT)

@Composable
private fun problemText(problem: ArdiaPhraseProblem): String = when (problem) {
    is ArdiaPhraseProblem.WordCount -> count(problem.count)
    is ArdiaPhraseProblem.UnknownWord ->
        stringResource(R.string.ardia_setup_phrase_unknown_word, problem.word, problem.position)
    ArdiaPhraseProblem.Checksum -> stringResource(R.string.ardia_setup_phrase_checksum)
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun Problem(text: String) {
    ZenListGroup {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(16.dp),
        )
    }
}
