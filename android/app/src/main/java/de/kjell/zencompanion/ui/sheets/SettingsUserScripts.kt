package de.kjell.zencompanion.ui.sheets

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import de.kjell.zencompanion.R
import de.kjell.zencompanion.engine.InvalidUserScript
import de.kjell.zencompanion.engine.UserScript
import de.kjell.zencompanion.engine.UserScripts
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenSwitchListItem
import de.kjell.zencompanion.ui.theme.zenListItemColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The script being written. Not in the screen's saved state: a script may be
 * larger than what Android lets an app save there. So it survives a rotation,
 * but not the end of the app.
 */
internal object UserScriptDraft {
    var script by mutableStateOf<UserScript?>(null)
        private set
    var isSaved by mutableStateOf(false)
        private set

    var cursor = 0
    var scroll = 0

    fun begin(script: UserScript, isSaved: Boolean) {
        cursor = 0
        scroll = 0
        this.script = script
        this.isSaved = isSaved
    }

    fun change(script: UserScript) {
        this.script = script
    }
}

private fun titleOf(script: UserScript): String = runCatching { script.scope().title }.getOrDefault(script.name)

/** Every script, and the ways to more of them. */
@Composable
internal fun SettingsUserScriptsBody(onEdit: () -> Unit) {
    val context = LocalContext.current
    val scripts by UserScripts.scripts.collectAsState()
    val unreadable by UserScripts.unreadable.collectAsState()
    val problem = rememberProblem()
    LaunchedEffect(Unit) { UserScripts.load(context) }

    if (unreadable) {
        ZenListGroup { ZenListItem(headline = stringResource(R.string.userscripts_unreadable)) }
        return
    }

    if (scripts.isNotEmpty()) {
        ZenListGroup {
            scripts.forEach { script ->
                val title = remember(script) { titleOf(script) }
                ZenListItem(
                    headline = title,
                    singleLineHeadline = true,
                    supportingText = stringResource(R.string.userscript_edit),
                    onClick = {
                        UserScriptDraft.begin(script, isSaved = true)
                        onEdit()
                    },
                    trailingContent = {
                        Switch(
                            checked = script.enabled,
                            onCheckedChange = { on -> problem.unless { UserScripts.turn(context, script.id, on) } },
                            modifier = Modifier.semantics { contentDescription = title },
                            thumbContent = if (script.enabled) {
                                {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.height(SwitchDefaults.IconSize),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    },
                )
            }
        }
    }

    // Any type: file apps name scripts very differently, and some not at all.
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) {
            problem.unless {
                UserScriptDraft.begin(UserScript(source = UserScripts.read(context, file)), isSaved = false)
                onEdit()
            }
        }
    }
    ZenListGroup {
        ZenListItem(
            headline = stringResource(R.string.userscripts_write),
            onClick = {
                UserScriptDraft.begin(UserScript(), isSaved = false)
                onEdit()
            },
            leadingContent = { Icon(Icons.Outlined.Add, contentDescription = null) },
        )
        ZenListItem(
            headline = stringResource(R.string.userscripts_import),
            onClick = { chooser.launch(arrayOf("*/*")) },
            leadingContent = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
        )
    }
    SettingsNote(stringResource(R.string.userscripts_about))
}

/** Writing or changing one script. */
@Composable
internal fun SettingsUserScriptBody(onReview: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val problem = rememberProblem()
    val script = UserScriptDraft.script
    // The app ended meanwhile: the draft went with it.
    LaunchedEffect(script == null) { if (script == null) onGone() }
    if (script == null) return
    val asksForSite = remember(script.source, script.site) {
        script.site.isNotEmpty() || !script.hasHeader || runCatching { script.scope() }.isFailure
    }
    var asksToRemove by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = script.name,
        onValueChange = { UserScriptDraft.change(script.copy(name = it)) },
        label = { Text(stringResource(R.string.userscript_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (asksForSite) {
        OutlinedTextField(
            value = script.site,
            onValueChange = { UserScriptDraft.change(script.copy(site = it)) },
            label = { Text(stringResource(R.string.userscript_site)) },
            supportingText = { Text(stringResource(R.string.userscript_site_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    SettingsSection(stringResource(R.string.userscript_source)) {
        SourceField(
            source = script.source,
            onChange = { UserScriptDraft.script?.let { now -> UserScriptDraft.change(now.copy(source = it)) } },
        )
    }

    Button(
        onClick = {
            problem.unless {
                UserScripts.check(context, script)
                if (UserScriptDraft.script == script) onReview()
            }
        },
        enabled = !problem.busy,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (problem.busy) CircularProgressIndicator(Modifier.height(20.dp))
        else Text(stringResource(R.string.userscript_review))
    }

    if (UserScriptDraft.isSaved) {
        ZenListGroup {
            ZenListItem(
                headline = stringResource(R.string.userscript_remove),
                onClick = { asksToRemove = true },
                leadingContent = {
                    Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                colors = zenListItemColors(headlineColor = MaterialTheme.colorScheme.error),
            )
        }
    }
    if (asksToRemove) {
        AlertDialog(
            onDismissRequest = { asksToRemove = false },
            title = { Text(stringResource(R.string.userscript_remove_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asksToRemove = false
                        problem.unless {
                            UserScripts.remove(context, script.id)
                            onGone()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.userscript_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { asksToRemove = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** Where the script will run, before it is saved. */
@Composable
internal fun SettingsUserScriptReviewBody(onSaved: () -> Unit) {
    val context = LocalContext.current
    val problem = rememberProblem()
    val script = UserScriptDraft.script
    val scope = remember(script) { runCatching { script?.scope() }.getOrNull() }
    LaunchedEffect(scope == null) { if (scope == null) onSaved() }
    if (script == null || scope == null) return

    Text(scope.title, style = MaterialTheme.typography.titleLarge)
    SettingsSection(stringResource(R.string.userscript_access_section)) {
        scope.matches.forEach { ZenListItem(headline = it) }
    }
    if (scope.exclusions.isNotEmpty()) {
        SettingsSection(stringResource(R.string.userscript_except_section)) {
            scope.exclusions.forEach { ZenListItem(headline = it) }
        }
    }
    Text(stringResource(R.string.userscript_trust), style = MaterialTheme.typography.bodyLarge)
    ZenListGroup {
        ZenSwitchListItem(
            headline = stringResource(R.string.userscript_enable),
            checked = script.enabled,
            onCheckedChange = { UserScriptDraft.change(script.copy(enabled = it)) },
        )
    }
    Button(
        onClick = {
            problem.unless {
                UserScripts.save(context, script)
                onSaved()
            }
        },
        enabled = !problem.busy,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (problem.busy) CircularProgressIndicator(Modifier.height(20.dp))
        else Text(stringResource(R.string.userscript_save))
    }
}

/** Runs what may refuse a script, one at a time, and says why it did. */
private class Problem(private val scope: CoroutineScope) {
    var reason by mutableStateOf<InvalidUserScript?>(null)
    var busy by mutableStateOf(false)
        private set

    fun unless(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                work()
            } catch (refused: InvalidUserScript) {
                reason = refused
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun rememberProblem(): Problem {
    val scope = rememberCoroutineScope()
    val problem = remember { Problem(scope) }
    problem.reason?.let { reason ->
        AlertDialog(
            onDismissRequest = { problem.reason = null },
            title = { Text(stringResource(R.string.userscripts_title)) },
            text = { Text(stringResource(reason.text, *reason.values)) },
            confirmButton = {
                TextButton(onClick = { problem.reason = null }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }
    return problem
}

/**
 * The system's own field: Compose's lays its whole text out on every key, which
 * a long script makes slow. No suggestions: they change valid JavaScript.
 */
@Composable
private fun SourceField(source: String, onChange: (String) -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val label = stringResource(R.string.userscript_source)
    AndroidView(
        factory = { context ->
            ScriptEditText(context).apply {
                setText(source)
                setSelection(UserScriptDraft.cursor.coerceIn(0, source.length))
                val offset = UserScriptDraft.scroll
                post { scrollTo(0, offset) }
                doAfterTextChanged { onChange(it.toString()) }
            }
        },
        onReset = null,
        onRelease = { field ->
            UserScriptDraft.cursor = field.selectionStart
            UserScriptDraft.scroll = field.scrollY
        },
        update = { field ->
            field.contentDescription = label
            field.setTextColor(color)
            if (field.text.toString() != source) field.setText(source)
        },
        modifier = Modifier.fillMaxWidth().height(280.dp),
    )
}

private class ScriptEditText(context: Context) : EditText(context) {
    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        typeface = Typeface.MONOSPACE
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        // A long script is more than a saved state may hold; the draft keeps it.
        isSaveEnabled = false
        val inset = (16 * resources.displayMetrics.density).toInt()
        setPadding(inset, inset, inset, inset)
    }

    /** The code without the colours and links it had where it was copied. */
    override fun onTextContextMenuItem(id: Int): Boolean =
        super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)

    /** While there is more text than fits, a finger on it scrolls the text and not the page around it. */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && (canScrollVertically(1) || canScrollVertically(-1))) {
            parent.requestDisallowInterceptTouchEvent(true)
        }
        return super.onTouchEvent(event)
    }
}
