package de.kjell.zencompanion.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/**
 * Ardia names its icons after Apple's symbols (`symbol:briefcase.fill`), which
 * Android doesn't have. This is the Material icon closest to each one Ardia's
 * icon pickers offer.
 */
internal object ArdiaSymbols {
    private const val PREFIX = "symbol:"

    /** Null for every icon that isn't one of Ardia's; a plain dot for a symbol not listed here. */
    fun icon(raw: String): ImageVector? {
        val clean = raw.trim()
        if (!clean.startsWith(PREFIX)) return null
        return vector(clean.removePrefix(PREFIX).removeSuffix(".fill")) ?: Icons.Outlined.Circle
    }

    private fun vector(name: String): ImageVector? = when (name) {
        "airplane" -> Icons.Outlined.Flight
        "alarm" -> Icons.Outlined.Alarm
        "ant" -> Icons.Outlined.BugReport
        "archivebox" -> Icons.Outlined.Archive
        "bag" -> Icons.Outlined.ShoppingBag
        "banknote" -> Icons.Outlined.Payments
        "beach.umbrella" -> Icons.Outlined.BeachAccess
        "bicycle" -> Icons.AutoMirrored.Outlined.DirectionsBike
        "bolt" -> Icons.Outlined.Bolt
        "book", "book.closed" -> Icons.AutoMirrored.Outlined.MenuBook
        "bookmark" -> Icons.Outlined.BookmarkBorder
        "brain" -> Icons.Outlined.Psychology
        "briefcase" -> Icons.Outlined.WorkOutline
        "bubble.left" -> Icons.Outlined.ChatBubbleOutline
        "bubble.left.and.bubble.right" -> Icons.Outlined.Forum
        "building.2" -> Icons.Outlined.Business
        "calendar" -> Icons.Outlined.CalendarMonth
        "camera" -> Icons.Outlined.PhotoCamera
        "car" -> Icons.Outlined.DirectionsCar
        "cart" -> Icons.Outlined.ShoppingCart
        "chart.bar" -> Icons.Outlined.BarChart
        "chart.line.uptrend.xyaxis" -> Icons.AutoMirrored.Outlined.TrendingUp
        "checkmark.circle" -> Icons.Outlined.CheckCircle
        "chevron.left.forwardslash.chevron.right" -> Icons.Outlined.Code
        "clock" -> Icons.Outlined.Schedule
        "cloud" -> Icons.Outlined.Cloud
        "creditcard" -> Icons.Outlined.CreditCard
        "cup.and.saucer" -> Icons.Outlined.Coffee
        "desktopcomputer" -> Icons.Outlined.DesktopMac
        "doc.text" -> Icons.Outlined.Description
        "dollarsign.circle" -> Icons.Outlined.MonetizationOn
        "envelope" -> Icons.Outlined.Mail
        "exclamationmark.triangle" -> Icons.Outlined.WarningAmber
        "eye" -> Icons.Outlined.Visibility
        "figure.run" -> Icons.AutoMirrored.Outlined.DirectionsRun
        "film" -> Icons.Outlined.Movie
        "flag" -> Icons.Outlined.Flag
        "flame" -> Icons.Outlined.LocalFireDepartment
        "flask", "testtube.2" -> Icons.Outlined.Science
        "folder" -> Icons.Outlined.Folder
        "fork.knife" -> Icons.Outlined.Restaurant
        "gamecontroller" -> Icons.Outlined.SportsEsports
        "gearshape" -> Icons.Outlined.Settings
        "gift" -> Icons.Outlined.CardGiftcard
        "globe" -> Icons.Outlined.Language
        "graduationcap" -> Icons.Outlined.School
        "hammer" -> Icons.Outlined.Hardware
        "headphones" -> Icons.Outlined.Headphones
        "heart" -> Icons.Outlined.FavoriteBorder
        "house" -> Icons.Outlined.Home
        "key" -> Icons.Outlined.Key
        "keyboard" -> Icons.Outlined.Keyboard
        "laptopcomputer" -> Icons.Outlined.LaptopMac
        "leaf" -> Icons.Outlined.Eco
        "lightbulb" -> Icons.Outlined.Lightbulb
        "link" -> Icons.Outlined.Link
        "list.bullet" -> Icons.AutoMirrored.Outlined.FormatListBulleted
        "lock" -> Icons.Outlined.Lock
        "magnifyingglass" -> Icons.Outlined.Search
        "map" -> Icons.Outlined.Map
        "moon", "moon.stars" -> Icons.Outlined.DarkMode
        "mountain.2" -> Icons.Outlined.Terrain
        "music.note" -> Icons.Outlined.MusicNote
        "newspaper" -> Icons.Outlined.Newspaper
        "paintbrush" -> Icons.Outlined.Brush
        "paintpalette" -> Icons.Outlined.Palette
        "pawprint" -> Icons.Outlined.Pets
        "person" -> Icons.Outlined.Person
        "person.2" -> Icons.Outlined.People
        "phone" -> Icons.Outlined.Phone
        "pin" -> Icons.Outlined.PushPin
        "puzzlepiece" -> Icons.Outlined.Extension
        "questionmark.circle" -> Icons.AutoMirrored.Outlined.HelpOutline
        "safari" -> Icons.Outlined.Explore
        "server.rack" -> Icons.Outlined.Dns
        "shippingbox" -> Icons.Outlined.Inventory2
        "snowflake" -> Icons.Outlined.AcUnit
        "sparkles" -> Icons.Outlined.AutoAwesome
        "sportscourt" -> Icons.Outlined.SportsSoccer
        "star" -> Icons.Outlined.StarBorder
        "stethoscope" -> Icons.Outlined.MedicalServices
        "sun.max" -> Icons.Outlined.LightMode
        "tag" -> Icons.Outlined.Sell
        "target" -> Icons.Outlined.TrackChanges
        "terminal" -> Icons.Outlined.Terminal
        "tree" -> Icons.Outlined.Park
        "trophy" -> Icons.Outlined.EmojiEvents
        "tv" -> Icons.Outlined.Tv
        "video" -> Icons.Outlined.Videocam
        "wrench.and.screwdriver" -> Icons.Outlined.Build
        else -> null
    }

    /** The icon's outline, for a picture drawn without Compose. */
    fun outline(icon: ImageVector): android.graphics.Path {
        val out = Path()
        fun add(node: VectorNode) {
            when (node) {
                is VectorGroup -> node.forEach(::add)
                is VectorPath -> out.addPath(node.pathData.toPath().apply { fillType = node.pathFillType })
            }
        }
        add(icon.root)
        return out.asAndroidPath()
    }
}
