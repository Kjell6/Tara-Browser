package de.kjell.zencompanion.supporter

/**
 * Release builds carry no debug preview prices and no reset link; the
 * Support page only shows the real Play products, or a retry note when they
 * cannot be loaded.
 */
object SupporterDebug {
    const val enabled: Boolean = false
    const val resetLabel: String = ""
    val previewTips: List<TipOption> = emptyList()
}
