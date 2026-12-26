package de.kjell.zencompanion.ui.desktopsync

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.ui.DesktopSyncText
import de.kjell.zencompanion.ui.theme.LocalZenColors

/**
 * The way into Desktop Sync, one capsule in two parts: the browser almost
 * everyone uses is one tap, the others are in the menu attached to it.
 *
 * Port of `ConnectBrowserButton.swift`.
 */
@Composable
internal fun ConnectBrowserButton(
    onConnect: (DesktopBrowser) -> Unit,
    modifier: Modifier = Modifier,
    /** The onboarding's main button, over the full width; otherwise the pill in the spaces. */
    full: Boolean = false,
) {
    val zen = LocalZenColors.current
    val height = if (full) 56.dp else 48.dp
    var open by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .then(if (full) Modifier.fillMaxWidth() else Modifier)
            .height(IntrinsicSize.Min)
            .heightIn(min = height)
            .clip(CircleShape)
            .background(zen.accent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .then(if (full) Modifier.weight(1f) else Modifier)
                .fillMaxHeight()
                .clickable(role = Role.Button) { onConnect(DesktopBrowser.suggested) }
                // Less at the front: the logo brings a margin of its own.
                .padding(start = if (full) 12.dp else 15.dp, end = if (full) 15.dp else 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            Image(
                painter = painterResource(DesktopBrowser.suggested.logo),
                contentDescription = null,
                modifier = Modifier.size(if (full) 28.dp else 22.dp),
            )
            Text(
                text = stringResource(R.string.desktop_sync_connect, DesktopBrowser.suggested.displayName),
                color = zen.paper,
                fontSize = if (full) 17.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
        Box(Modifier.width(1.dp).height(if (full) 30.dp else 22.dp).background(zen.paper.copy(alpha = 0.35f)))
        Box(Modifier.fillMaxHeight()) {
            val others = stringResource(R.string.desktop_sync_other_title)
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (open) zen.paper.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable(role = Role.DropdownList) { open = true }
                    .semantics { contentDescription = others }
                    .padding(start = if (full) 20.dp else 12.dp, end = if (full) 20.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.desktop_sync_other),
                    color = zen.paper,
                    fontSize = if (full) 16.sp else 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = zen.paper,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                offset = DpOffset(0.dp, 6.dp),
                shape = RoundedCornerShape(20.dp),
                // In the dark it opens on a page of the menu's own tone: a step lighter.
                containerColor = MaterialTheme.colorScheme.run {
                    if (zen.isDark) surfaceContainerHighest else surfaceContainer
                },
            ) {
                Text(
                    text = others,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                DesktopBrowser.others.forEach { browser ->
                    DropdownMenuItem(
                        text = {
                            Column(Modifier.padding(vertical = 8.dp)) {
                                Text(browser.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(DesktopSyncText.howToConnect(browser)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Image(painterResource(browser.logo), contentDescription = null, modifier = Modifier.size(32.dp))
                        },
                        onClick = {
                            open = false
                            onConnect(browser)
                        },
                    )
                }
            }
        }
    }
}
