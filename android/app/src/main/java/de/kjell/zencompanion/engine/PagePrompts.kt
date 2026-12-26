package de.kjell.zencompanion.engine

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.text.format.DateFormat
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import de.kjell.zencompanion.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.IsoFields
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/**
 * What a page asks through the engine, in the phone's own dialogs: messages,
 * lists, dates, colours and files. The engine only says what is wanted.
 */
class PagePrompts(
    private val view: PageView,
    /**
     * Answers a page's own messages without showing them: an alert is
     * acknowledged, a question is a no, and leaving is allowed.
     */
    private val answersInline: () -> Boolean,
    /** The page asks about a choice the app made for the reader: the answer is yes. */
    private val confirmsItself: () -> Boolean,
    private val httpLogin: (host: String, proceed: (String, String) -> Unit, cancel: () -> Unit) -> Unit,
    /** Opens the phone's file screen; false when it cannot. */
    private val chooseFiles: (intent: Intent, done: (List<Uri>) -> Unit) -> Boolean,
) : PromptDelegate {
    /** Light on a light page, dark on a dark one: the app's own theme is a dark one in both modes. */
    private val context: Context
        get() = ContextThemeWrapper(
            view.context,
            if (view.isDark) {
                android.R.style.Theme_DeviceDefault_NoActionBar
            } else {
                android.R.style.Theme_DeviceDefault_Light_NoActionBar
            },
        )

    /** The page went away or answers itself: a dialog still open goes with it. */
    private fun show(
        prompt: BasePrompt,
        result: GeckoResult<PromptResponse>,
        dialog: AlertDialog,
    ): GeckoResult<PromptResponse> {
        dialog.setOnDismissListener { if (!prompt.isComplete) result.complete(prompt.dismiss()) }
        prompt.delegate = object : PromptDelegate.PromptInstanceDelegate {
            override fun onPromptDismiss(prompt: BasePrompt) = dialog.dismiss()
        }
        // No window to stand on: the page hears that nobody answered.
        if (runCatching { dialog.show() }.isFailure) result.complete(prompt.dismiss())
        return result
    }

    private fun answer(prompt: BasePrompt, result: GeckoResult<PromptResponse>, response: () -> PromptResponse) {
        if (!prompt.isComplete) result.complete(response())
    }

    private fun builder(): AlertDialog.Builder = AlertDialog.Builder(context)

    /** "example.com says", so a page cannot pass its words off as the app's. */
    private fun says(): String {
        val host = view.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
        return if (host.isNullOrEmpty()) {
            context.getString(R.string.page_dialog_this_page_says)
        } else {
            context.getString(R.string.page_dialog_says, host)
        }
    }

    // Messages

    override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt): GeckoResult<PromptResponse> {
        if (answersInline()) return GeckoResult.fromValue(prompt.dismiss())
        return show(
            prompt,
            GeckoResult(),
            builder().setTitle(says()).setMessage(prompt.message)
                .setPositiveButton(android.R.string.ok, null).create(),
        )
    }

    override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt): GeckoResult<PromptResponse> {
        val no = PromptDelegate.ButtonPrompt.Type.NEGATIVE
        val yes = PromptDelegate.ButtonPrompt.Type.POSITIVE
        if (confirmsItself()) return GeckoResult.fromValue(prompt.confirm(yes))
        if (answersInline()) return GeckoResult.fromValue(prompt.confirm(no))
        val result = GeckoResult<PromptResponse>()
        return show(
            prompt,
            result,
            builder().setTitle(says()).setMessage(prompt.message)
                .setPositiveButton(android.R.string.ok) { _, _ -> answer(prompt, result) { prompt.confirm(yes) } }
                .setNegativeButton(android.R.string.cancel) { _, _ -> answer(prompt, result) { prompt.confirm(no) } }
                .create(),
        )
    }

    override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt): GeckoResult<PromptResponse> {
        if (answersInline()) return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val field = EditText(context).apply {
            setText(prompt.defaultValue)
            selectAll()
            inputType = InputType.TYPE_CLASS_TEXT
        }
        return show(
            prompt,
            result,
            builder().setTitle(says()).setMessage(prompt.message).setView(padded(field))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    answer(prompt, result) { prompt.confirm(field.text.toString()) }
                }
                .setNegativeButton(android.R.string.cancel, null).create(),
        )
    }

    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.BeforeUnloadPrompt,
    ): GeckoResult<PromptResponse> {
        if (answersInline()) return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        return allowOrDeny(
            prompt,
            title = context.getString(R.string.page_dialog_leave_title),
            message = context.getString(R.string.page_dialog_leave_message),
            yes = context.getString(R.string.page_dialog_leave),
            no = context.getString(R.string.page_dialog_stay),
            confirm = prompt::confirm,
        )
    }

    override fun onRepostConfirmPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.RepostConfirmPrompt,
    ): GeckoResult<PromptResponse> {
        // A preview never sends anything twice on its own.
        if (answersInline()) return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
        return allowOrDeny(
            prompt,
            title = context.getString(R.string.page_dialog_resend_title),
            message = context.getString(R.string.page_dialog_resend_message),
            yes = context.getString(R.string.page_dialog_resend),
            no = context.getString(android.R.string.cancel),
            confirm = prompt::confirm,
        )
    }

    override fun onFolderUploadPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.FolderUploadPrompt,
    ): GeckoResult<PromptResponse> = allowOrDeny(
        prompt,
        title = says(),
        message = context.getString(R.string.page_dialog_folder_message, prompt.directoryName.orEmpty()),
        yes = context.getString(R.string.page_dialog_folder_upload),
        no = context.getString(android.R.string.cancel),
        confirm = prompt::confirm,
    )

    private fun allowOrDeny(
        prompt: BasePrompt,
        title: String,
        message: String,
        yes: String,
        no: String,
        confirm: (AllowOrDeny) -> PromptResponse,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        return show(
            prompt,
            result,
            builder().setTitle(title).setMessage(message)
                .setPositiveButton(yes) { _, _ -> answer(prompt, result) { confirm(AllowOrDeny.ALLOW) } }
                .setNegativeButton(no) { _, _ -> answer(prompt, result) { confirm(AllowOrDeny.DENY) } }
                // Away from the dialog is no yes.
                .setOnCancelListener { answer(prompt, result) { confirm(AllowOrDeny.DENY) } }
                .create(),
        )
    }

    /** The app decides about windows itself (see `PopupBlocking`), so none waits for a second yes. */
    override fun onPopupPrompt(session: GeckoSession, prompt: PromptDelegate.PopupPrompt): GeckoResult<PromptResponse> =
        GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))

    override fun onRedirectPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.RedirectPrompt,
    ): GeckoResult<PromptResponse> = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))

    override fun onAuthPrompt(session: GeckoSession, prompt: PromptDelegate.AuthPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val host = prompt.authOptions.uri?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            ?: view.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
        httpLogin(
            host.orEmpty(),
            { user, password -> answer(prompt, result) { prompt.confirm(user, password) } },
            { answer(prompt, result) { prompt.dismiss() } },
        )
        return result
    }

    override fun onSharePrompt(session: GeckoSession, prompt: PromptDelegate.SharePrompt): GeckoResult<PromptResponse> {
        val text = listOfNotNull(prompt.text, prompt.uri).filter { it.isNotEmpty() }.joinToString("\n")
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        prompt.title?.takeIf { it.isNotEmpty() }?.let { intent.putExtra(Intent.EXTRA_SUBJECT, it) }
        val shared = runCatching { context.startActivity(Intent.createChooser(intent, null)) }.isSuccess
        return GeckoResult.fromValue(
            prompt.confirm(
                if (shared) PromptDelegate.SharePrompt.Result.SUCCESS else PromptDelegate.SharePrompt.Result.FAILURE,
            ),
        )
    }

    // Lists

    override fun onChoicePrompt(session: GeckoSession, prompt: ChoicePrompt): GeckoResult<PromptResponse> {
        val rows = flatten(prompt.choices)
        val result = GeckoResult<PromptResponse>()
        val several = prompt.type == ChoicePrompt.Type.MULTIPLE
        val chosen = rows.map { it.choice.selected && !it.isGroup }.toBooleanArray()
        val adapter = ChoiceRows(context, rows, several, prompt.type == ChoicePrompt.Type.SINGLE, chosen)
        val dialog = builder()
            .apply { prompt.title?.takeIf { it.isNotEmpty() }?.let(::setTitle) }
            .setAdapter(adapter, null)
            .apply {
                if (several) {
                    setPositiveButton(android.R.string.ok) { _, _ ->
                        answer(prompt, result) {
                            prompt.confirm(rows.filterIndexed { i, _ -> chosen[i] }.map { it.choice.id }.toTypedArray())
                        }
                    }
                    setNegativeButton(android.R.string.cancel, null)
                }
            }
            .create()
        dialog.listView.setOnItemClickListener { _, _, position, _ ->
            if (several) {
                chosen[position] = !chosen[position]
                adapter.notifyDataSetChanged()
            } else {
                answer(prompt, result) { prompt.confirm(rows[position].choice.id) }
                dialog.dismiss()
            }
        }
        dialog.listView.divider = null
        val answered = show(prompt, result, dialog)
        chosen.indexOfFirst { it }.takeIf { it > 0 }?.let { dialog.listView.setSelection((it - 2).coerceAtLeast(0)) }
        return answered
    }

    private fun flatten(choices: Array<ChoicePrompt.Choice>, depth: Int = 0): List<ChoiceRow> =
        choices.filterNot { it.separator }.flatMap { choice ->
            val inside = choice.items
            if (inside == null) {
                listOf(ChoiceRow(choice, depth, isGroup = false))
            } else {
                listOf(ChoiceRow(choice, depth, isGroup = true)) + flatten(inside, depth + 1)
            }
        }

    // Dates

    override fun onDateTimePrompt(session: GeckoSession, prompt: DateTimePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val value = prompt.defaultValue.orEmpty()
        when (prompt.type) {
            DateTimePrompt.Type.TIME -> pickTime(prompt, result, parse { LocalTime.parse(value) } ?: LocalTime.now()) {
                "%02d:%02d".format(it.hour, it.minute)
            }
            DateTimePrompt.Type.DATETIME_LOCAL -> {
                val start = parse { LocalDateTime.parse(value) } ?: LocalDateTime.now()
                pickDate(prompt, result, start.toLocalDate(), ends = false) { date ->
                    pickTime(prompt, result, start.toLocalTime()) { "%sT%02d:%02d".format(date, it.hour, it.minute) }
                }
            }
            DateTimePrompt.Type.MONTH ->
                pickDate(prompt, result, (parse { YearMonth.parse(value) } ?: YearMonth.now()).atDay(1)) {
                    finish(prompt, result, YearMonth.from(it).toString())
                }
            DateTimePrompt.Type.WEEK -> pickDate(prompt, result, weekStart(value) ?: LocalDate.now()) {
                finish(
                    prompt,
                    result,
                    "%04d-W%02d".format(it.get(IsoFields.WEEK_BASED_YEAR), it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)),
                )
            }
            else -> pickDate(prompt, result, parse { LocalDate.parse(value) } ?: LocalDate.now()) {
                finish(prompt, result, it.toString())
            }
        }
        return result
    }

    private fun <T> parse(read: () -> T): T? = runCatching(read).getOrNull()

    private fun weekStart(value: String): LocalDate? = parse {
        val (year, week) = value.split("-W").map(String::toInt)
        LocalDate.of(year, 1, 4)
            .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong())
            .with(java.time.DayOfWeek.MONDAY)
    }

    /** The first day a page's limit names, whichever of the forms it is in. */
    private fun limit(value: String?): LocalDate? {
        value ?: return null
        return parse { LocalDate.parse(value.take(10)) } ?: parse { YearMonth.parse(value).atDay(1) } ?: weekStart(value)
    }

    private fun finish(prompt: DateTimePrompt, result: GeckoResult<PromptResponse>, value: String) =
        answer(prompt, result) { prompt.confirm(value) }

    private fun pickDate(
        prompt: DateTimePrompt,
        result: GeckoResult<PromptResponse>,
        start: LocalDate,
        /** False: another dialog follows, so this one's end is no answer yet. */
        ends: Boolean = true,
        chosen: (LocalDate) -> Unit,
    ) {
        var picked = false
        val dialog = DatePickerDialog(
            context,
            { _, year, month, day ->
                picked = true
                chosen(LocalDate.of(year, month + 1, day))
            },
            start.year,
            start.monthValue - 1,
            start.dayOfMonth,
        )
        fun millis(date: LocalDate) = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        limit(prompt.minValue)?.let { dialog.datePicker.minDate = millis(it) }
        limit(prompt.maxValue)?.let { max ->
            val last = if (prompt.type == DateTimePrompt.Type.MONTH) YearMonth.from(max).atEndOfMonth() else max
            dialog.datePicker.maxDate = millis(last)
        }
        withClear(prompt, result, dialog)
        show(prompt, result, dialog)
        if (!ends) dialog.setOnDismissListener { if (!picked && !prompt.isComplete) result.complete(prompt.dismiss()) }
    }

    private fun pickTime(
        prompt: DateTimePrompt,
        result: GeckoResult<PromptResponse>,
        start: LocalTime,
        value: (LocalTime) -> String,
    ) {
        val dialog = TimePickerDialog(
            context,
            { _, hour, minute -> finish(prompt, result, value(LocalTime.of(hour, minute))) },
            start.hour,
            start.minute,
            DateFormat.is24HourFormat(context),
        )
        withClear(prompt, result, dialog)
        show(prompt, result, dialog)
    }

    /** A field can be emptied again, which only the dialog can offer. */
    private fun withClear(prompt: DateTimePrompt, result: GeckoResult<PromptResponse>, dialog: AlertDialog) =
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL, context.getString(R.string.page_dialog_clear)) { _, _ ->
            finish(prompt, result, "")
        }

    // Colours

    override fun onColorPrompt(session: GeckoSession, prompt: PromptDelegate.ColorPrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val picker = ColorPicker(
            context,
            runCatching { Color.parseColor(prompt.defaultValue) }.getOrDefault(Color.BLACK),
            prompt.predefinedValues?.mapNotNull { runCatching { Color.parseColor(it) }.getOrNull() }.orEmpty(),
        )
        return show(
            prompt,
            result,
            builder().setTitle(R.string.page_dialog_color).setView(picker)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    answer(prompt, result) { prompt.confirm("#%06x".format(picker.color and 0xFFFFFF)) }
                }
                .setNegativeButton(android.R.string.cancel, null).create(),
        )
    }

    // Files

    override fun onFilePrompt(session: GeckoSession, prompt: FilePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val isFolder = prompt.type == FilePrompt.Type.FOLDER
        val opened = chooseFiles(fileIntent(prompt.type, prompt.mimeTypes)) { chosen ->
            fun hand(files: List<Uri>) = answer(prompt, result) {
                when {
                    files.isEmpty() -> prompt.dismiss()
                    prompt.type == FilePrompt.Type.MULTIPLE -> prompt.confirm(context, files.toTypedArray())
                    else -> prompt.confirm(context, files.first())
                }
            }
            if (isFolder || chosen.isEmpty()) hand(chosen) else ChosenFiles.open(view.context, chosen, ::hand)
        }
        if (!opened) result.complete(prompt.dismiss())
        return result
    }

    private fun padded(field: View): View = FrameLayout(context).apply {
        val side = (20 * resources.displayMetrics.density).toInt()
        setPadding(side, 0, side, 0)
        addView(field, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}

/** The phone's own file screen for what a page's field accepts. */
internal fun fileIntent(type: Int, accepts: Array<String>?): Intent {
    if (type == FilePrompt.Type.FOLDER) return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    val types = acceptedTypes(accepts.orEmpty().toList(), MimeTypeMap.getSingleton()::getMimeTypeFromExtension)
    return Intent(Intent.ACTION_GET_CONTENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType(types.singleOrNull() ?: "*/*")
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, type == FilePrompt.Type.MULTIPLE)
        .apply { if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray()) }
}

/**
 * The kinds of file a field takes, from kinds and from endings such as ".pdf".
 * Nothing when one of them is unknown to the phone: every file can be chosen then.
 */
internal fun acceptedTypes(accepts: List<String>, typeOf: (ending: String) -> String?): List<String> {
    val types = accepts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        .map { if ('/' in it) it else typeOf(it.removePrefix(".")) }
    return if (null in types) emptyList() else types.filterNotNull().distinct()
}

/** The files the reader chose on the phone's file screen. */
internal fun chosenFiles(data: Intent?): List<Uri> {
    val several: ClipData? = data?.clipData
    if (several != null) return (0 until several.itemCount).mapNotNull { several.getItemAt(it).uri }
    return listOfNotNull(data?.data)
}

private class ChoiceRow(val choice: ChoicePrompt.Choice, val depth: Int, val isGroup: Boolean)

/** A select field's rows: groups stand as headings, what is chosen carries its mark. */
private class ChoiceRows(
    private val context: Context,
    private val rows: List<ChoiceRow>,
    several: Boolean,
    single: Boolean,
    private val chosen: BooleanArray,
) : android.widget.BaseAdapter() {
    private val layout = when {
        several -> android.R.layout.simple_list_item_multiple_choice
        single -> android.R.layout.simple_list_item_single_choice
        else -> android.R.layout.simple_list_item_1
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 2
    override fun getItemViewType(position: Int) = if (rows[position].isGroup) 1 else 0
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = !rows[position].isGroup && !rows[position].choice.disabled

    override fun getView(position: Int, old: View?, parent: ViewGroup): View {
        val row = rows[position]
        val view = old ?: android.view.LayoutInflater.from(context)
            .inflate(if (row.isGroup) android.R.layout.preference_category else layout, parent, false)
        val text = view.findViewById<TextView>(if (row.isGroup) android.R.id.title else android.R.id.text1)
        text.text = row.choice.label
        text.isEnabled = !row.choice.disabled
        val side = (24 * context.resources.displayMetrics.density).toInt()
        text.setPaddingRelative(side + row.depth * side / 2, text.paddingTop, side, text.paddingBottom)
        (text as? android.widget.CheckedTextView)?.isChecked = chosen[position]
        return view
    }
}

/** A few colours to tap, and one to mix from hue, saturation and brightness. */
private class ColorPicker(context: Context, start: Int, offered: List<Int>) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val hsv = FloatArray(3).also { Color.colorToHSV(start, it) }
    var color: Int = start or (0xFF shl 24)
        private set
    private val sample = View(context)
    private val bars = listOf(360, 100, 100).mapIndexed { index, top ->
        SeekBar(context).apply {
            max = top
            contentDescription = context.getString(NAMES[index])
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, byReader: Boolean) {
                    if (!byReader) return
                    hsv[index] = if (index == 0) value.toFloat() else value / 100f
                    color = Color.HSVToColor(hsv)
                    paint()
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
    }

    init {
        orientation = VERTICAL
        val side = (24 * density).toInt()
        setPadding(side, side / 2, side, 0)
        val grid = GridLayout(context).apply { columnCount = 6 }
        (offered.ifEmpty { COLOURS }).take(24).forEach { one ->
            grid.addView(
                View(context).apply {
                    background = plate(one)
                    contentDescription = "#%06x".format(one and 0xFFFFFF)
                    setOnClickListener { choose(one) }
                },
                GridLayout.LayoutParams().apply {
                    width = (36 * density).toInt()
                    height = width
                    val gap = (4 * density).toInt()
                    setMargins(gap, gap, gap, gap)
                },
            )
        }
        addView(grid)
        addView(sample, LayoutParams(LayoutParams.MATCH_PARENT, (32 * density).toInt()).apply {
            topMargin = (12 * density).toInt()
            bottomMargin = topMargin
        })
        bars.forEach { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, (40 * density).toInt())) }
        choose(color)
    }

    private fun choose(one: Int) {
        color = one or (0xFF shl 24)
        Color.colorToHSV(color, hsv)
        bars[0].progress = hsv[0].toInt()
        bars[1].progress = (hsv[1] * 100).toInt()
        bars[2].progress = (hsv[2] * 100).toInt()
        paint()
    }

    private fun paint() {
        sample.background = plate(color)
    }

    private fun plate(one: Int) = GradientDrawable().apply {
        setColor(one or (0xFF shl 24))
        cornerRadius = 8 * density
        setStroke(density.toInt().coerceAtLeast(1), 0x40808080)
    }

    private companion object {
        val NAMES = listOf(R.string.page_dialog_hue, R.string.page_dialog_saturation, R.string.page_dialog_brightness)
        val COLOURS = listOf(
            0xE53935, 0xFB8C00, 0xFDD835, 0x43A047, 0x1E88E5, 0x8E24AA,
            0xD81B60, 0x6D4C41, 0x00897B, 0x000000, 0x757575, 0xFFFFFF,
        )
    }
}
