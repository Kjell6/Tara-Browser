package de.kjell.zencompanion.supporter

/**
 * Debug-build extras only: the stand-in tip tiles shown before the Play
 * Console products exist, and the reset link that locks the icons again for
 * trying the page. The release variant of this object has none of it.
 */
object SupporterDebug {
    const val enabled: Boolean = true
    const val resetLabel: String = "Reset (debug)"

    val previewTips: List<TipOption> = listOf(
        TipOption("preview-1", "1,99 €", "Small Tip"),
        TipOption("preview-2", "3,99 €", "Nice Tip"),
        TipOption("preview-3", "6,99 €", "Kind Tip"),
        TipOption("preview-4", "14,99 €", "Big Tip"),
        TipOption("preview-5", "29,99 €", "Generous Tip"),
        TipOption("preview-6", "49,99 €", "Huge Tip"),
    )
}
