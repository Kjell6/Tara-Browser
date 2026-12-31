package de.kjell.zencompanion.engine

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import java.io.File
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.ViewConfiguration
import android.widget.Toast
import de.kjell.zencompanion.BuildConfig
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.BrowserSettings
import de.kjell.zencompanion.data.ContentBlocking as SiteBlocking
import de.kjell.zencompanion.data.ContentBlockingSettings
import de.kjell.zencompanion.data.SitePermissionChoice
import de.kjell.zencompanion.data.foldedSiteHost
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.util.BundleEventListener
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.OrientationController
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.engineContextId

/**
 * The browser engine, one for the whole app: Firefox's Gecko.
 *
 * The app's own part of it, `assets/gecko`, is a built-in extension that gives
 * pages their scripts and asks the app about every request. No page opens
 * before it is in place ([whenReady]), or the first one would load without it.
 * Main thread only.
 */
object Engine {
    private const val TAG = "TaraEngine"
    private const val PREFS = "engine"
    private const val KEY_SCRIPTS_FROM = "scripts_from"
    private const val KEY_CLEARINGS = "clearings"
    private const val CLEARING_WRITTEN_MS = 2_000L
    private const val CLEARING_TRIES = 3
    private const val EXTENSION = "resource://android/assets/gecko/"
    internal const val EXTENSION_ID = "engine@tara-browser"

    /** How long the first page waits for old cookies and an unfinished clearing, and the reader for a word. */
    private const val READY_TIMEOUT_MS = 30_000L

    private const val PART_RETRY_MS = 1_000L

    private const val COOKIE_TIMEOUT_MS = 5_000L

    private val main = Handler(Looper.getMainLooper())
    private var runtime: GeckoRuntime? = null
    private var ready = false

    /** The engine's own part has reported: from here on its blocking works. */
    private var partStarted = false

    /** The orders the engine is at. */
    private val clearingNow = LinkedHashSet<Clearing>()
    private val waiting = ArrayDeque<() -> Unit>()

    /** Scripts the engine's own part is not there to take yet; it would lose them. */
    private val unsentCode = ArrayList<GeckoBundle>()
    private val sentCode = HashSet<String>()
    // Page scripts are shared across tabs. Keep their keys only as long as
    // the script text is held elsewhere, including when a setting changes.
    private val scriptKeys = java.util.WeakHashMap<String, String>()

    /** The running engine; the first call starts it. */
    fun runtime(context: Context): GeckoRuntime = runtime ?: start(context.applicationContext)

    /** Runs [block] once pages can load: at once, or as soon as the engine is up. */
    fun whenReady(context: Context, block: () -> Unit) {
        runtime(context)
        if (ready) block() else waiting += block
    }

    /**
     * The engine keeps its scripts compiled from one start to the next, the
     * app's own among them, and only looks again when it is itself a new
     * version. After an update of the app they are read afresh.
     */
    private fun forgetOldScripts(context: Context) {
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_SCRIPTS_FROM, 0) == updated) return
        File(context.filesDir, "mozilla").listFiles()?.forEach { File(it, "startupCache").deleteRecursively() }
        prefs.edit { putLong(KEY_SCRIPTS_FROM, updated) }
    }

    private fun start(context: Context): GeckoRuntime {
        forgetOldScripts(context)
        ChosenFiles.forgetCopies(context)
        val settings = GeckoRuntimeSettings.Builder()
            .aboutConfigEnabled(false)
            // The app reads a page's manifest itself, and only when asked to.
            .webManifest(false)
            .consoleOutput(BuildConfig.DEBUG)
            .remoteDebuggingEnabled(BuildConfig.DEBUG)
            // The app's own dialogs and the system's password manager do this.
            .loginAutofillEnabled(false)
            .allowInsecureConnections(insecureConnections(BrowserSettings.httpsOnly(context)))
            // What the reader adds runs in a process of its own, and the store's
            // own button adds it (see [Extensions]).
            .extensionsProcessEnabled(true)
            .extensionsWebAPIEnabled(true)
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    // The app has a blocker of its own, with its own switches.
                    .antiTracking(ContentBlocking.AntiTracking.NONE)
                    .cookieBehavior(cookieBehavior(SiteBlocking.settings.value))
                    // Private pages while extensions are in use (see [Extensions.keepsPrivateApart]).
                    .cookieBehaviorPrivateMode(cookieBehavior(SiteBlocking.settings.value))
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                    .build(),
            )
            .build()
        val started = GeckoRuntime.create(context, settings)
        runtime = started
        val activities = PageActivities(context as Application)
        started.activityDelegate = activities
        started.webNotificationDelegate = SiteNotifications(context)
        GeckoAppShell.setApplicationContext(activities.context)
        EventDispatcher.getInstance().registerUiThreadListener(
            BundleEventListener { _, _, _ -> partReported(context) },
            "Tara:Ready",
        )
        // Which windows a page may open is the app's to say (see PopupBlocking).
        setPref("dom.disable_open_during_load", false)
        // http:// tries https:// first and falls back without a word. HTTPS-only
        // mode is the stricter one.
        setPref("dom.security.https_first", true)
        // A PDF a page hands out as a download is one, not a page of its own.
        setPref("browser.download.open_pdf_attachments_inline", false)
        // Questions to Mozilla about the network the app has no use for.
        setPref("network.captive-portal-service.enabled", false)
        setPref("network.connectivity-service.enabled", false)
        // A long press answers as soon as everywhere else on the phone.
        setPref("ui.click_hold_context_menus.delay", ViewConfiguration.getLongPressTimeout())
        // Find in page marks its matches yellow and the current one orange.
        setPref("ui.textHighlightBackground", "#ffff00")
        setPref("ui.textHighlightForeground", "#000000")
        setPref("ui.textSelectAttentionBackground", "#ff9632")
        setPref("ui.textSelectAttentionForeground", "#000000")
        setPasskeys(BrowserSettings.getBrowserPasskeys(context))
        startPart(started, triesLeft = 3)
        Extensions.start(context, started)
        // Without that part a page would load with nothing blocked, so it waits.
        main.postDelayed({
            if (!partStarted) Toast.makeText(context, R.string.engine_not_started, Toast.LENGTH_LONG).show()
        }, READY_TIMEOUT_MS)
        return started
    }

    private fun startPart(started: GeckoRuntime, triesLeft: Int) {
        started.webExtensionController.ensureBuiltIn(EXTENSION, EXTENSION_ID).accept({ }, { error ->
            Log.e(TAG, "The engine's extension did not start", error)
            if (triesLeft > 0) main.postDelayed({ startPart(started, triesLeft - 1) }, PART_RETRY_MS)
        })
    }

    private fun partReported(context: Context) {
        if (partStarted) return
        partStarted = true
        WebViewCookies.move(context) { carryOutClearings(context) { becameReady(context) } }
        main.postDelayed({ becameReady(context) }, READY_TIMEOUT_MS)
    }

    private fun becameReady(context: Context) {
        if (ready) return
        ready = true
        carryOutClearings(context)
        sendCookieExceptions(SiteBlocking.settings.value)
        unsentCode.forEach(::sendCode)
        unsentCode.clear()
        while (waiting.isNotEmpty()) waiting.removeFirst().invoke()
    }

    fun setPref(name: String, value: Boolean) {
        GeckoPreferenceController.setGeckoPref(name, value, GeckoPreferenceController.PREF_BRANCH_USER)
            .accept({ }, { Log.w(TAG, "Pref $name", it) })
    }

    private fun setPref(name: String, value: Int) {
        GeckoPreferenceController.setGeckoPref(name, value, GeckoPreferenceController.PREF_BRANCH_USER)
            .accept({ }, { Log.w(TAG, "Pref $name", it) })
    }

    /**
     * Who turns the display when a page asks for an orientation; null is told
     * once it lets go. Without anyone the page hears that it cannot.
     */
    fun onTurn(context: Context, turn: ((orientation: Int?) -> Unit)?) {
        runtime(context).orientationController.delegate = turn?.let {
            object : OrientationController.OrientationDelegate {
                override fun onOrientationLock(aOrientation: Int): GeckoResult<AllowOrDeny> {
                    turn(aOrientation)
                    return GeckoResult.allow()
                }

                override fun onOrientationUnlock() = turn(null)
            }
        }
    }

    private fun setPref(name: String, value: String) {
        GeckoPreferenceController.setGeckoPref(name, value, GeckoPreferenceController.PREF_BRANCH_USER)
            .accept({ }, { Log.w(TAG, "Pref $name", it) })
    }

    /** Passkeys on websites, for every page from its next load on. */
    fun setPasskeys(on: Boolean) = setPref("security.webauth.webauthn", on)

    /** Follows the switch in Settings while the engine runs; it reads it itself as it starts. */
    fun passkeysChanged(on: Boolean) {
        if (runtime != null) setPasskeys(on)
    }

    /**
     * A site often asks whether the phone can keep passkeys before it offers
     * any. The engine puts that to Google Play services, which turn away a
     * browser Google has not approved yet, although the reader's password
     * manager would do it. Android's own answer counts instead. Null while
     * passkeys are off, and before Android 14, where only Google's is there.
     */
    fun passkeyScript(context: Context): StartScript? {
        val managed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_CREDENTIALS)
        if (!managed || !BrowserSettings.getBrowserPasskeys(context)) return null
        return StartScript(
            """
            if (window.PublicKeyCredential) {
              PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable = async () => true;
            }
            """.trimIndent(),
        )
    }

    /**
     * Asks the engine's own part for something that takes a while, once the
     * engine is up. Throws when it could not be done.
     */
    suspend fun ask(context: Context, command: String, message: GeckoBundle): String? =
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                whenReady(context) {
                    EventDispatcher.getInstance().queryString(command, message).accept(
                        { if (continuation.isActive) continuation.resume(it) },
                        { error ->
                            if (continuation.isActive) {
                                continuation.resumeWithException(error ?: IllegalStateException(command))
                            }
                        },
                    )
                }
            }
        }

    // Certificates

    /**
     * From now on [url]'s site loads with exactly [certificate], in the jar
     * [dataContext]. Answers once the engine knows.
     */
    fun trustCertificate(url: String, dataContext: String?, certificate: X509Certificate, done: () -> Unit) {
        val message = GeckoBundle().apply {
            putString("url", url)
            putJar(dataContext)
            putString("certificate", Base64.encodeToString(certificate.encoded, Base64.NO_WRAP))
        }
        EventDispatcher.getInstance().queryVoid("Tara:TrustCertificate", message).accept({ done() }, { })
    }

    /** The certificate [url]'s site was last turned away for. */
    fun refusedCertificate(url: String, answer: (X509Certificate?) -> Unit) {
        val message = GeckoBundle().apply { putString("url", url) }
        EventDispatcher.getInstance().queryString("Tara:RefusedCertificate", message).accept({ encoded ->
            answer(
                runCatching {
                    CertificateFactory.getInstance("X.509")
                        .generateCertificate(Base64.decode(encoded, Base64.DEFAULT).inputStream()) as X509Certificate
                }.getOrNull(),
            )
        }, { answer(null) })
    }

    /** The app's own store answers every certificate question again. */
    fun forgetCertificates() {
        if (runtime != null) EventDispatcher.getInstance().dispatch("Tara:ForgetCertificates", GeckoBundle())
    }

    // Connections

    /** Follows the switch in Settings while the engine runs. */
    fun httpsOnlyChanged(on: Boolean) {
        runtime?.settings?.setAllowInsecureConnections(insecureConnections(on))
    }

    private fun insecureConnections(httpsOnly: Boolean) =
        if (httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL

    /** Plain HTTP is fine for [host] until the app ends. */
    fun allowHttp(host: String) = EventDispatcher.getInstance()
        .dispatch("Tara:AllowHttp", GeckoBundle().apply { putString("host", host) })

    // Notifications

    /** Site Settings changed the answer the engine keeps for [host]; null asks again. */
    fun notificationsChanged(host: String, choice: SitePermissionChoice?) {
        if (runtime == null) return
        val message = GeckoBundle().apply {
            putString("host", foldedSiteHost(host))
            putString("choice", choice?.storageValue)
        }
        EventDispatcher.getInstance().dispatch("Tara:Notifications", message)
    }

    // Website data

    /**
     * Another site inside a page gets cookies of its own there, as in Firefox,
     * so it cannot follow the reader from site to site. That goes with "Block
     * trackers", everywhere and for the sites where the reader turned it off:
     * a sign-in that needs the shared cookies works again there.
     */
    private fun cookieBehavior(settings: ContentBlockingSettings) =
        if (settings.isOn(BlockCategory.TRACKERS)) {
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        } else {
            ContentBlocking.CookieBehavior.ACCEPT_ALL
        }

    /** Follows the blocking switches while the engine runs, for a page's next load. */
    fun blockingChanged(settings: ContentBlockingSettings) {
        val running = runtime ?: return
        running.settings.contentBlocking
            .setCookieBehavior(cookieBehavior(settings))
            .setCookieBehaviorPrivateMode(cookieBehavior(settings))
        if (ready) sendCookieExceptions(settings)
    }

    private fun sendCookieExceptions(settings: ContentBlockingSettings) {
        val message = GeckoBundle().apply {
            putStringArray("hosts", settings.offForSites[BlockCategory.TRACKERS].orEmpty().toTypedArray())
        }
        EventDispatcher.getInstance().dispatch("Tara:SharedCookies", message)
    }

    /** Clears what websites left behind, now or, should the app end before, at its next start. */
    internal fun clear(context: Context, order: Clearing) {
        changeClearings(context) { it + order }
        PageView.visitedLinks.clear()
        runtime(context)
        if (ready) carryOutClearings(context)
    }

    private fun clearings(context: Context): List<Clearing> =
        Clearing.decode(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CLEARINGS, null))

    /** Written before this returns: the app may be gone right after. */
    private fun changeClearings(context: Context, change: (List<Clearing>) -> List<Clearing>) {
        val orders = change(clearings(context))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) {
            if (orders.isEmpty()) remove(KEY_CLEARINGS) else putString(KEY_CLEARINGS, Clearing.encode(orders))
        }
    }

    /** Begins every order that waits, each once. [done] when the engine has answered them all. */
    private fun carryOutClearings(context: Context, done: () -> Unit = {}) {
        val begun = clearings(context).filter { it !in clearingNow }.map { it.copy(tries = it.tries + 1) }
        if (begun.isEmpty()) return done()
        changeClearings(context) { clearingNow.toList() + begun }
        clearingNow += begun
        var left = begun.size
        begun.forEach { order ->
            carryOut(context, order) { cleared ->
                // One that fails waits for the next start, but not for ever.
                if (cleared || order.tries >= CLEARING_TRIES) {
                    // The engine writes its files a moment after its answer.
                    main.postDelayed({
                        clearingNow -= order
                        changeClearings(context) { it - order }
                    }, CLEARING_WRITTEN_MS)
                }
                if (--left == 0) done()
            }
        }
    }

    private fun carryOut(context: Context, order: Clearing, answer: (cleared: Boolean) -> Unit) {
        fun failed(error: Throwable?) {
            Log.w(TAG, "Clearing failed", error)
            answer(false)
        }
        if (order.since == 0L) {
            EventDispatcher.getInstance().dispatch("Tara:ForgetSites", GeckoBundle())
            forgetCertificates()
            WebViewCookies.forget(context)
            runtime(context).storageController.clearData(StorageController.ClearFlags.ALL).accept({
                // The engine's permissions went too, and the cookie exceptions are some.
                sendCookieExceptions(SiteBlocking.settings.value)
                answer(true)
            }, ::failed)
            return
        }
        val message = GeckoBundle().apply {
            putDouble("since", order.since.toDouble())
            putDouble("until", order.until.toDouble())
            putStringArray("hosts", order.newHosts.toTypedArray())
            putBundle("old", firstVisitsBundle(order.oldSites))
        }
        EventDispatcher.getInstance().queryVoid("Tara:ClearSince", message).accept({ answer(true) }, ::failed)
    }

    private fun firstVisitsBundle(sites: Map<String, Long>) = GeckoBundle().apply {
        sites.forEach { (host, time) -> putDouble(host, time.toDouble()) }
    }

    /** The history lets go of these sites, by host with their first visit; what they stored keeps its age. */
    fun rememberSites(context: Context, firstVisits: Map<String, Long>) = whenReady(context) {
        EventDispatcher.getInstance().dispatch("Tara:RememberSites", firstVisitsBundle(firstVisits))
    }

    /** Turns an extension on or off. Answers once that is written down, for the next start too. */
    suspend fun turnExtension(context: Context, id: String, on: Boolean) {
        val message = GeckoBundle().apply {
            putString("id", id)
            putBoolean("on", on)
        }
        ask(context, "Tara:TurnExtension", message)
    }

    /** The extension file the reader chose needs no signature by Mozilla, until this is told null. */
    suspend fun chosenExtension(context: Context, path: String?) {
        ask(context, "Tara:ChosenExtension", GeckoBundle().apply { putString("path", path) })
    }

    /** Whether [source] can be read as JavaScript. Nothing of it runs. */
    suspend fun isJavaScript(context: Context, source: String): Boolean =
        ask(context, "Tara:CheckUserScript", GeckoBundle().apply { putString("code", source) }) == "true"

    /** What [jars] hold on the phone goes; what they hold in private mode, in memory, stays. */
    suspend fun clearOutsidePrivateMode(context: Context, jars: Set<String>) {
        val message = GeckoBundle().apply {
            putStringArray("contextIds", jars.mapNotNull(::engineContextId).toTypedArray())
        }
        ask(context, "Tara:ClearOutsidePrivateMode", message)
    }

    /** The `Cookie` header [url] would get from a page in [dataContext]. Blocks; never on the main thread. */
    fun cookies(url: String, dataContext: String? = null): String? {
        check(Looper.myLooper() != Looper.getMainLooper())
        val answer = CompletableFuture<String?>()
        main.post {
            if (runtime == null) {
                answer.complete(null)
                return@post
            }
            val message = GeckoBundle().apply {
                putString("url", url)
                putJar(dataContext)
            }
            EventDispatcher.getInstance().queryString("Tara:Cookies", message)
                .accept({ answer.complete(it) }, { answer.complete(null) })
        }
        return runCatching { answer.get(COOKIE_TIMEOUT_MS, TimeUnit.MILLISECONDS) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** Where a page with [dataContext] keeps its data. */
    private fun GeckoBundle.putJar(dataContext: String?) {
        putString("contextId", engineContextId(dataContext))
        putBoolean("inPrivate", dataContext != null && Extensions.keepsPrivateApart(GeckoAppShell.getApplicationContext()))
    }

    /** Makes a script known to every page and answers the key pages name it by. */
    internal fun keyOf(code: String): String {
        val key = scriptKeys.getOrPut(code) {
            val digest = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())
            val hex = "0123456789abcdef"
            buildString(24) {
                for (i in 0 until 12) {
                    val byte = digest[i].toInt() and 0xff
                    append(hex[byte ushr 4])
                    append(hex[byte and 15])
                }
            }
        }
        publishCode(key, code)
        return key
    }

    internal fun publishCode(key: String, code: String) {
        if (sentCode.add(key)) {
            val message = GeckoBundle().apply {
                putString("key", key)
                putString("code", code)
            }
            if (ready) sendCode(message) else unsentCode += message
        }
    }

    internal fun forgetUserScript(key: String) {
        if (!sentCode.remove(key)) return
        if (!ready) {
            unsentCode.removeAll { it.getString("key") == key }
            return
        }
        sendCode(GeckoBundle().apply { putString("key", key) })
    }

    private fun sendCode(message: GeckoBundle) = EventDispatcher.getInstance().dispatch("Tara:Code", message)
}
