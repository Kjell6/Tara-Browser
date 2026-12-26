package de.kjell.zencompanion.util

import androidx.annotation.StringRes
import de.kjell.zencompanion.R
import de.kjell.zencompanion.sync.SyncError
import de.kjell.zencompanion.sync.ardia.ArdiaEditException
import de.kjell.zencompanion.sync.ardia.ArdiaSyncException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Port of `Shared/FriendlyError.swift`: maps raw errors to one-line,
 * user-appropriate messages. The UI never shows HTTP bodies.
 */
object FriendlyError {
    @StringRes
    fun messageRes(error: Throwable): Int = when (error) {
        is SyncError.NotSignedIn -> R.string.error_not_signed_in
        is SyncError.TotpRequired -> R.string.error_totp
        is SyncError.StorageUnavailable -> R.string.error_storage_unavailable
        // The share sheet cannot sign the app out; waiting will not help, so
        // say what will.
        is SyncError.Auth -> if (error.sessionInvalid) R.string.error_session_expired else R.string.error_auth
        is SyncError.Unauthorized -> R.string.error_auth
        is SyncError.Crypto -> R.string.error_crypto
        is SyncError.Conflict -> R.string.error_conflict
        is SyncError.TargetMissing -> R.string.error_target_missing
        is SyncError.IncompleteRead -> R.string.error_incomplete_read
        is SyncError.UnsupportedSyncVersion -> R.string.error_unsupported_sync_version
        is ArdiaSyncException.FolderUnavailable -> R.string.ardia_error_folder_unavailable
        is ArdiaSyncException.NotASyncFolder -> R.string.ardia_error_not_a_sync_folder
        is ArdiaSyncException.OtherPhrase -> R.string.ardia_error_other_phrase
        is ArdiaSyncException.StillDownloading -> R.string.ardia_error_still_downloading
        is ArdiaEditException.NotFound, is ArdiaEditException.Changed -> R.string.ardia_error_not_found
        is ArdiaEditException.NotMovable -> R.string.ardia_error_not_movable
        is ArdiaEditException.OpenTabHasNoName -> R.string.ardia_error_open_tab_has_no_name
        is SyncError.Network -> if (isOffline(error)) R.string.error_offline else R.string.error_network
        else -> if (isOffline(error)) R.string.error_offline else R.string.error_generic
    }

    fun isOffline(error: Throwable): Boolean = when (error) {
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        is SocketException,
        is SSLException,
        -> true
        is IOException -> error.message?.let { msg ->
            listOf(
                "offline", "network", "connection", "timeout", "timed out",
                "econn", "etimedout", "ehostunreach", "enetunreach",
            ).any { msg.contains(it, ignoreCase = true) }
        } ?: false
        else -> false
    }
}
