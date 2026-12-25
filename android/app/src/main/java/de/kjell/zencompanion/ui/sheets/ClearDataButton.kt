package de.kjell.zencompanion.ui.sheets

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.kjell.zencompanion.R
import de.kjell.zencompanion.ui.browser.clearAllData
import de.kjell.zencompanion.ui.browser.clearRecentData
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import java.time.LocalDate
import java.time.ZonedDateTime

/** How far back [ClearDataButton] goes. */
internal enum class ClearPeriod(@StringRes val label: Int) {
    HOUR(R.string.clear_data_hour),
    TODAY(R.string.clear_data_today),
    YESTERDAY(R.string.clear_data_yesterday),
    WEEK(R.string.clear_data_7_days),
    ALL(R.string.clear_data_all),
    ;

    /** Where the period starts, in epoch milliseconds; null for [ALL]. Days start at the reader's midnight. */
    fun since(now: ZonedDateTime): Long? {
        fun midnight(day: LocalDate) = day.atStartOfDay(now.zone)
        return when (this) {
            HOUR -> now.minusHours(1)
            TODAY -> midnight(now.toLocalDate())
            YESTERDAY -> midnight(now.toLocalDate().minusDays(1))
            WEEK -> now.minusDays(7)
            ALL -> null
        }?.toInstant()?.toEpochMilli()
    }
}

/**
 * The history's bin: a menu of periods, each cleared by the tap on it. Older
 * sign-ins survive every period but the last, so only that one asks first.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClearDataButton() {
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    var confirmsAll by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { choosing = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.clear_data_title),
                tint = MaterialTheme.colorScheme.error,
            )
        }
        ZenMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            ZenMenuGroup(index = 0, count = 1) {
                val periods = ClearPeriod.entries
                periods.forEachIndexed { index, period ->
                    ZenMenuItem(
                        text = { Text(stringResource(period.label)) },
                        onClick = {
                            choosing = false
                            when (val since = period.since(ZonedDateTime.now())) {
                                null -> confirmsAll = true
                                else -> clearRecentData(context, since)
                            }
                        },
                        index = index,
                        count = periods.size,
                    )
                }
            }
        }
    }
    if (confirmsAll) {
        AlertDialog(
            onDismissRequest = { confirmsAll = false },
            title = { Text(stringResource(R.string.clear_data_all_title)) },
            text = { Text(stringResource(R.string.clear_data_all_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmsAll = false
                        clearAllData(context)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.clear_data_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmsAll = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
