package de.kjell.zencompanion.ui.sheets

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.ui.browser.clearAllData
import de.kjell.zencompanion.ui.browser.clearRecentData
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
 * The history's bin: asks which period to clear, with a button for each. The
 * question is the confirmation, so the tap on a period clears it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClearDataButton() {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { asking = true }, shapes = IconButtonDefaults.shapes()) {
        Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.clear_data_title),
            tint = MaterialTheme.colorScheme.error,
        )
    }
    if (!asking) return
    AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.clear_data_question)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.clear_data_message), Modifier.padding(bottom = 8.dp))
                ClearPeriod.entries.forEach { period ->
                    FilledTonalButton(
                        onClick = {
                            asking = false
                            when (val since = period.since(ZonedDateTime.now())) {
                                null -> clearAllData(context)
                                else -> clearRecentData(context, since)
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(stringResource(period.label), style = MaterialTheme.typography.titleMedium) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { asking = false }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
