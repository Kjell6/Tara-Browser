package de.kjell.zencompanion.supporter

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import de.kjell.zencompanion.R

/**
 * One app icon the reader can pick. [id] is also the suffix of its carousel
 * picture (`icon_preview_<id>`) and [alias] the launcher activity-alias in the
 * manifest. How to add or swap one: docs/app-icons.md.
 */
data class AppIconChoice(
    val id: String,
    @StringRes val title: Int,
    /** The activity-alias name without the package, e.g. `LauncherGlow`. */
    val alias: String,
    @DrawableRes val preview: Int,
    /** Only the classic icon is free; every other one is the thank-you. */
    val isFree: Boolean = false,
) {
    companion object {
        val standard = AppIconChoice(
            id = "classic",
            title = R.string.supporter_icon_classic,
            alias = "LauncherDefault",
            preview = R.drawable.icon_preview_classic,
            isFree = true,
        )

        /** The extra icons, in carousel order. Must match the manifest aliases. */
        val extras: List<AppIconChoice> = listOf(
            extra("halftone", R.string.supporter_icon_halftone, "LauncherHalftone"),
            extra("plain", R.string.supporter_icon_plain, "LauncherPlain"),
            extra("ascii", R.string.supporter_icon_ascii, "LauncherASCII"),
            extra("embossed", R.string.supporter_icon_embossed, "LauncherEmbossed"),
            extra("spray", R.string.supporter_icon_spray, "LauncherSpray"),
            extra("fluted", R.string.supporter_icon_fluted, "LauncherFluted"),
            extra("glow", R.string.supporter_icon_glow, "LauncherGlow"),
            extra("pixel", R.string.supporter_icon_pixel, "LauncherPixel"),
        )

        /** What the carousel shows, in order. */
        val all: List<AppIconChoice> = listOf(standard) + extras

        fun byId(id: String?): AppIconChoice? = all.firstOrNull { it.id == id }

        private fun extra(id: String, @StringRes title: Int, alias: String) =
            AppIconChoice(
                id = id,
                title = title,
                alias = alias,
                preview = when (id) {
                    "halftone" -> R.drawable.icon_preview_halftone
                    "plain" -> R.drawable.icon_preview_plain
                    "ascii" -> R.drawable.icon_preview_ascii
                    "embossed" -> R.drawable.icon_preview_embossed
                    "spray" -> R.drawable.icon_preview_spray
                    "fluted" -> R.drawable.icon_preview_fluted
                    "glow" -> R.drawable.icon_preview_glow
                    else -> R.drawable.icon_preview_pixel
                },
            )
    }
}
