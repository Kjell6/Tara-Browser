package de.kjell.zencompanion.ui.sheets

import android.graphics.Bitmap
import android.content.res.Configuration
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.kjell.zencompanion.R
import de.kjell.zencompanion.engine.Extension
import de.kjell.zencompanion.engine.ExtensionNews
import de.kjell.zencompanion.engine.ExtensionPopup
import de.kjell.zencompanion.engine.ExtensionQuestion
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.PageClient
import de.kjell.zencompanion.engine.PageNavigation
import de.kjell.zencompanion.engine.PagePrompts
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.engine.PendingWindow
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenSheetTopBar
import org.mozilla.geckoview.WebExtension

/** What extensions ask, report and show, over whatever is on screen. */
@Composable
fun ExtensionOverlays(
    /** One extension's page in Settings. */
    onManage: (id: String) -> Unit,
) {
    DisposableEffect(Unit) {
        Extensions.screenAppeared()
        onDispose { Extensions.screenLeft() }
    }
    val question by Extensions.question.collectAsState()
    val news by Extensions.news.collectAsState()
    val popup by Extensions.popup.collectAsState()
    val removal by Extensions.removal.collectAsState()

    popup?.let { shown -> key(shown) { ExtensionPopupSheet(shown) } }
    question?.let { asked -> key(asked) { ExtensionQuestionSheet(asked) } }
    removal?.let { asked ->
        RemoveExtensionDialog(
            name = asked.extension.name,
            onRemove = { Extensions.answer(asked, true) },
            onDismiss = { Extensions.answer(asked, false) },
        )
    }
    news?.let { ExtensionNewsDialog(it, onManage) }
}

/** Asked wherever an extension is removed: what it saved does not come back. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RemoveExtensionDialog(name: String, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extension_remove_title, name)) },
        text = { Text(stringResource(R.string.extension_remove_message)) },
        confirmButton = {
            TextButton(onClick = onRemove, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.extension_remove_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
internal fun ExtensionIcon(icon: Bitmap?, size: Dp = 32.dp) {
    if (icon == null) {
        Icon(Icons.Outlined.Extension, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Image(
            bitmap = remember(icon) { icon.asImageBitmap() },
            contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(size / 5)),
        )
    }
}

// The page menu's Extensions page

@Composable
internal fun ExtensionButtons(onDismiss: () -> Unit) {
    val installed by Extensions.installed.collectAsState()
    val shown = installed.orEmpty().filter { it.isOn }
    if (shown.isEmpty()) return
    ZenListGroup {
        shown.forEach { extension -> ExtensionRow(extension, onDismiss) }
    }
}

/** An extension's button on the page in front. One without a button leads to its options. */
internal class ExtensionTap(private val extension: Extension, val button: WebExtension.Action?) {
    val isEnabled: Boolean get() = if (button != null) button.enabled != false else extension.optionsUrl != null

    fun perform() {
        if (button != null) button.click() else extension.optionsUrl?.let { Extensions.tabs?.openPage(it) }
    }
}

@Composable
internal fun rememberExtensionTap(extension: Extension): ExtensionTap {
    val version by Extensions.actionsVersion.collectAsState()
    val page = Extensions.tabs?.front()
    return remember(version, extension, page) { ExtensionTap(extension, Extensions.buttonOf(extension, page)) }
}

/** What the button says on its badge; null for nothing. */
internal fun ExtensionTap.badge(): (@Composable () -> Unit)? {
    val text = button?.badgeText?.takeIf { it.isNotBlank() } ?: return null
    return {
        Badge(
            containerColor = button.badgeBackgroundColor?.let(::Color) ?: MaterialTheme.colorScheme.primary,
            contentColor = button.badgeTextColor?.let(::Color) ?: MaterialTheme.colorScheme.onPrimary,
        ) { Text(text) }
    }
}

@Composable
private fun ExtensionRow(extension: Extension, onDismiss: () -> Unit) {
    val tap = rememberExtensionTap(extension)
    ZenListItem(
        headline = extension.name,
        // What the button says of itself, when that is more than the name.
        supportingText = tap.button?.title?.takeIf { it.isNotBlank() && it != extension.name },
        singleLine = true,
        enabled = tap.isEnabled,
        onClick = {
            onDismiss()
            tap.perform()
        },
        leadingContent = { ExtensionIcon(extension.icon) },
        trailingContent = tap.badge(),
    )
}

// A popup

@Composable
private fun ExtensionPopupSheet(popup: ExtensionPopup) {
    ZenSheet(onDismiss = { Extensions.closePopup(popup.id) }, skipPartiallyExpanded = true) {
        val lying = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        Column(Modifier.fillMaxWidth().fillMaxHeight(if (lying) 1f else POPUP_HEIGHT)) {
            ZenSheetTopBar(title = popup.name, onClose = { Extensions.closePopup(popup.id) })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val dark = LocalZenColors.current.isDark
                AndroidView(
                    factory = { context ->
                        PageView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            page.promptDelegate = PagePrompts(
                                view = this,
                                answersInline = { false },
                                confirmsItself = { false },
                                httpLogin = { _, _, cancel -> cancel() },
                                // A file is chosen on the extension's options page, in a tab.
                                chooseFiles = { _, _ -> false },
                            )
                            setDark(dark)
                            client = PopupClient(popup)
                            open()
                            onceOpen { popup.showIn(this) }
                        }
                    },
                    onRelease = {
                        Extensions.popupReleased(popup)
                        it.destroy()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Room for the popup, and enough of the page above it to see what it changes. Sideways there is none to spare. */
private const val POPUP_HEIGHT = 0.75f

private class PopupClient(private val popup: ExtensionPopup) : PageClient {
    private fun close() = Extensions.closePopup(popup.id)

    /** A website belongs in a tab, not in the popup. */
    override fun onNavigation(navigation: PageNavigation): Boolean {
        val scheme = Uri.parse(navigation.url).scheme?.lowercase()
        if (!navigation.isMainFrame || (scheme != "http" && scheme != "https")) return false
        close()
        Extensions.tabs?.openPage(navigation.url)
        return true
    }

    override fun onNewWindow(window: PendingWindow): Boolean {
        val tabs = Extensions.tabs ?: return false
        close()
        tabs.open(window, active = true)
        return true
    }

    override fun onCloseWindow() = close()
    override fun onCrashed(url: String?) = close()
}

// Questions

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExtensionQuestionSheet(question: ExtensionQuestion) {
    fun answer(yes: Boolean) = Extensions.answer(question, yes)
    ZenSheet(onDismiss = { answer(false) }, skipPartiallyExpanded = true) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExtensionIcon(question.icon, 56.dp)
                Text(
                    text = stringResource(
                        when (question.kind) {
                            ExtensionQuestion.Kind.ADD -> R.string.extension_add_title
                            ExtensionQuestion.Kind.RELOAD -> R.string.extension_reload_title
                            ExtensionQuestion.Kind.UPDATE -> R.string.extension_update_title
                            ExtensionQuestion.Kind.MORE_ACCESS -> R.string.extension_more_title
                        },
                        question.name,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                if (question.isLocal) {
                    Text(
                        text = question.replaces?.let {
                            stringResource(R.string.extension_local_replaces, question.version, it)
                        } ?: stringResource(R.string.extension_local_version, question.version),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                val lines = accessLines(question.sites, question.permissions, namesUnknown = true)
                if (lines.isNotEmpty()) {
                    QuestionSection(
                        stringResource(
                            when (question.kind) {
                                ExtensionQuestion.Kind.ADD, ExtensionQuestion.Kind.RELOAD -> R.string.extension_access_section
                                ExtensionQuestion.Kind.UPDATE -> R.string.extension_update_message
                                ExtensionQuestion.Kind.MORE_ACCESS -> R.string.extension_more_message
                            },
                        ),
                        lines,
                    )
                }
                if (question.data.isNotEmpty()) {
                    QuestionSection(stringResource(R.string.extension_data_section), question.data.map { dataText(it) })
                }
                if (question.restartsPrivateTabs) {
                    // Something is lost with this yes: not to be overlooked.
                    ZenListGroup {
                        ZenListItem(
                            headline = stringResource(R.string.extension_add_private_restart_title),
                            supportingText = stringResource(R.string.extension_add_private_restart),
                            leadingContent = {
                                Icon(
                                    Icons.Outlined.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                        )
                    }
                }
                if (question.isLocal) {
                    Text(
                        text = stringResource(
                            if (question.isUnsigned) R.string.extension_local_unsigned_trust else R.string.extension_local_trust,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                if (question.kind == ExtensionQuestion.Kind.ADD) {
                    Text(
                        text = stringResource(R.string.extension_add_private),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = { answer(false) }, shapes = ButtonDefaults.shapes()) {
                    Text(
                        stringResource(
                            when (question.kind) {
                                ExtensionQuestion.Kind.ADD, ExtensionQuestion.Kind.RELOAD -> R.string.common_cancel
                                ExtensionQuestion.Kind.UPDATE -> R.string.extension_update_later
                                ExtensionQuestion.Kind.MORE_ACCESS -> R.string.extension_more_deny
                            },
                        ),
                    )
                }
                Button(onClick = { answer(true) }, shapes = ButtonDefaults.shapes()) {
                    Text(
                        stringResource(
                            when (question.kind) {
                                ExtensionQuestion.Kind.ADD ->
                                    if (question.restartsPrivateTabs) {
                                        R.string.extension_add_confirm_restart
                                    } else {
                                        R.string.extension_add_confirm
                                    }
                                ExtensionQuestion.Kind.RELOAD -> R.string.extension_reload_confirm
                                ExtensionQuestion.Kind.UPDATE -> R.string.extension_update_confirm
                                ExtensionQuestion.Kind.MORE_ACCESS -> R.string.extension_more_confirm
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestionSection(title: String, lines: List<String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionLabel(title)
        ZenListGroup { lines.forEach { ZenListItem(headline = it) } }
    }
}

// News

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExtensionNewsDialog(news: ExtensionNews, onManage: (String) -> Unit) {
    val (title, text) = when (news) {
        is ExtensionNews.Added ->
            stringResource(R.string.extension_added_title, news.name) to stringResource(R.string.extension_added_message)
        is ExtensionNews.Failed ->
            (news.name?.let { stringResource(R.string.extension_failed_title_named, it) }
                ?: stringResource(R.string.extension_failed_title)) to stringResource(news.why.text)
    }
    AlertDialog(
        onDismissRequest = Extensions::newsSeen,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = Extensions::newsSeen,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.common_done))
            }
        },
        dismissButton = if (news is ExtensionNews.Added) {
            {
                TextButton(
                    onClick = {
                        Extensions.newsSeen()
                        onManage(news.id)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.extension_added_settings)) }
            }
        } else {
            null
        },
    )
}
