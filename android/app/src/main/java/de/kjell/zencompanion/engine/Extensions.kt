package de.kjell.zencompanion.engine

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import de.kjell.zencompanion.R
import de.kjell.zencompanion.ui.screens.hasValidatedNetwork
import java.io.File
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.BundleEventListener
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtension.DisabledFlags
import org.mozilla.geckoview.WebExtension.SignedStateFlags
import org.mozilla.geckoview.WebExtensionController

/** An extension the reader added, as it is right now. */
class Extension(
    internal val engine: WebExtension,
    val icon: Bitmap?,
) {
    private val data = engine.metaData
    val id: String = engine.id
    val name: String = data.name?.takeIf { it.isNotBlank() } ?: id
    val version: String = data.version
    val description: String? = data.description?.takeIf { it.isNotBlank() }
    val developer: String? = data.creatorName?.takeIf { it.isNotBlank() }

    /** Whether it runs. The engine's own "enabled" can be left over from an app that was ended. */
    val isOn: Boolean = isRunning(data.baseUrl)

    /** Why it is off for another reason than the reader's own choice. */
    @StringRes
    val offReason: Int? = offReason(data.disabledFlags, enabled = data.enabled, running = isOn)

    /** The reader loaded this version from a file of their own. */
    val isLocal: Boolean = isLocal(data.downloadUrl)

    /** Mozilla's signature is missing: the reader's own word was enough. */
    val isUnsigned: Boolean = isUnsigned(data.signedState)

    /** Mozilla blocked it, or this browser cannot run it: there is nothing to switch on. */
    val canTurnOn: Boolean = canTurnOn(data.disabledFlags)

    /** Where its own pages live. Empty while it is off. */
    val baseUrl: String = data.baseUrl
    val optionsUrl: String? = data.optionsPageUrl?.takeIf { it.isNotEmpty() && isOn }
    val storeUrl: String? = data.amoListingUrl?.takeIf(ExtensionStore::isFrom)

    /** What it has from the start, and keeps for as long as it is on. */
    val requiredPermissions: List<String> = data.requiredPermissions.toList()
    val requiredSites: List<String> = data.requiredOrigins.toList()
    val requiredData: List<String> = data.requiredDataCollectionPermissions.toList()

    /** What the reader may give and take back at any time. */
    val optionalPermissions: List<String> = data.optionalPermissions.toList()
    val grantedPermissions: Set<String> = data.grantedOptionalPermissions.toSet()
    val optionalSites: List<String> = (data.optionalOrigins + data.grantedOptionalOrigins).distinct()
    val grantedSites: Set<String> = data.grantedOptionalOrigins.toSet()
    val optionalData: List<String> = data.optionalDataCollectionPermissions.toList()
    val grantedData: Set<String> = data.grantedOptionalDataCollectionPermissions.toSet()

    companion object {
        /** Only one that runs has an address for its own pages. */
        internal fun isRunning(baseUrl: String?): Boolean = !baseUrl.isNullOrEmpty()

        internal fun isLocal(source: String?): Boolean = source?.startsWith("file:", ignoreCase = true) == true

        internal fun isUnsigned(state: Int): Boolean = state <= SignedStateFlags.MISSING

        @StringRes
        internal fun offReason(flags: Int, enabled: Boolean = false, running: Boolean = false): Int? = when {
            flags and DisabledFlags.BLOCKLIST != 0 -> R.string.extension_off_blocked
            flags and DisabledFlags.SOFT_BLOCKLIST != 0 -> R.string.extension_off_restricted
            flags and DisabledFlags.SIGNATURE != 0 -> R.string.extension_off_unsigned
            flags and DisabledFlags.APP_VERSION != 0 -> R.string.extension_off_incompatible
            enabled && !running -> R.string.extension_off_not_started
            else -> null
        }

        internal fun canTurnOn(flags: Int): Boolean =
            flags and (DisabledFlags.BLOCKLIST or DisabledFlags.SIGNATURE or DisabledFlags.APP_VERSION) == 0
    }
}

/** A question only the reader can answer. It stays until they do. */
class ExtensionQuestion internal constructor(
    val kind: Kind,
    val id: String,
    val name: String,
    val version: String,
    val icon: Bitmap?,
    val permissions: List<String>,
    val sites: List<String>,
    /** Kinds of data the developer says it collects. */
    val data: List<String>,
    /** Adding this one starts the private tabs anew (see [Extensions.keepsPrivateApart]). */
    val restartsPrivateTabs: Boolean,
    /** It comes from a file of the reader's own, not from the store. */
    val isLocal: Boolean,
    /** And Mozilla has not signed it. */
    val isUnsigned: Boolean,
    /** The version it takes the place of, for [Kind.RELOAD]. */
    val replaces: String?,
    private val done: (Boolean) -> Unit,
) {
    enum class Kind { ADD, RELOAD, UPDATE, MORE_ACCESS }

    private var answered = false

    internal fun answer(yes: Boolean) {
        if (answered) return
        answered = true
        done(yes)
    }
}

/** The store's page wants an extension gone. It waits for the reader's word. */
class ExtensionRemoval internal constructor(val extension: Extension, internal val done: (Boolean) -> Unit)

/** Something that ended while the reader may be looking elsewhere. */
sealed interface ExtensionNews {
    data class Added(val id: String, val name: String) : ExtensionNews
    data class Failed(val name: String?, val why: ExtensionFailure) : ExtensionNews
}

/** An extension's small page over the browser, waiting for a view. */
class ExtensionPopup internal constructor(
    val id: String,
    val name: String,
    private val answer: GeckoResult<GeckoSession>,
) {
    private var answered = false

    /** The engine loads the popup into [view], which is open. */
    internal fun showIn(view: PageView) {
        if (answered) return
        answered = true
        answer.complete(view.page)
    }

    internal fun drop() {
        if (answered) return
        answered = true
        answer.complete(null)
    }
}

/** How an extension's last update went. */
enum class ExtensionUpdate { CHECKING, UPDATED, CURRENT, FAILED, NEEDS_APPROVAL }

/** The browser's tabs, for what extensions do with them. Private tabs are none of theirs. */
interface ExtensionTabs {
    /** The normal page the reader is on; null with a private one in front. */
    fun front(): PageView?

    /** Opens a normal tab with the window an extension asked for. It comes to the front only when it may. */
    fun open(window: PendingWindow, active: Boolean)

    /** An extension has [page] load something, or wants the reader to see it. */
    fun update(page: PageView, loads: Boolean, toFront: Boolean)
    fun close(page: PageView): Boolean

    /**
     * A page of an extension, or one about it, in a normal tab of its own. When
     * the extension asks for it, it does not come in front of a private tab.
     */
    fun openPage(url: String, byReader: Boolean = true)

    /** Every tab with a page of an extension that is gone, sleeping ones too. */
    fun closePagesOf(baseUrl: String)

    /** Whether one of its pages is open right now, with what was typed there. */
    fun showsPagesOf(baseUrl: String): Boolean

    /** The store is open in a private tab, and not in the normal one in front. */
    fun usesStorePrivately(): Boolean

    fun hasPrivatePages(): Boolean

    /** The jars of all private tabs, sleeping ones too, and of a private preview. */
    fun privateJars(): Set<String>

    /** Whether [page] belongs to a private tab, so that [renewPrivatePages] replaces it. */
    fun canRenew(page: PageView): Boolean

    /** Every private page gets a new view, and with it a new session. */
    fun renewPrivatePages()
}

/**
 * The extensions the reader adds, from Firefox Add-ons or a file. The engine installs,
 * checks, updates and runs them; here the app answers its questions and gives
 * it tabs. The engine's own built-in part (see [Engine]) never shows up.
 *
 * Main thread only.
 */
object Extensions {
    private const val TAG = "Extensions"
    private const val PREFS = "extensions"
    private const val KEY_APART = "private_apart"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_APPROVAL = "needs_approval"
    private const val CHECK_EVERY_MS = 24 * 60 * 60 * 1000L
    private const val UPDATE_TIMEOUT_MS = 90_000L
    private const val APART_TIMEOUT_MS = 5_000L
    private const val LEAVING_MS = 1_000L
    private const val ICON_PX = 128

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    private val _installed = MutableStateFlow<List<Extension>?>(null)

    /** Null until the engine has said which there are. */
    val installed: StateFlow<List<Extension>?> = _installed.asStateFlow()

    private val _question = MutableStateFlow<ExtensionQuestion?>(null)
    val question: StateFlow<ExtensionQuestion?> = _question.asStateFlow()
    private val waitingQuestions = ArrayDeque<ExtensionQuestion>()

    private val _removal = MutableStateFlow<ExtensionRemoval?>(null)
    val removal: StateFlow<ExtensionRemoval?> = _removal.asStateFlow()

    private val _news = MutableStateFlow<ExtensionNews?>(null)
    val news: StateFlow<ExtensionNews?> = _news.asStateFlow()

    private val _popup = MutableStateFlow<ExtensionPopup?>(null)
    val popup: StateFlow<ExtensionPopup?> = _popup.asStateFlow()

    private val _updates = MutableStateFlow<Map<String, ExtensionUpdate>>(emptyMap())
    val updates: StateFlow<Map<String, ExtensionUpdate>> = _updates.asStateFlow()

    /** Being removed or switched right now, by id. */
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    /** The extensions' process ended too often in a row; the engine no longer starts it by itself. */
    private val _stopped = MutableStateFlow(false)
    val stopped: StateFlow<Boolean> = _stopped.asStateFlow()

    /** Counts up whenever a button's title, badge or state may have changed. */
    private val _actionsVersion = MutableStateFlow(0)
    val actionsVersion: StateFlow<Int> = _actionsVersion.asStateFlow()

    /** A file the reader chose is on its way into the engine. */
    private val _loadingFile = MutableStateFlow(false)
    val loadingFile: StateFlow<Boolean> = _loadingFile.asStateFlow()

    /** That file, and the extension it has to be, if it is to replace one. */
    private var chosenFile: ChosenExtension? = null

    /** One at a time: an update must not end after the file that took its place. */
    private val installing = Mutex()

    private class ChosenExtension(val path: String?, val replaces: String?)

    var tabs: ExtensionTabs? = null

    /** The screens that can show a question; without one the answer is no. */
    private var screens = 0

    private var controller: WebExtensionController? = null
    private var app: Context? = null
    private var apart: Boolean? = null
    private val pages: MutableSet<PageView> = Collections.newSetFromMap(WeakHashMap())

    /** Private pages whose session extensions could reach, still open or about to be. */
    private val exposed: MutableSet<PageView> = Collections.newSetFromMap(WeakHashMap())

    /** The same for a window that was only opened to learn its address. */
    private val exposedWindows = HashSet<GeckoSession>()

    /** Allowed by the reader, and not yet seen in the engine's list nor failed. */
    private val approved = HashSet<String>()

    private var front: PageView? = null
    private val browserActions = HashMap<String, WebExtension.Action>()
    private val pageActions = HashMap<String, WebExtension.Action>()
    private val tabBrowserActions = WeakHashMap<GeckoSession, HashMap<String, WebExtension.Action>>()
    private val tabPageActions = WeakHashMap<GeckoSession, HashMap<String, WebExtension.Action>>()
    private val icons = HashMap<String, Bitmap>()
    private var listing: Job? = null

    /** Updates the reader started: only those may ask for more access. */
    private val asking = HashSet<String>()

    // Start

    internal fun start(context: Context, runtime: GeckoRuntime) {
        app = context.applicationContext
        // Settled for as long as the app runs, whatever the note says later.
        keepsPrivateApart(context)
        val started = runtime.webExtensionController
        controller = started
        started.promptDelegate = Questions
        started.setAddonManagerDelegate(Changes)
        EventDispatcher.getInstance().registerUiThreadListener(
            BundleEventListener { _, message, callback ->
                askToRemove(message.getString("id").orEmpty()) { callback?.sendSuccess(it) }
            },
            "Tara:RemoveExtension",
        )
        started.setExtensionProcessDelegate(
            object : WebExtensionController.ExtensionProcessDelegate {
                override fun onDisabledProcessSpawning() {
                    _stopped.value = true
                }
            },
        )
        Engine.whenReady(context) {
            scope.launch {
                // Without the list nothing can be managed: asked again when it does not come.
                for (wait in listOf(0L, 1_000L, 5_000L, 20_000L)) {
                    if (_installed.value != null) break
                    delay(wait)
                    refresh().join()
                }
                // Not the end of that one listing: an extension getting ready starts another in its place.
                _installed.filterNotNull().first()
                updateIfDue()
            }
        }
    }

    private fun prefs(): SharedPreferences? = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Private tabs

    /**
     * Whether a private page's session is one of the engine's own private
     * mode, which every part of the engine keeps extensions out of. A jar of
     * its own alone would not do that. Only once extensions are in use: such a
     * page forgets its sign-ins as soon as it goes to sleep.
     */
    fun keepsPrivateApart(context: Context): Boolean = apart
        ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_APART, false).also { apart = it }

    private fun remembersApart() = prefs()?.getBoolean(KEY_APART, false) == true

    /** Written before anything is installed: the app can end at any moment. */
    private fun rememberApart(on: Boolean): Boolean {
        val prefs = prefs() ?: return false
        return prefs.edit().putBoolean(KEY_APART, on).commit()
    }

    internal fun watchExposed(page: PageView) {
        exposed += page
    }

    internal fun watchExposed(window: GeckoSession) {
        exposedWindows += window
    }

    internal fun windowClosed(window: GeckoSession) {
        exposedWindows -= window
    }

    /** From here on no extension reaches a private page. False when one would not let go in time. */
    private suspend fun keepPrivateApart(beforeAdding: Boolean): Boolean {
        // One that no tab holds, such as the sign-in page, cannot be built anew.
        // Seen before any tab has lost something for nothing.
        val replaceable = !beforeAdding || withTimeoutOrNull(LEAVING_MS) {
            while (exposed.any { isReachable(it) && tabs?.canRenew(it) != true }) delay(50)
            true
        } == true
        if (!replaceable || !rememberApart(true)) return false
        apart = true
        if (exposed.any(::isReachable)) tabs?.renewPrivatePages()
        return withTimeoutOrNull(APART_TIMEOUT_MS) {
            while (exposed.any(::isReachable) || exposedWindows.isNotEmpty()) {
                // One the engine has yet to open is waited for, or it would open afterwards.
                exposedWindows.filter { it.isOpen }.forEach {
                    it.close()
                    exposedWindows -= it
                }
                delay(50)
            }
            true
        } == true
    }

    private fun isReachable(page: PageView) = !page.isDestroyed || page.page.isOpen

    // The list

    private fun refresh(): Job {
        listing?.cancel()
        return scope.launch {
            // Without an answer the list stays what it was, unknown if need be.
            val all = orNull { controller?.list()?.await() } ?: return@launch
            val own = all.filter { !it.isBuiltIn }
            // The note was lost, the extensions were not.
            if (own.isNotEmpty() && (apart != true || !remembersApart())) scope.launch { keepPrivateApart(beforeAdding = false) }
            approved -= own.map { it.id }.toSet()
            own.forEach(::connect)
            _installed.value = own.map { Extension(it, iconOf(it)) }.sortedBy { it.name.lowercase() }
            val ids = own.map { it.id }.toSet()
            browserActions.keys.retainAll(ids)
            pageActions.keys.retainAll(ids)
            _updates.update { known -> known.filterKeys { it in ids } }
            val approval = needApproval()
            if (!ids.containsAll(approval)) rememberApproval(approval intersect ids)
            (approval intersect ids).forEach { id ->
                if (_updates.value[id] == null) report(id, ExtensionUpdate.NEEDS_APPROVAL)
            }
            _actionsVersion.update { it + 1 }
            // From the next start on private tabs keep their sign-ins again. Only
            // the engine's own word counts, and not while one is on its way.
            if (own.isEmpty() && approved.isEmpty() && remembersApart() && forgetsEarlierSignIns() && approved.isEmpty()) {
                rememberApart(false)
            }
        }.also { listing = it }
    }

    /** Until the list is up to date: another change may have started it anew. */
    private suspend fun listed() {
        do {
            val current = listing
            current?.join()
        } while (listing !== current)
    }

    /**
     * What private tabs kept on the phone before the first extension came. The
     * reader was told it is lost, and it would be back from the next start on.
     */
    private suspend fun forgetsEarlierSignIns(): Boolean {
        val context = app ?: return false
        val jars = tabs?.privateJars() ?: return false
        return orNull { Engine.clearOutsidePrivateMode(context, jars) } != null
    }

    private suspend fun iconOf(extension: WebExtension): Bitmap? {
        val key = extension.id + "|" + extension.metaData.version
        icons[key]?.let { return it }
        // A missing picture must not hold up the list.
        val icon = withTimeoutOrNull(2_000) {
            orNull { extension.metaData.icon.getBitmap(ICON_PX).await() }
        }
        return icon?.also { icons[key] = it }
    }

    private fun connect(extension: WebExtension) {
        extension.setActionDelegate(Buttons(null))
        extension.tabDelegate = NewTabs
        pages.forEach { connect(it, extension) }
    }

    private fun connect(page: PageView, extension: WebExtension) {
        page.page.webExtensionController.setActionDelegate(extension, Buttons(page.page))
        page.page.webExtensionController.setTabDelegate(extension, TabChanges(page))
    }

    /** A normal page extensions work with. */
    internal fun attach(page: PageView) {
        if (page.dataContext != null) return
        pages += page
        _installed.value.orEmpty().forEach { connect(page, it.engine) }
    }

    internal fun detach(page: PageView) {
        pages -= page
        tabBrowserActions -= page.page
        tabPageActions -= page.page
        if (front === page) front = null
    }

    /**
     * Tells extensions which tab is in front. With a private one there, none
     * changes: they keep to the normal tab the reader was on last.
     */
    fun frontChanged() {
        val now = tabs?.front()?.takeIf { it.dataContext == null && !it.isDestroyed } ?: return
        if (now === front) return
        val controller = controller ?: return
        front?.takeIf { it.page.isOpen }?.let { controller.setTabActive(it.page, false) }
        front = now
        now.onceOpen { if (front === now) controller.setTabActive(now.page, true) }
        _actionsVersion.update { it + 1 }
    }

    // Adding

    /** The reader's answer to the question on screen. */
    fun answer(question: ExtensionQuestion, yes: Boolean) {
        question.answer(yes)
        waitingQuestions.remove(question)
        if (_question.value === question) _question.value = waitingQuestions.removeFirstOrNull()
    }

    private fun ask(question: ExtensionQuestion) {
        when {
            screens == 0 -> question.answer(false)
            _question.value == null -> _question.value = question
            else -> waitingQuestions += question
        }
    }

    fun screenAppeared() {
        screens++
    }

    fun screenLeft() {
        screens--
    }

    fun newsSeen() {
        _news.value = null
    }

    /**
     * Adds the extension in a file the reader chose, by the same way as one from
     * the store, but it needs no signature by Mozilla: the question says so.
     * With [replaces], an id, it has to be that very extension again.
     */
    fun loadFile(file: Uri, replaces: String? = null) {
        val context = app ?: return
        val controller = controller ?: return
        if (_loadingFile.value || replaces != null && replaces in _busy.value) return
        _loadingFile.value = true
        // Not removed or switched meanwhile: the file would bring it back.
        if (replaces != null) {
            _busy.update { it + replaces }
            report(replaces, null)
        }
        ChosenFiles.open(context, listOf(file)) { opened ->
            scope.launch {
                try {
                    val copy = opened.singleOrNull()?.path
                        ?.let { withContext(Dispatchers.IO) { ExtensionFile.prepare(File(it), ChosenFiles.place(context)) } }
                        ?.let(Uri::fromFile)
                    if (copy == null) {
                        _news.value = ExtensionNews.Failed(null, ExtensionFailure.BROKEN)
                        return@launch
                    }
                    Engine.chosenExtension(context, copy.path)
                    chosenFile = ChosenExtension(copy.path, replaces)
                    var known = emptyList<String>()
                    // An update that hangs must not hold the file up for good.
                    val isFree = withTimeoutOrNull(UPDATE_TIMEOUT_MS) {
                        while (!installing.tryLock()) delay(100)
                        true
                    }
                    if (isFree == null) {
                        _news.value = ExtensionNews.Failed(null, ExtensionFailure.TIMEOUT)
                        return@launch
                    }
                    val added = try {
                        known = _installed.value.orEmpty().map { it.id }
                        controller.install(
                            copy.toString(),
                            WebExtensionController.INSTALLATION_METHOD_FROM_FILE,
                        ).await().also {
                            refresh()
                            listed()
                        }
                    } finally {
                        installing.unlock()
                    }
                    // A new one has its own news; this one has its row to say so.
                    if (added != null && added.id in known) report(added.id, ExtensionUpdate.UPDATED)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val why = (e as? WebExtension.InstallException)?.let { ExtensionFailure.of(it.code) }
                    // Mostly the engine has said so already, with the name.
                    if ((why != null || e !is WebExtension.InstallException) && _news.value == null) {
                        _news.value = ExtensionNews.Failed(null, why ?: ExtensionFailure.OTHER)
                    }
                } finally {
                    chosenFile = null
                    orNull { Engine.chosenExtension(context, null) }
                    _loadingFile.value = false
                    if (replaces != null) _busy.update { it - replaces }
                }
            }
        }
    }

    private object Questions : WebExtensionController.PromptDelegate {
        override fun onInstallPromptRequest(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<WebExtension.PermissionPromptResponse> {
            val answer = GeckoResult<WebExtension.PermissionPromptResponse>()
            // Never in private tabs, and no reports about how it is used.
            fun reply(yes: Boolean) = answer.complete(WebExtension.PermissionPromptResponse(yes, false, false))
            fun refuse(why: ExtensionFailure) {
                _news.value = ExtensionNews.Failed(extension.metaData.name, why)
                reply(false)
            }
            val chosen = chosenFile?.takeIf { it.path != null && it.path == localPath(extension.location) }
            if (chosen == null && !ExtensionStore.isFrom(extension.location)) {
                refuse(ExtensionFailure.NOT_FROM_STORE)
                return answer
            }
            // It would take the place of the app's own part of the engine.
            if (extension.id == Engine.EXTENSION_ID) {
                refuse(ExtensionFailure.BROKEN)
                return answer
            }
            if (chosen?.replaces != null && chosen.replaces != extension.id) {
                refuse(ExtensionFailure.OTHER_EXTENSION)
                return answer
            }
            // The first one builds private tabs anew, and the engine gives up
            // what a tab was installing once that tab is gone.
            if (chosen == null && apart != true && tabs?.usesStorePrivately() == true) {
                refuse(ExtensionFailure.PRIVATE_STORE)
                return answer
            }
            val known = _installed.value.orEmpty().firstOrNull { chosen != null && it.id == extension.id }
            val kind = if (known == null) ExtensionQuestion.Kind.ADD else ExtensionQuestion.Kind.RELOAD
            question(
                kind,
                extension,
                permissions,
                origins,
                dataCollectionPermissions,
                isLocal = chosen != null,
                replaces = known?.version,
            ) { yes ->
                if (!yes) {
                    reply(false)
                } else {
                    scope.launch {
                        approved += extension.id
                        if (keepPrivateApart(beforeAdding = true)) {
                            reply(true)
                        } else {
                            approved -= extension.id
                            refuse(ExtensionFailure.PRIVATE_TABS)
                            refresh()
                        }
                    }
                }
            }
            return answer
        }

        override fun onUpdatePrompt(
            extension: WebExtension,
            newPermissions: Array<String>,
            newOrigins: Array<String>,
            newDataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny> {
            // An update on its own never brings more access along.
            needsApproval(extension.id, true)
            if (extension.id !in asking) return GeckoResult.deny()
            val answer = GeckoResult<AllowOrDeny>()
            question(ExtensionQuestion.Kind.UPDATE, extension, newPermissions, newOrigins, newDataCollectionPermissions) { yes ->
                if (yes) needsApproval(extension.id, false)
                answer.complete(if (yes) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
            }
            return answer
        }

        override fun onOptionalPrompt(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny> {
            val answer = GeckoResult<AllowOrDeny>()
            question(ExtensionQuestion.Kind.MORE_ACCESS, extension, permissions, origins, dataCollectionPermissions) { yes ->
                answer.complete(if (yes) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
            }
            return answer
        }

        private fun question(
            kind: ExtensionQuestion.Kind,
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            data: Array<String>,
            isLocal: Boolean = false,
            replaces: String? = null,
            done: (Boolean) -> Unit,
        ) {
            scope.launch {
                ask(
                    ExtensionQuestion(
                        kind = kind,
                        id = extension.id,
                        name = extension.metaData.name ?: extension.id,
                        version = extension.metaData.version,
                        icon = iconOf(extension),
                        permissions = permissions.toList(),
                        sites = origins.toList(),
                        data = data.filter { it != "none" },
                        restartsPrivateTabs = kind == ExtensionQuestion.Kind.ADD &&
                            apart != true && tabs?.hasPrivatePages() == true,
                        isLocal = isLocal,
                        isUnsigned = isLocal && Extension.isUnsigned(extension.metaData.signedState),
                        replaces = replaces,
                        done = done,
                    ),
                )
            }
        }
    }

    private object Changes : WebExtensionController.AddonManagerDelegate {
        override fun onInstalled(extension: WebExtension) {
            if (extension.isBuiltIn) return
            val isNew = _installed.value.orEmpty().none { it.id == extension.id }
            needsApproval(extension.id, false)
            refresh()
            // An update that took longer than the app waited for it.
            if (_updates.value[extension.id] == ExtensionUpdate.FAILED) report(extension.id, ExtensionUpdate.UPDATED)
            if (!isNew) return
            scope.launch {
                // Its settings are one tap away from the news, so the list has to know it by then.
                listed()
                _news.value = ExtensionNews.Added(extension.id, extension.metaData.name ?: extension.id)
            }
        }

        override fun onInstallationFailed(extension: WebExtension?, exception: WebExtension.InstallException) {
            val id = extension?.id ?: exception.extensionId
            if (id != null && approved.remove(id)) refresh()
            // An update says so where it was started.
            if (id != null && _updates.value[id] == ExtensionUpdate.CHECKING) return
            val why = ExtensionFailure.of(exception.code) ?: return
            _news.value = ExtensionNews.Failed(extension?.metaData?.name ?: exception.extensionName, why)
        }

        override fun onReady(extension: WebExtension) = changed(extension)
        override fun onEnabled(extension: WebExtension) = changed(extension)
        override fun onDisabled(extension: WebExtension) = changed(extension)
        override fun onUninstalled(extension: WebExtension) {
            _installed.value.orEmpty().firstOrNull { it.id == extension.id }?.let(::forget)
            changed(extension)
        }

        override fun onOptionalPermissionsChanged(extension: WebExtension) = changed(extension)

        private fun changed(extension: WebExtension) {
            if (!extension.isBuiltIn) refresh()
        }
    }

    // Managing

    private fun change(
        extension: Extension,
        done: (Boolean) -> Unit = {},
        work: suspend WebExtensionController.() -> Unit,
    ) {
        val controller = controller
        if (controller == null || extension.id in _busy.value) return done(false)
        _busy.update { it + extension.id }
        scope.launch {
            var worked = false
            try {
                controller.work()
                worked = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Changing ${extension.id}", e)
                _news.value = ExtensionNews.Failed(extension.name, ExtensionFailure.OTHER)
            } finally {
                _busy.update { it - extension.id }
                refresh()
                done(worked)
            }
        }
    }

    fun turn(extension: Extension, on: Boolean) = change(extension) {
        if (!on) closePopup(extension.id)
        Engine.turnExtension(checkNotNull(app), extension.id, on)
    }

    /** The extension goes with everything it stored, and its own pages with it. */
    fun remove(extension: Extension, done: (Boolean) -> Unit = {}) = change(extension, done) {
        closePopup(extension.id)
        uninstall(extension.engine).await()
        forget(extension)
    }

    private fun forget(extension: Extension) {
        closePopup(extension.id)
        if (extension.baseUrl.isNotEmpty()) tabs?.closePagesOf(extension.baseUrl)
        needsApproval(extension.id, false)
        icons.keys.removeAll { it.startsWith(extension.id + "|") }
    }

    private fun askToRemove(id: String, done: (Boolean) -> Unit) {
        val extension = _installed.value.orEmpty().firstOrNull { it.id == id }
        if (extension == null || screens == 0 || _removal.value != null) return done(false)
        _removal.value = ExtensionRemoval(extension, done)
    }

    /** The reader's answer to the store's wish. */
    fun answer(removal: ExtensionRemoval, yes: Boolean) {
        if (_removal.value !== removal) return
        _removal.value = null
        if (yes) remove(removal.extension, removal.done) else removal.done(false)
    }

    fun allowPermission(extension: Extension, permission: String, allowed: Boolean) =
        allow(extension, allowed, permissions = arrayOf(permission))

    fun allowSites(extension: Extension, sites: List<String>, allowed: Boolean) =
        allow(extension, allowed, sites = sites.toTypedArray())

    fun allowData(extension: Extension, kind: String, allowed: Boolean) =
        allow(extension, allowed, data = arrayOf(kind))

    private fun allow(
        extension: Extension,
        allowed: Boolean,
        permissions: Array<String> = emptyArray(),
        sites: Array<String> = emptyArray(),
        data: Array<String> = emptyArray(),
    ) = change(extension) {
        if (allowed) {
            addOptionalPermissions(extension.id, permissions, sites, data).await()
        } else {
            removeOptionalPermissions(extension.id, permissions, sites, data).await()
        }
    }

    /** Lets the extensions' process run again. */
    fun restart() {
        controller?.enableExtensionProcessSpawning()
        _stopped.value = false
    }

    // Updates

    /**
     * Once a day at most, for the ones that are on. One from a file stays what
     * the reader chose: a version from elsewhere never takes its place.
     */
    fun updateIfDue() {
        val prefs = prefs() ?: return
        // An update starts the extension anew, and its open pages with it: a
        // script being written there must not go because a day has passed.
        val on = _installed.value.orEmpty().filter { it.isOn && !it.isLocal && !isInUse(it) }
        if (on.isEmpty() || !isOnline()) return
        val now = System.currentTimeMillis()
        // A clock set back must not stop updates for good.
        if (now - prefs.getLong(KEY_CHECKED_AT, 0) in 0 until CHECK_EVERY_MS) return
        prefs.edit { putLong(KEY_CHECKED_AT, now) }
        scope.launch {
            // Looked at again for each: a page may have been opened during the one before.
            on.forEach { if (!isInUse(it)) update(it, asks = false, quiet = true) }
        }
    }

    private fun isInUse(extension: Extension) = _popup.value?.id == extension.id ||
        extension.baseUrl.isNotEmpty() && tabs?.showsPagesOf(extension.baseUrl) == true

    private fun isOnline() = hasValidatedNetwork(app?.getSystemService(ConnectivityManager::class.java))

    /** The reader wants to know now: every one from the store is looked up, and what needs more access is only marked. */
    fun checkForUpdates() {
        scope.launch { _installed.value.orEmpty().forEach { update(it, asks = false, quiet = false) } }
    }

    /** One extension's update, with the question about new access where there is one. */
    fun reviewUpdate(extension: Extension) {
        scope.launch { update(extension, asks = true, quiet = false) }
    }

    private suspend fun update(extension: Extension, asks: Boolean, quiet: Boolean) {
        val controller = controller ?: return
        val id = extension.id
        if (extension.isLocal) return
        if (_updates.value[id] == ExtensionUpdate.CHECKING) return
        val before = _updates.value[id]
        // The engine takes a store it cannot reach for one without news.
        if (!isOnline()) {
            if (!quiet) report(id, outcomeFor(id, asks, ExtensionUpdate.FAILED))
            return
        }
        report(id, ExtensionUpdate.CHECKING)
        if (asks) asking += id
        val found = installing.withLock {
            // Meanwhile removed, or replaced by a file of the reader's own.
            val current = _installed.value.orEmpty().firstOrNull { it.id == id }
            if (current == null || current.isLocal) {
                asking -= id
                report(id, null)
                return
            }
            try {
                val result = controller.update(current.engine)
                // The reader may take their time over the question, the network may not.
                val updated = if (asks) result.await() else withTimeout(UPDATE_TIMEOUT_MS) { result.await() }
                if (updated != null) ExtensionUpdate.UPDATED else ExtensionUpdate.CURRENT
            } catch (_: TimeoutCancellationException) {
                ExtensionUpdate.FAILED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id in needApproval()) ExtensionUpdate.NEEDS_APPROVAL else ExtensionUpdate.FAILED
            } finally {
                asking -= id
            }
        }
        // Looked at in person and no longer there: the maker took it back.
        if (asks && found == ExtensionUpdate.CURRENT) needsApproval(id, false)
        val outcome = outcomeFor(id, asks, found)
        report(
            id,
            when {
                !quiet || outcome == ExtensionUpdate.NEEDS_APPROVAL -> outcome
                // Tried again tomorrow, without a word.
                outcome == ExtensionUpdate.FAILED -> before
                else -> null
            },
        )
        if (outcome == ExtensionUpdate.UPDATED) refresh()
    }

    /** An update known to wait still waits when a later look at the store fails or brings nothing. */
    private fun outcomeFor(id: String, asks: Boolean, found: ExtensionUpdate) =
        if (!asks && found != ExtensionUpdate.UPDATED && id in needApproval()) ExtensionUpdate.NEEDS_APPROVAL else found

    private fun report(id: String, state: ExtensionUpdate?) =
        _updates.update {
            // One that was removed meanwhile has nothing to report.
            val gone = _installed.value?.none { extension -> extension.id == id } == true
            if (state == null || gone) it - id else it + (id to state)
        }

    private fun needApproval(): Set<String> = prefs()?.getStringSet(KEY_APPROVAL, null).orEmpty().toSet()

    private fun rememberApproval(ids: Set<String>) {
        prefs()?.edit { putStringSet(KEY_APPROVAL, ids) }
    }

    private fun needsApproval(id: String, needs: Boolean) {
        val now = needApproval()
        if (needs != (id in now)) rememberApproval(if (needs) now + id else now - id)
    }

    // Buttons and popups

    /** What an extension's button shows for [page] right now; null when it has none there. */
    fun buttonOf(extension: Extension, page: PageView?): WebExtension.Action? {
        val session = page?.page
        fun pick(
            all: Map<String, WebExtension.Action>,
            ofTab: Map<GeckoSession, Map<String, WebExtension.Action>>,
        ): WebExtension.Action? {
            val general = all[extension.id]
            val here = session?.let(ofTab::get)?.get(extension.id)
            return if (here != null && general != null) here.withDefault(general) else here ?: general
        }
        return pick(browserActions, tabBrowserActions)
            ?: pick(pageActions, tabPageActions)?.takeIf { it.enabled == true }
    }

    private class Buttons(private val session: GeckoSession?) : WebExtension.ActionDelegate {
        override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) =
            keep(browserActions, tabBrowserActions, extension, action)

        override fun onPageAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) =
            keep(pageActions, tabPageActions, extension, action)

        private fun keep(
            all: HashMap<String, WebExtension.Action>,
            ofTab: WeakHashMap<GeckoSession, HashMap<String, WebExtension.Action>>,
            extension: WebExtension,
            action: WebExtension.Action,
        ) {
            val store = if (session == null) all else ofTab.getOrPut(session) { HashMap() }
            store[extension.id] = action
            _actionsVersion.update { it + 1 }
        }

        override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action) = popup(extension)

        override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action) =
            // Opened by the extension itself: not over a private page, and not over another popup.
            if (tabs?.front() == null || _popup.value != null) null else popup(extension)

        private fun popup(extension: WebExtension): GeckoResult<GeckoSession>? {
            if (screens == 0) return null
            _popup.value?.drop()
            val answer = GeckoResult<GeckoSession>()
            _popup.value = ExtensionPopup(extension.id, extension.metaData.name ?: extension.id, answer)
            return answer
        }
    }

    /** The view of [popup] is gone, with what the engine showed in it. */
    internal fun popupReleased(popup: ExtensionPopup) {
        popup.drop()
        if (_popup.value === popup) _popup.value = null
    }

    fun closePopup(id: String? = null) {
        val open = _popup.value ?: return
        if (id != null && open.id != id) return
        open.drop()
        _popup.value = null
    }

    // Tabs

    private object NewTabs : WebExtension.TabDelegate {
        override fun onNewTab(source: WebExtension, details: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
            val tabs = tabs ?: return null
            val answer = GeckoResult<GeckoSession>()
            closePopup(source.id)
            // The engine loads the address itself once the tab is there.
            tabs.open(
                PendingWindow(url = null, hasGesture = true, dataContext = null, inPrivateMode = false, answer = answer),
                active = details.active != false,
            )
            return answer
        }

        override fun onOpenOptionsPage(source: WebExtension) {
            closePopup(source.id)
            source.metaData.optionsPageUrl?.let { tabs?.openPage(it, byReader = false) }
        }
    }

    private class TabChanges(page: PageView) : WebExtension.SessionTabDelegate {
        private val page = WeakReference(page)

        override fun onCloseTab(source: WebExtension?, session: GeckoSession): GeckoResult<AllowOrDeny> =
            if (page.get()?.let { tabs?.close(it) } == true) GeckoResult.allow() else GeckoResult.deny()

        override fun onUpdateTab(
            extension: WebExtension,
            session: GeckoSession,
            details: WebExtension.UpdateTabDetails,
        ): GeckoResult<AllowOrDeny> {
            val page = page.get() ?: return GeckoResult.deny()
            tabs?.update(page, loads = details.url != null, toFront = details.active == true)
            return GeckoResult.allow()
        }
    }

    /** The name of the extension a `moz-extension://` address belongs to. */
    fun nameAt(url: String): String? {
        if (!isExtensionPage(url)) return null
        return _installed.value.orEmpty().firstOrNull { it.baseUrl.isNotEmpty() && url.startsWith(it.baseUrl) }?.name
    }

    fun isExtensionPage(url: String?): Boolean = url?.startsWith("moz-extension://", ignoreCase = true) == true
}

/** What [work] gives, or null when it fails. Being cancelled is no failure: the caller ends with it. */
internal suspend fun <T> orNull(work: suspend () -> T?): T? = try {
    work()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** Waits for the engine's answer. */
internal suspend fun <T> GeckoResult<T>.await(): T? = suspendCancellableCoroutine { continuation ->
    accept(
        { if (continuation.isActive) continuation.resume(it) },
        { error ->
            if (continuation.isActive) continuation.resumeWithException(error ?: IllegalStateException("no answer"))
        },
    )
}
