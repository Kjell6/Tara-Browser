package de.kjell.zencompanion.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import de.kjell.zencompanion.R

/**
 * A big change: a page of its own in the What's New sheet, a card with a
 * moving picture of the app and up to two sentences below it. [isAvailable]
 * false leaves it out.
 */
class WhatsNewFeature(
    @StringRes val title: Int,
    @StringRes val detail: Int,
    val scene: WhatsNewScene,
    val tint: WhatsNewTint,
    val isAvailable: Boolean = true,
)

/** A small change: a row on the sheet's last page, a symbol, its name and one line. */
class WhatsNewItem(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val detail: Int,
    val isAvailable: Boolean = true,
)

/** The background of one page: [light] glows at the top of [deep]. */
enum class WhatsNewTint(val light: Long, val deep: Long) {
    /** Also the background of the last page. */
    Forest(0xFF2F6B57, 0xFF12352B),
    Sea(0xFF3F6FA3, 0xFF172F4E),
    Plum(0xFF6B5A9A, 0xFF2A2145),
    Clay(0xFFB0683F, 0xFF4A2514),
    Lagoon(0xFF3B7F86, 0xFF12363B),
}

/**
 * The moving pictures on the cards. A new release adds its scenes here and
 * draws them in `WhatsNewSceneView`; the sheet needs no change.
 */
sealed interface WhatsNewScene {
    /** Stands in until the feature's own scene is drawn. */
    class Placeholder(val icon: ImageVector) : WhatsNewScene
}

/**
 * The notes on the What's New sheet, replaced as a whole for a release that
 * has something to show: [features] become cards, [items] the last page.
 * Either may be empty; with items alone the sheet is that one page. [VERSION]
 * is the store release they belong to, not the running build.
 *
 * Draft for 2.2: which changes go in, their texts and all scenes are open.
 */
object WhatsNewRelease {
    const val VERSION = "2.2"

    /** This release's notes on GitHub, every change and fix. */
    const val changelogURL = "https://github.com/Kjell6/Tara-Browser/releases/tag/v$VERSION"

    val features: List<WhatsNewFeature>
        get() = listOf(
            WhatsNewFeature(
                R.string.whats_new_split_view,
                R.string.whats_new_split_view_detail,
                WhatsNewScene.Placeholder(Icons.Outlined.Splitscreen),
                WhatsNewTint.Forest,
            ),
            WhatsNewFeature(
                R.string.whats_new_tab_groups,
                R.string.whats_new_tab_groups_detail,
                WhatsNewScene.Placeholder(Icons.Outlined.FilterNone),
                WhatsNewTint.Sea,
            ),
            WhatsNewFeature(
                R.string.whats_new_extensions,
                R.string.whats_new_extensions_detail,
                WhatsNewScene.Placeholder(Icons.Outlined.Extension),
                WhatsNewTint.Plum,
            ),
            WhatsNewFeature(
                R.string.whats_new_page_menu,
                R.string.whats_new_page_menu_detail,
                WhatsNewScene.Placeholder(Icons.Outlined.MoreVert),
                WhatsNewTint.Clay,
            ),
            WhatsNewFeature(
                R.string.whats_new_link_sheet,
                R.string.whats_new_link_sheet_detail,
                WhatsNewScene.Placeholder(Icons.Outlined.Link),
                WhatsNewTint.Lagoon,
            ),
        ).filter { it.isAvailable }

    val items: List<WhatsNewItem>
        get() = listOf(
            WhatsNewItem(Icons.Outlined.PushPin, R.string.whats_new_keep_open, R.string.whats_new_keep_open_detail),
            WhatsNewItem(Icons.Outlined.History, R.string.whats_new_page_history, R.string.whats_new_page_history_detail),
            WhatsNewItem(Icons.Outlined.Search, R.string.whats_new_archive, R.string.whats_new_archive_detail),
            WhatsNewItem(Icons.Outlined.TaskAlt, R.string.whats_new_cookies, R.string.whats_new_cookies_detail),
            WhatsNewItem(Icons.Outlined.Delete, R.string.whats_new_clear_data, R.string.whats_new_clear_data_detail),
            WhatsNewItem(Icons.Outlined.FavoriteBorder, R.string.whats_new_app_icons, R.string.whats_new_app_icons_detail),
        ).filter { it.isAvailable }
}

/**
 * Whether the notes of [release] still have to be shown: once, when the app
 * has reached their release, and only to readers of an earlier version, since
 * to a fresh install nothing is new. While the onboarding is due it comes
 * first, and counts as the notes.
 */
internal fun shouldPresentWhatsNew(
    currentVersion: String,
    firstLaunchVersion: String?,
    onboardingCompleted: Boolean,
    shownVersion: String?,
    release: String = WhatsNewRelease.VERSION,
): Boolean = when {
    isVersionBefore(currentVersion, release) -> false
    !onboardingCompleted || firstLaunchVersion == null -> false
    firstLaunchVersion != UPDATED_FROM_EARLIER_VERSION && !isVersionBefore(firstLaunchVersion, release) -> false
    else -> shownVersion == null || isVersionBefore(shownVersion, release)
}

private fun isVersionBefore(version: String, other: String): Boolean {
    fun parts(value: String) = value.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val left = parts(version)
    val right = parts(other)
    for (i in 0 until maxOf(left.size, right.size)) {
        val difference = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
        if (difference != 0) return difference < 0
    }
    return false
}

/** Remembers the release whose notes were shown; kept next to the first-launch record. */
class WhatsNewStore(context: Context, private val currentVersion: String) {
    private val preferences = context.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
    private val onboarding = OnboardingStore(context)

    fun shouldPresent(): Boolean = shouldPresentWhatsNew(
        currentVersion = currentVersion,
        firstLaunchVersion = preferences.getString(FirstLaunch.KEY_VERSION, null),
        onboardingCompleted = onboarding.isCompleted,
        shownVersion = preferences.getString(KEY_SHOWN_VERSION, null),
    )

    /**
     * Call when the sheet comes up, not when it goes: an app killed under it
     * must not show it at every launch. A build older than the notes has not
     * shown them, whatever its onboarding told.
     */
    fun markPresented() {
        if (isVersionBefore(currentVersion, WhatsNewRelease.VERSION)) return
        preferences.edit().putString(KEY_SHOWN_VERSION, WhatsNewRelease.VERSION).apply()
    }

    internal companion object {
        const val KEY_SHOWN_VERSION = "whatsNewShownVersion"
    }
}
