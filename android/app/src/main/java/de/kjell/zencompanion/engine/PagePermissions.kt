package de.kjell.zencompanion.engine

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import de.kjell.zencompanion.R
import org.mozilla.geckoview.BasicSelectionActionDelegate
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

/** What a page may do. Camera, microphone, place and notifications are the reader's to say, the rest is decided here. */
class PagePermissions(
    private val context: Context,
    private val askPlace: (host: String, done: (Boolean) -> Unit) -> Unit,
    /** Null: no answer to remember, so the page may ask again. */
    private val askNotifications: (host: String, done: (Boolean?) -> Unit) -> Unit,
    private val askMedia: (host: String, camera: Boolean, microphone: Boolean, done: (Boolean) -> Unit) -> Unit,
) : PermissionDelegate {
    override fun onContentPermissionRequest(
        session: GeckoSession,
        permission: ContentPermission,
    ): GeckoResult<Int> = when (permission.permission) {
        PermissionDelegate.PERMISSION_GEOLOCATION -> GeckoResult<Int>().also { answer ->
            askPlace(hostOf(permission.uri)) { granted -> answer.complete(value(granted)) }
        }
        PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> GeckoResult<Int>().also { answer ->
            askNotifications(hostOf(permission.uri)) { granted ->
                answer.complete(granted?.let(::value) ?: ContentPermission.VALUE_PROMPT)
            }
        }
        PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
        PermissionDelegate.PERMISSION_PERSISTENT_STORAGE,
        PermissionDelegate.PERMISSION_STORAGE_ACCESS,
        PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS,
        PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS,
        -> GeckoResult.fromValue(value(true))
        // Sound waits for a tap; the rest has no place in the app.
        else -> GeckoResult.fromValue(value(false))
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<MediaSource>?,
        audio: Array<MediaSource>?,
        callback: PermissionDelegate.MediaCallback,
    ) {
        val camera = video?.firstOrNull { it.source == MediaSource.SOURCE_CAMERA }
        val microphone = audio?.firstOrNull { it.source == MediaSource.SOURCE_MICROPHONE }
        // A request for both needs both, and a screen to record is never offered.
        if ((camera == null && microphone == null) ||
            (camera == null && !video.isNullOrEmpty()) || (microphone == null && !audio.isNullOrEmpty())
        ) {
            callback.reject()
            return
        }
        askMedia(hostOf(uri), camera != null, microphone != null) { granted ->
            if (granted) callback.grant(camera, microphone) else callback.reject()
        }
    }

    /** By now the app has asked the system itself, so this only says how that went. */
    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<String>?,
        callback: PermissionDelegate.Callback,
    ) {
        val wanted = permissions.orEmpty()
        val held = wanted.filter { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        // The approximate place is a valid answer to a question for the exact one.
        val granted = held.size == wanted.size || (wanted.all { it in PLACE } && held.isNotEmpty())
        if (granted) callback.grant() else callback.reject()
    }

    private fun value(granted: Boolean) = if (granted) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY

    private fun hostOf(uri: String): String = runCatching { Uri.parse(uri).host }.getOrNull().orEmpty()

    private companion object {
        val PLACE = setOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/** The bar over selected text, with the two actions Android's own text has beside copy. */
class PageSelection(activity: Activity, private val page: View) : BasicSelectionActionDelegate(activity) {
    /** A long press in a field also means to write there; the engine's keyboard waits for a tap. */
    override fun onShowActionRequest(session: GeckoSession, selection: GeckoSession.SelectionActionDelegate.Selection) {
        super.onShowActionRequest(session, selection)
        if (selection.flags and GeckoSession.SelectionActionDelegate.FLAG_IS_EDITABLE != 0) {
            mActivity.getSystemService(InputMethodManager::class.java)?.showSoftInput(page, 0)
        }
    }

    override fun getAllActions(): Array<String> {
        val all = super.getAllActions().toMutableList()
        val copy = all.indexOf(ACTION_COPY)
        all.add(copy + 1, SHARE)
        // Other apps' actions stay last.
        all.add((all.indexOf(ACTION_SELECT_ALL) + 1).coerceAtLeast(copy + 2), WEB_SEARCH)
        return all.toTypedArray()
    }

    override fun isActionAvailable(id: String): Boolean = when (id) {
        SHARE, WEB_SEARCH -> mSelection?.let { it.text.isNotBlank() && it.isActionAvailable(ACTION_COPY) } == true
        else -> super.isActionAvailable(id)
    }

    override fun prepareAction(id: String, item: MenuItem) {
        when (id) {
            SHARE -> item.setTitle(R.string.page_selection_share)
            WEB_SEARCH -> item.setTitle(R.string.page_selection_search)
            else -> super.prepareAction(id, item)
        }
    }

    override fun performAction(id: String, item: MenuItem): Boolean {
        val text = mSelection?.text.orEmpty().take(MAX_TEXT)
        val intent = when (id) {
            SHARE -> Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                null,
            )
            WEB_SEARCH -> Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, text.trim())
            else -> return super.performAction(id, item)
        }
        clearSelection()
        return runCatching { mActivity.startActivity(intent) }.isSuccess
    }

    private companion object {
        const val SHARE = "de.kjell.zencompanion.SHARE"
        const val WEB_SEARCH = "de.kjell.zencompanion.WEB_SEARCH"

        /** What an intent can carry. */
        const val MAX_TEXT = 100_000
    }
}
