package de.kjell.zencompanion.ui.sheets

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.kjell.zencompanion.R
import de.kjell.zencompanion.engine.ExtensionPermissions
import de.kjell.zencompanion.engine.SiteAccess

/** Everything an extension may do, one line each, the websites first. */
@Composable
internal fun accessLines(sites: Collection<String>, permissions: Collection<String>, namesUnknown: Boolean): List<String> =
    siteLines(SiteAccess.of(sites)) + permissions.mapNotNull { permissionText(it, namesUnknown) }

@Composable
private fun siteLines(access: SiteAccess): List<String> =
    // Every website includes the ones named beside it.
    if (access.everySite) listOf(stringResource(R.string.extension_sites_all)) else access.sites.map { siteLine(it) }

@Composable
internal fun siteLine(site: SiteAccess.Site): String = stringResource(
    if (site.withSubdomains) R.string.extension_sites_one_and_sub else R.string.extension_sites_one,
    site.host,
)

/** One the app has no words for is named as it is when the reader has to decide on it. */
@Composable
internal fun permissionText(permission: String, namesUnknown: Boolean): String? =
    ExtensionPermissions.textOf(permission)?.let { stringResource(it) }
        ?: if (namesUnknown) stringResource(R.string.extension_permission_unknown, permission) else null

@Composable
internal fun dataText(kind: String): String = ExtensionPermissions.dataTextOf(kind)?.let { stringResource(it) } ?: kind
