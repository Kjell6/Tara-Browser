package de.kjell.zencompanion.uitests

import android.app.UiAutomation
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.DeadObjectException
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * What every UI test starts from: an app without data, past its first launch,
 * driven from outside through what it shows. [launch] opens the pages asked for.
 */
abstract class BrowserTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation: UiAutomation = instrumentation.uiAutomation
    protected val device: UiDevice = UiDevice.getInstance(instrumentation)
    protected lateinit var pages: LocalPages

    /** Leaves a picture and what was on screen of a test that failed. */
    @get:Rule
    val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) {
            val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
            val name = "${description.testClass.simpleName}.${description.methodName}"
            File(folder).mkdirs()
            device.takeScreenshot(File(folder, "$name.png"))
            File(folder, "$name.txt").writeText("$e\n\n${screen()}")
        }

        override fun finished(description: Description) {
            shell("am force-stop $APP")
        }
    }

    @Before
    fun startFresh() {
        // Windows other than the front one: menus and sheets have their own.
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        pages = LocalPages()
        device.setOrientationNatural()
        shell("pm clear $APP")
        // Android still removes the old task, and would end a new process with it.
        SystemClock.sleep(1_500)
        // "System UI isn't responding" on a busy emulator would cover the app.
        shell("settings put global hide_error_dialogs 1")
        // The system's own question, asked at the first download.
        shell("pm grant $APP android.permission.POST_NOTIFICATIONS")
        preferences(
            "onboarding",
            "didCompleteBrowserOnboarding" to true,
            "firstLaunchVersion" to "2.1",
            "whatsNewShownVersion" to "99",
            "didDismissSyncSetupHint" to true,
            "didRequestReview" to true,
        )
        preferences("zen_prefs", "tab_layout" to "grid", "browser_controls_mode" to "standard")
    }

    @After
    fun stopServer() {
        pages.stop()
        device.unfreezeRotation()
        shell("settings delete global hide_error_dialogs")
    }

    // The app from outside

    protected fun shell(command: String): String = device.executeShellCommand(command)

    /** Stored settings, as an earlier use left them. Before the app starts only. */
    protected fun preferences(file: String, vararg values: Pair<String, Any>) {
        val extras = Bundle()
        for ((key, value) in values) {
            if (value is Boolean) extras.putBoolean(key, value) else extras.putString(key, value as String)
        }
        support("preferences", file, extras)
    }

    /** Asks `UITestSupport`, which only this build of the app has. */
    protected fun support(method: String, argument: String, extras: Bundle? = null) {
        // Unstable: with a lasting hold on the provider, ending the app would end the test too.
        val resolver = instrumentation.context.contentResolver
        val end = SystemClock.uptimeMillis() + 60_000
        while (SystemClock.uptimeMillis() < end) {
            // Fails while the app of the test before is still ending, or its next start takes long.
            try {
                val client = resolver.acquireUnstableContentProviderClient("$APP.support")
                if (client != null) {
                    client.use { it.call(method, argument, extras) }
                    return
                }
            } catch (_: DeadObjectException) {
            }
            shell("am force-stop $APP")
            SystemClock.sleep(1_500)
        }
        error("The app does not answer as UITestSupport")
    }

    /** Starts the app with these addresses open, the last one on screen. */
    protected fun launch(vararg addresses: String = arrayOf(pages.a, pages.b)) {
        start()
        for (address in addresses) {
            open(address)
            seePage(address, seconds = 60)
        }
    }

    protected fun start() {
        // The settings were written by a process that started without them.
        shell("am force-stop $APP")
        shell("am start -W -n $APP/$ACTIVITY")
    }

    /** Ends the app and starts it again with what it kept on the disk. */
    protected fun restart() {
        device.pressHome()
        // It saves when it is left.
        SystemClock.sleep(1_500)
        start()
    }

    /** As Tara's own link does it: always a tab. */
    protected fun open(address: String) {
        val link = Uri.parse("tara://open").buildUpon().appendQueryParameter("url", address).build()
        shell("am start -a ${Intent.ACTION_VIEW} -d $link $APP")
    }

    // Looking

    /** Something on screen as it was at that moment. */
    protected class Node(info: AccessibilityNodeInfo, parent: Node?) {
        /** Without the word joiners that keep an address in one line. */
        val text = info.text?.toString().orEmpty().replace("\u2060", "")
        val description = info.contentDescription?.toString().orEmpty()
        val hint = info.hintText?.toString().orEmpty()
        val bounds = Rect().also(info::getBoundsInScreen)
        val isField = info.isEditable

        /** Switched on or chosen. A label says so through the control it lies in. */
        val isOn: Boolean = info.isChecked || info.isSelected || parent?.isOn == true

        fun isNamed(name: String) = text == name || description == name || hint == name
        fun has(part: String) = part in text || part in description
        fun startsWith(name: String) = text.startsWith(name) || description.startsWith(name)

        override fun toString() = buildString {
            append(bounds.toShortString())
            if (text.isNotEmpty()) append(" \"$text\"")
            if (description.isNotEmpty()) append(" ($description)")
            if (hint.isNotEmpty()) append(" hint=$hint")
            if (isField) append(" field")
            if (isOn) append(" on")
        }
    }

    /** Everything the app shows, the topmost window first. */
    protected fun nodes(): List<Node> {
        // What was read before may be out of date while something moves.
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val found = mutableListOf<Node>()
        fun walk(info: AccessibilityNodeInfo?, parent: Node? = null) {
            if (info == null || !info.isVisibleToUser) return
            val node = Node(info, parent)
            found += node
            for (index in 0 until info.childCount) walk(info.getChild(index), node)
        }
        automation.windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .filter { it.packageName == APP }
            .forEach { walk(it) }
        return found.filterNot { it.bounds.isEmpty }
    }

    protected fun screen(): String = nodes()
        .filter { it.text.isNotEmpty() || it.description.isNotEmpty() || it.hint.isNotEmpty() || it.isField }
        .joinToString("\n")

    protected fun find(what: (Node) -> Boolean): Node? = nodes().firstOrNull(what)

    /** Waits for it; the emulator is slow while the computer is busy. */
    protected fun see(what: String, seconds: Int = 20, matches: (Node) -> Boolean): Node {
        var node: Node? = null
        waitUntil("$what shows", seconds) { find(matches).also { node = it } != null }
        return node!!
    }

    protected fun see(name: String, seconds: Int = 20): Node = see("\"$name\"", seconds) { it.isNamed(name) }

    protected fun shows(name: String): Boolean = find { it.isNamed(name) } != null

    protected fun showsWithin(seconds: Int, name: String): Boolean {
        val end = SystemClock.uptimeMillis() + seconds * 1_000
        while (!shows(name)) {
            if (SystemClock.uptimeMillis() > end) return false
            SystemClock.sleep(LOOK_AGAIN)
        }
        return true
    }

    protected fun seeNoMore(name: String, seconds: Int = 20) =
        waitUntil("\"$name\" goes", seconds) { !shows(name) }

    protected fun waitUntil(what: String, seconds: Int = 20, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1_000
        while (!condition()) {
            if (SystemClock.uptimeMillis() > end) throw AssertionError("Not within $seconds s: $what\n${screen()}")
            SystemClock.sleep(LOOK_AGAIN)
        }
    }

    // Touching

    protected fun tap(name: String) = tap("\"$name\"") { it.isNamed(name) }

    /** Waits until it stands still: sheets slide in. */
    protected fun tap(what: String, matches: (Node) -> Boolean) {
        var place = see(what, matches = matches).bounds
        for (attempt in 0 until 20) {
            // Longer than it takes Android to report a move.
            SystemClock.sleep(250)
            val now = find(matches)?.bounds ?: continue
            if (now == place) break
            place = now
        }
        device.click(place.centerX(), place.centerY())
    }

    protected fun hold(what: String, matches: (Node) -> Boolean) {
        val place = see(what, matches = matches).bounds
        val (x, y) = place.centerX() to place.centerY()
        shell("input swipe $x $y $x $y 1000")
    }

    /** Presses, keeps still long enough to lift a menu entry, then moves to the end. */
    protected fun dragAfterHold(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        shell("input draganddrop $fromX $fromY $toX $toY 600")
    }

    /** In parts of the screen; [steps] of 5 ms each. */
    protected fun swipe(fromX: Double, fromY: Double, toX: Double, toY: Double, steps: Int = 40) {
        val width = device.displayWidth
        val height = device.displayHeight
        device.swipe(
            (fromX * width).toInt(), (fromY * height).toInt(), (toX * width).toInt(), (toY * height).toInt(), steps,
        )
    }

    /** Types like a keyboard into what has the focus. One word: there is no shell here to quote for. */
    protected fun type(text: String) {
        require(' ' !in text)
        shell("input text $text")
        // A busy emulator loses keys now and then.
        if (!arrived(text)) {
            repeat(text.length) { device.pressDelete() }
            shell("input text $text")
            check(arrived(text)) { "\"$text\" was not typed\n${screen()}" }
        }
    }

    private fun arrived(text: String): Boolean {
        val end = SystemClock.uptimeMillis() + 5_000
        while (find { it.isField && text in it.text } == null) {
            if (SystemClock.uptimeMillis() > end) return false
            SystemClock.sleep(LOOK_AGAIN)
        }
        return true
    }

    // Ways through the app

    /** The page itself is there, by a text no other part of the app has. */
    protected fun seePage(address: String, seconds: Int = 20) {
        val path = address.substringAfter("127.0.0.1:").substringAfter('/').substringBefore('?')
        see(LocalPages.TEXTS.getValue(path), seconds)
    }

    protected fun openSwitcher(count: Int) {
        tap(if (count == 1) "1 open page" else "$count open pages")
        see("Settings")
    }

    /** A tab in the grid: the bar's address has the same name but is no card. */
    protected fun card(title: String): (Node) -> Boolean =
        { it.startsWith(title) && it.bounds.height() > device.displayHeight / 14 }

    protected fun openCard(title: String) {
        tap("the card $title", card(title))
        seeNoMore("Settings")
    }

    protected fun openPageMenu() {
        tap("More")
        see("Downloads")
    }

    protected fun closePageMenu() {
        device.pressBack()
        seeNoMore("Downloads")
    }

    /** Replaces what the bar shows and goes there. */
    protected fun typeAddress(title: String, address: String) {
        tap("the address of $title") { it.startsWith(title) && it.bounds.top > device.displayHeight * 0.8 }
        see("the address editor") { it.isField }
        SystemClock.sleep(500)
        type(address)
        device.pressEnter()
    }

    protected companion object {
        /** Reading the screen is work for the emulator, so not without a break. */
        const val LOOK_AGAIN = 300L
        const val APP = "de.kjell.zencompanion.uitest"
        const val ACTIVITY = "de.kjell.zencompanion.MainActivity"
    }
}
