package de.kjell.zencompanion.ui.sheets

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.ui.browser.clearRecentData

private const val HOUR_MS = 60L * 60 * 1_000

/** How far back [ClearRecentDataDialog] goes. */
private enum class RecentPeriod(@StringRes val label: Int, val hours: Int) {
    HOUR(R.string.clear_recent_hour, 1),
    HALF_DAY(R.string.clear_recent_12_hours, 12),
    DAY(R.string.clear_recent_24_hours, 24),
    TWO_DAYS(R.string.clear_recent_2_days, 48),
    WEEK(R.string.clear_recent_7_days, 7 * 24),
}

/** Takes back the last hour, or up to the last week, and leaves older sign-ins alone. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClearRecentDataDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var period by rememberSaveable { mutableStateOf(RecentPeriod.HOUR) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.clear_recent_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.clear_recent_message))
                Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                    RecentPeriod.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = option == period,
                                    role = Role.RadioButton,
                                    onClick = { period = option },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == period, onClick = null)
                            Text(stringResource(option.label), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onClose()
                    clearRecentData(context, System.currentTimeMillis() - period.hours * HOUR_MS)
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.clear_recent_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
