package de.kjell.zencompanion.ui.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPage
import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.ClosedAddress
import de.kjell.zencompanion.data.BrowserSettings
import de.kjell.zencompanion.engine.ExtensionStore
import de.kjell.zencompanion.engine.ExtensionTabs
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.engine.WebViewHistory
import de.kjell.zencompanion.engine.PendingWindow
import de.kjell.zencompanion.data.InMemorySiteTranslationRules
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.SitePermissionStore
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.data.SiteTranslationRules
import de.kjell.zencompanion.data.SiteTranslationRulesStore
import de.kjell.zencompanion.data.historyAddress
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.BrowserRepository
import de.kjell.zencompanion.ui.browser.translation.GeckoPageTranslation
import de.kjell.zencompanion.ui.browser.translation.PageTranslator
import de.kjell.zencompanion.ui.components.openURLInApp
import de.kjell.zencompanion.ui.screens.MovablePageView
import de.kjell.zencompanion.ui.screens.pageHost
import de.kjell.zencompanion.util.PageTitle
import de.kjell.zencompanion.util.moveOver
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

private const val TITLE_LOOKUP_MS = 1_000L

/** Pictures a hair off a card's shape are of it: the page and its card are cut alike. */
private const val PICTURE_SHAPE_TOLERANCE = 0.03f

/** Whether a picture of [width]×[height] is of the shape [otherWidth]×[otherHeight]. */
internal fun pictureMatches(width: Float, height: Float, otherWidth: Float, otherHeight: Float): Boolean {
    if (width <= 0f || height <= 0f || otherWidth <= 0f || otherHeight <= 0f) return false
    return abs(width / height - otherWidth / otherHeight) <= PICTURE_SHAPE_TOLERANCE
}

/**
 * Whether every one of [pixels] is [colour]: a page asked for its picture
 * before it has drawn since it changed size gives one flat field, white over
 * all of it. That is not the page and must never replace a picture of it.
 */
internal fun pictureIsFlat(pixels: IntArray, colour: Int): Boolean = pixels.all { it == colour }

/**
 * A tapped link to an app's site, offered to the reader once "Ask before
 * opening apps" is on: the window it opens shows the question, so the page
 * that replaces the current one is where the reader sees it.
 */
data class AppOffer(val label: String?, val url: Uri)

/** A long article takes longer to extract than a title to look up. */
private const val READER_EXTRACTION_MS = 5_000L

/**
 * The live side of one open page: its chrome state, its blocking and, while it
 * is awake, its page view. Survives the Activity, so a theme change or a rotation
 * only rebuilds the page view from [history].
 */
class PageSession(
    val id: String,
    val viewModel: MiniBrowserViewModel,
    /** The address a page without history loads when it first gets a page view. */
    val startUrl: String,
    translationFactory: GeckoPageTranslation,
    /** The pages' scope: a translation outlives a rotation, like the page. */
    translationScope: CoroutineScope,
    /**
     * Whether this page's tab is the active one. The download question is only
     * shown on the page on screen, so it is asked when the run would claim the
     * pair; [PageSession.onScreen] says nothing covers its view then.
     */
    internal var isActive: () -> Boolean = { true },
) {
    private val main = Handler(Looper.getMainLooper())
    val blocker: PageBlocker = run {
        lateinit var created: PageBlocker
        created = PageBlocker { generation, count ->
            main.post { if (generation == created.generation) viewModel.onBlockedCountChange(count) }
        }
        created
    }

    var pageView by mutableStateOf<PageView?>(null)
    /** Keeps the view above while it moves from a preview into the browser. */
    internal var viewHolder: MovablePageView? = null
    /**
     * The page's view is on screen: its tab is active and the tab overview is
     * closed. The active page stays composed behind the overview, so being the
     * active tab alone does not make the download question showable. The page
     * stack keeps it current; true until the first frame says otherwise.
     */
    @Volatile
    var onScreen: Boolean = true
    /**
     * This page's translation. Alive as long as the page, so a rotation or a
     * sleeping page keeps what it was translated into.
     */
    val translation: PageTranslator = translationFactory.translator(
        translationScope,
        { pageView },
        isActive = { isActive() },
        // The claim point reads both: the tab has to be active and the page
        // itself uncovered, since the overview or the reader can open while
        // preparing. The same reader-aware condition guards the dialog.
        isVisible = { onScreen && viewModel.state.value.readerArticle == null },
        // A request that waited behind an undo is replayed only while the
        // site still allows it; another tab may have marked it Never.
        currentSiteRule = {
            val url = pageView?.url ?: viewModel.state.value.currentUrl
            pageHost(url)?.let(translationRules::rule) ?: SiteTranslationRule.DEFAULT
        },
        // The page's host, private or not: the tab remembers the site it
        // translated, and that memory is its own, never written down.
        siteHost = { pageHost(pageView?.url ?: viewModel.state.value.currentUrl) },
        // Find looks for matches everywhere, so a run has to cover the whole
        // page while the bar is up, not only what is on screen.
        isFinding = { viewModel.state.value.findVisible },
    )
    /** The page as it last looked, for the overview. */
    var shot by mutableStateOf<ImageBitmap?>(null)
    /**
     * The picture from the screen's other shape. The screen can turn while the
     * page sleeps, and a sleeping page cannot be drawn again; this is what its
     * card showed on the shape it is turning back to.
     */
    var shotAlt: ImageBitmap? = null
    /** Bumped when [shot] is let go, so a load still under way does not bring it back. */
    var shotGeneration = 0
    /**
     * A card out of range asked for its picture to go while the picture was
     * still in memory or on its way to disk. Main thread only.
     */
    var shotDropWanted = false
    /** True when [shot] is the picture on disk, so letting go of it loses nothing. */
    var shotStored = false
    /** The pictures still to be taken after a load. */
    var laterShots: Job? = null
    /** Bumped each time the page view first draws a new page. */
    var paintCount by mutableIntStateOf(0)
    /** Bumped to reload after a blocking change. */
    var blockingReload by mutableIntStateOf(0)
    /** A crashed renderer takes its page view with it; a new key builds a fresh one. */
    var pageViewGeneration by mutableIntStateOf(0)
    /** Scroll offset to put back after a reload finishes. */
    var reloadScroll: Int? = null
    /** The back and forward list while the page has no page view. */
    var history: String? = null
    /** The address the page was at when [history] was taken. */
    var historyUrl: String? = null
    /** Decides whether the page loads again after its renderer ended. */
    var recovery = RendererRecovery()
    /** A kept page's history file has been read into [history], or never needs to be. */
    var historyLoaded = false

    /** How many page views have taken the history over: one from before has no say in it any more. */
    var historyHandovers = 0
    /** `window.open` waiting for this page's view. */
    var pendingPopup: PendingWindow? = null
    var allowPopupAppRedirect = false
    /**
     * A link chosen while the page slept. It is newer than what the page was
     * showing, so it loads on top of the restored back/forward list (Back then
     * returns to the page the reader left), not in place of it.
     */
    var wakeLoad: String? = null
    /** A new page goes straight into the address field, once. */
    var opensWithSearch = false
    /** A new tab opened from the tab switcher: given up, it leads back there. */
    var openedFromTabSwitcher = false
    /** A window a page opened through `window.open`, not a new-tab search. */
    var openedAsPopup = false
    /** Given up and on its way back to the tab switcher: nothing loads in it anymore. */
    var leavingForTabSwitcher = false
    /**
     * A new page is in its search already, but the keyboard and the sheet wait
     * until its page view stands: building it would stop them halfway.
     */
    var holdsSearch by mutableStateOf(false)
    /** Private: see [OpenPage.privateProfile]. */
    var privateProfile by mutableStateOf<String?>(null)
        private set
    val isPrivate: Boolean get() = privateProfile != null
    /**
     * Whose lock this page goes by: its own, even when a popup shares its
     * opener's profile. A preview goes by the page it came from.
     */
    var lockOwner: String = id
    /** What the private tab lock opens for this page; null when not private. */
    val privateLockId: String? get() = if (isPrivate) lockOwner else null
    /** A private page's answers: its own, in memory only. */
    private var privateAnswers: SitePermissionStore? = null
    /** The same for the page's translation rules. */
    private var privateTranslationRules: SiteTranslationRules? = null

    fun makePrivate(profile: String?) {
        privateProfile = profile
        privateAnswers = null
        privateTranslationRules = null
    }

    /** The phone's answers, or this private page's own. */
    val permissions: SitePermissionStore
        get() = if (isPrivate) privateAnswers ?: SitePermissionStore().also { privateAnswers = it } else SitePermissions
    /**
     * The phone's translation rules, or this private page's own: a private page
     * reads nothing from the saved ones and writes nothing back. The global
     * settings (target language, automatic) still apply to it.
     */
    val translationRules: SiteTranslationRules
        get() = if (isPrivate) {
            privateTranslationRules ?: InMemorySiteTranslationRules().also { privateTranslationRules = it }
        } else {
            SiteTranslationRulesStore
        }
    /** The address last put in the history, so a reload or a wake is no new visit. */
    var lastVisit: String? = null
    /** The page's open questions, oldest first. Shown while it is on screen. */
    val prompts = mutableStateListOf<BrowserPrompt>()

    /** The page view is gone: its questions end with it. */
    fun dismissPrompts() {
        val open = prompts.toList()
        prompts.clear()
        open.forEach(BrowserPrompt::dismiss)
    }

    /**
     * A popup (`target=_blank`, `window.open`) opened inside a preview loads
     * into the preview itself: it has no second page to become. A real web
     * app may pass on the tap's one app-offer window; the preview never does.
     */
    fun openPopupInPlace(popup: PendingWindow, allowAppRedirect: Boolean = false) {
        val view = pageView
        if (view == null) {
            popup.drop()
            return
        }
        if (allowAppRedirect) AppLoadClock.markOffer(view)
        popup.address(view::loadUrl)
    }

    init {
        viewModel.documentTitle = documentTitle@{
            val view = pageView ?: return@documentTitle null
            // A page view destroyed in the meantime never answers, and the pin
            // waiting on it must still save with the title it already has.
            withTimeoutOrNull(TITLE_LOOKUP_MS) {
                suspendCancellableCoroutine { continuation ->
                    view.post {
                        if (!continuation.isActive) return@post
                        view.evaluateJavascript(PageTitle.DOCUMENT_TITLE_SCRIPT) { raw ->
                            if (continuation.isActive) {
                                continuation.resume(PageTitle.pickJsPayload(raw, view.url))
                            }
                        }
                    }
                }
            }
        }
        viewModel.readerPayload = reader@{
            val view = pageView ?: return@reader null
            // Same as the title: a page view destroyed mid-request never answers,
            // and the reader must not stay loading for good.
            withTimeoutOrNull(READER_EXTRACTION_MS) {
                suspendCancellableCoroutine { continuation ->
                    view.post {
                        if (!continuation.isActive) return@post
                        view.evaluateJavascript(ReaderExtractor.jsonScript) { raw ->
                            if (!continuation.isActive) return@evaluateJavascript
                            val payload = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
                            continuation.resume(payload)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What a preview was opened from. A tab in the spaces opens as a page; a link
 * long-pressed in a page takes over that page instead.
 */
sealed interface PeekOrigin {
    data object Space : PeekOrigin
    data class Link(val session: PageSession) : PeekOrigin
}

/**
 * The open pages' views and chrome state, on top of [store].
 *
 * The pages live here and not in the browser screen, so they outlast it, the
 * way tabs outlast a browser window. Only
 * the most recently used pages hold a page view, listed in [live]; the others
 * sleep with their history and wake when they are shown.
 */
class BrowserPages(
    private val context: Context,
    val store: OpenPagesStore,
    private val repository: BrowserRepository,
    /**
     * These pages are the link sheet's, not tabs. Nothing here is private, and
     * the tabs' own website data is not theirs to clear.
     */
    val isLinkSheet: Boolean = false,
) {
    private val sessions = HashMap<String, PageSession>()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One translation per page, built here so its engine loads once. */
    private val translationFactory = GeckoPageTranslation(context)

    /**
     * Translation runs with the pages, not the screen: a rotation does not stop
     * it. Made on first use, so pages that never translate never touch Main.
     */
    private val translationScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    /** One write at a time, so two can't share a temp file or outrun a delete. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** The sessions that hold a page view, the one on screen included. */
    val live = mutableStateListOf<PageSession>()

    /** Most recently used last; decides which page view goes next. */
    private val recent = ArrayList<PageSession>()

    /** The session on screen. Compose state, so a swipe can end in one frame. */
    var active by mutableStateOf<PageSession?>(null)
        private set

    /**
     * A tab from a space, floating over the spaces as a preview instead of
     * opening. It is not an open page: it never enters [store], never appears
     * in the tab switcher and is never saved, so it either goes or becomes a
     * real page.
     */
    var peek by mutableStateOf<PageSession?>(null)
        private set

    /** Where the preview came from, so its controls know what opening means. */
    var peekOrigin by mutableStateOf<PeekOrigin?>(null)
        private set

    /**
     * Where the finger held the link that raised the preview, in window
     * pixels: the card grows out of it and shrinks back into it.
     */
    var peekAnchor by mutableStateOf<androidx.compose.ui.geometry.Offset?>(null)
        private set

    /**
     * That link raised off its page, when the page could tell where it is: the
     * card starts as exactly this piece of it.
     */
    var peekLift by mutableStateOf<LinkLift?>(null)
        private set

    private var spaces: List<ZenSpaces.ZenSpace> = emptyList()
    private var currentSpaceId: String = ""

    /** Whether the app has an account right now: no pin path runs without one. */
    private var signedIn: Boolean = true

    /** The Settings defaults a page made from now on starts with. */
    private var desktopSiteDefault: Boolean
    private var pageZoomDefault: Float

    /** Told when a page's view goes, so the files it was reading end too. */
    var onPageLeft: ((String) -> Unit)? = null

    init {
        if (!isLinkSheet) {
            PrivateTabLock.onLock = ::silenceLockedPrivatePages
            Extensions.tabs = TabsForExtensions()
        }
        // Read once, here, so a page made during the first composition (the
        // overview's cards) already carries the stored choices; the settings
        // effect only has to follow them from then on.
        val defaults = BrowserDefaults.pageDefaults(
            desktopSite = BrowserSettings.getRequestDesktopSite(context),
            storedZoomPercent = BrowserSettings.getPageZoom(context),
        )
        desktopSiteDefault = defaults.requestsDesktopSite
        pageZoomDefault = defaults.pageZoom
        store.onPageRemoved = { id ->
            live.removeAll { it.id == id }
            recent.removeAll { it.id == id }
            // A closed page's translation ends with it: no engine left holding
            // models for text that can never come.
            sessions.remove(id)?.translation?.reset()
            shotBitmaps.remove(id)
            // A private page takes its website data with it, however it went.
            releasePrivateData()
        }
        if (!isLinkSheet) PrivateBrowsing.startUp(store.privateProfiles())
    }

    /** The account came or went; every page's pin path follows it. */
    fun setSignedIn(signedIn: Boolean) {
        this.signedIn = signedIn
    }

    /**
     * The Settings display defaults for pages opened from now on. Neither
     * reaches a page already open: "Request desktop site" and Page zoom only
     * start a new page. A page keeps its own zoom and desktop choice for its
     * lifetime, and a kept page brings them back after a restart.
     */
    fun updateDisplayDefaults(desktopSite: Boolean, pageZoom: Float) {
        desktopSiteDefault = desktopSite
        pageZoomDefault = pageZoom
    }

    /** The spaces a pin can go to, as the browser opens. */
    fun updateSpaces(spaces: List<ZenSpaces.ZenSpace>, currentSpaceId: String) {
        this.spaces = spaces
        this.currentSpaceId = currentSpaceId
        sessions.values.forEach { it.viewModel.updateSpaces(spaces, currentSpaceId) }
        peek?.viewModel?.updateSpaces(spaces, currentSpaceId)
    }

    fun session(id: String): PageSession? {
        sessions[id]?.let { return it }
        val page = store.page(id) ?: return null
        return makeSession(page).also { sessions[id] = it }
    }

    private fun makeSession(page: OpenPage): PageSession {
        // A kept page comes back at the zoom it was left at; one from a build
        // that saved none starts at the Settings level, as a new page does.
        val zoom = BrowserDefaults.pageZoom(page.zoom, pageZoomDefault)
        // Same for the page's desktop choice: the Settings default only starts
        // a page, so a restart never flips an open page into desktop mode.
        val desktop = BrowserDefaults.pageDesktop(page.desktop, desktopSiteDefault)
        val viewModel = MiniBrowserViewModel(
            repository = repository,
            initialUrl = page.url.ifEmpty { null },
            initialTitle = page.title,
            spaces = spaces,
            currentSpaceId = currentSpaceId,
            isSignedIn = { signedIn },
            initialDesktopSite = desktop,
            initialPageZoom = zoom,
        )
        val id = page.id
        connectToStore(viewModel, page)
        val session = PageSession(
            id,
            viewModel,
            page.url,
            translationFactory,
            translationScope,
            // The download question is only shown on the page on screen.
            isActive = { active?.id == id },
        )
        session.makePrivate(page.privateProfile)
        if (page.isKept) {
            // The history file is read once a page view asks for it ([takeHistory]).
            // Coming back to a page is not visiting it again.
            session.lastVisit = historyAddress(page.url)
        }
        return session
    }

    /** What the page's chrome changes is written down with the page. */
    private fun connectToStore(viewModel: MiniBrowserViewModel, page: OpenPage) {
        val id = page.id
        viewModel.onPageChange = { url, title -> store.update(id, url, title) }
        // The page's zoom stays with it: the menu's own changes are written
        // down, so a restart and a fresh page view bring the same zoom back.
        viewModel.onPageZoomChange = { next -> store.updateZoom(id, next) }
        if (page.zoom == null) store.updateZoom(id, viewModel.state.value.pageZoom)
        // The desktop choice stays with the page the same way.
        viewModel.onPageDesktopChange = { next -> store.updateDesktop(id, next) }
        if (page.desktop == null) store.updateDesktop(id, viewModel.state.value.requestsDesktopSite)
        viewModel.onPinStarted = { store.pinStarted(id) }
    }

    /** Opens a page and puts it on screen. */
    fun open(
        url: String?,
        title: String? = null,
        openedFromSpace: Boolean = false,
        openerId: String? = null,
        popup: PendingWindow? = null,
        appOffer: AppOffer? = null,
        /** A private preview kept as a page stays on the profile it browsed on. */
        profile: String? = null,
        /** False: the page joins beside its opener and the browser slides to it. */
        activates: Boolean = true,
        /** The tab group to open in. */
        groupId: String? = null,
    ): PageSession {
        if (activates) leaveActiveTabScreen()
        // A page opened from a private one is private too, with data of its
        // own. A popup shares its opener's: its sign-in is for that page.
        val openerProfile = openerId?.let(store::page)?.privateProfile
        val privateProfile = profile ?: openerProfile?.let {
            if (popup != null) it else PrivateBrowsing.newProfile()
        }
        val page = store.open(
            url.orEmpty(),
            title.orEmpty(),
            openedFromSpace,
            openerId,
            privateProfile,
            activates,
            groupId = groupId,
        )
        // A page opened from an open private one, or a preview kept as a page:
        // what was on screen stays open.
        if (privateProfile != null) {
            PrivateTabLock.didOpenPrivately(page.id, opener = openerProfile?.let { openerId })
        }
        val session = makeSession(page)
        session.pendingPopup = popup
        session.openedAsPopup = popup != null
        session.opensWithSearch = url.isNullOrEmpty() && popup == null
        sessions[page.id] = session
        // The app was offered on the page that opened this one, where the
        // reader could no longer see it: offer it here instead.
        appOffer?.let { offer ->
            session.viewModel.onExternalAppRequested(offer.label) {
                if (!openURLInApp(context, offer.url)) session.viewModel.onLinkUnavailable()
            }
        }
        bringLive(session)
        syncActive()
        return session
    }

    fun restoreTab(tab: ClosedPage): OpenPage? {
        val id = store.restoreTab(tab)
        activate(id)
        return store.page(id)
    }

    /** Brings a group back from the archive, the tab used last on screen. The others load once looked at. */
    fun openGroup(name: String, addresses: List<ClosedAddress>, color: String? = null): OpenPage? {
        val last = store.addGroup(name, addresses, color) ?: return null
        activate(last)
        return store.page(last)
    }

    /**
     * Shows [url] as a preview. A preview already up goes. It loads right
     * away, so opening it needs no second request.
     */
    fun startPeek(
        url: String,
        title: String? = null,
        origin: PeekOrigin = PeekOrigin.Space,
        anchor: androidx.compose.ui.geometry.Offset? = null,
        lift: LinkLift? = null,
    ) {
        endPeek()
        // A page's own kind of id: opened in a split, the preview becomes one.
        val id = UUID.randomUUID().toString()
        val viewModel = MiniBrowserViewModel(
            repository = repository,
            initialUrl = url,
            initialTitle = title,
            spaces = spaces,
            currentSpaceId = currentSpaceId,
            isSignedIn = { signedIn },
            initialDesktopSite = desktopSiteDefault,
            initialPageZoom = pageZoomDefault,
        )
        val session = PageSession(
            id,
            viewModel,
            url,
            translationFactory,
            translationScope,
            isActive = { peek?.id == id || active?.id == id },
        )
        session.opensWithSearch = false
        // A link from a private page is previewed privately, in that page's
        // own profile, so it sees the same sign-ins and leaves nothing behind.
        (origin as? PeekOrigin.Link)?.let {
            session.makePrivate(it.session.privateProfile)
            session.lockOwner = it.session.id
        }
        peek = session
        peekOrigin = origin
        peekAnchor = anchor
        peekLift = lift
        lift?.handOver()
    }

    /**
     * Lets the preview go: its page view is released and nothing stays behind.
     * No history is saved, no page is kept and nothing is persisted.
     */
    fun endPeek() {
        val session = peek ?: return
        peek = null
        peekOrigin = null
        peekAnchor = null
        peekLift?.release()
        peekLift = null
        session.viewModel.commitPendingPinSave()
        session.pageView?.pausePage()
        // A private preview kept its page's profile alive; with both gone, the
        // profile's website data goes too.
        if (session.privateProfile != null) releasePrivateData()
    }

    /**
     * The private profiles still needed: the pages' own and the preview's, so
     * a preview outliving the page it came from keeps that page's sign-ins.
     */
    /**
     * The private tabs locked: whatever plays in them stops now. The page's
     * own report then ends the playback notification, and a locked page
     * that starts again is paused at once (see `MediaBridge`).
     */
    private fun silenceLockedPrivatePages() {
        val lock = PrivateTabLock.state.value
        live.filter { lock.isLocked(it.privateLockId) }.forEach { session ->
            runCatching { session.pageView?.evaluateJavascript(PAUSE_ALL_SCRIPT) }
        }
    }

    private fun releasePrivateData() {
        if (!isLinkSheet) PrivateBrowsing.releaseAllExcept(context, profilesInUse())
    }

    private fun profilesInUse(): Set<String> =
        store.privateProfiles() + listOfNotNull(peek?.privateProfile)

    /**
     * Opens the preview as a real page. It joins the pages at the front and
     * the browser puts it on screen. The preview's page view is released and the
     * page loads its current address again, so it is always a page the store
     * knows and can keep.
     */
    fun openPeekAsPage(inNewTab: Boolean = false): PageSession? {
        val session = peek ?: return null
        val url = session.pageView?.url
            ?: session.viewModel.state.value.currentUrl.ifEmpty { session.startUrl }
        val title = session.viewModel.state.value.currentTitle
        // A link's preview becomes a page beside the one it was pressed in, as
        // a link opened in a new page does: Back returns there.
        val openerId = (peekOrigin as? PeekOrigin.Link)?.session?.id?.takeIf { store.page(it) != null }
        peek = null
        peekOrigin = null
        peekAnchor = null
        peekLift?.release()
        peekLift = null
        session.pageView?.pausePage()
        // A private preview keeps its own profile, so the page it becomes still
        // has the sign-ins it browsed with. A public one stays public.
        // No history here: the page records its visit the way every page does,
        // once its own load succeeds. A load that fails is no visit.
        // In a new tab, from the page on screen: the tab joins right of it and
        // the browser slides over to it, as a swipe on the bar would.
        val slides = inNewTab && openerId != null && openerId == store.activeId.value
        if (slides) beginSwitching()
        val page = open(
            url,
            title,
            openedFromSpace = false,
            openerId = openerId,
            profile = session.privateProfile,
            activates = !slides,
        )
        if (slides) slideTarget = page.id
        return page
    }

    /**
     * A tab the browser slides to from the page on screen, the way the bar's
     * swipe does. The browser takes it and runs the slide.
     */
    var slideTarget by mutableStateOf<String?>(null)

    /**
     * A link preview taken into the page it was pressed in: that page becomes
     * the link, on the same page, so the open pages do not grow.
     *
     * When that page is gone (a sync snapshot closed it while the card was up)
     * the link becomes a page of its own instead, so it is never dropped into a
     * page that no longer exists and the browser is never left blank.
     *
     * @return true when the preview became a page of its own, which the browser
     * then has to show.
     */
    fun openPeekInPlace(): Boolean = openPeekInPlaceNow()

    /**
     * The first half of taking a link's preview into its page: the page starts
     * loading the link while the card, grown over the whole screen, still
     * covers it. The caller ends the preview once the page shows it, so the
     * reader never sees the page reload. Null when there was no such page and
     * the preview was opened the plain way.
     */
    fun beginOpeningPeekInPlace(): PageSession? {
        val origin = peekOrigin as? PeekOrigin.Link
        val preview = peek
        val url = preview?.pageView?.url
            ?: preview?.viewModel?.state?.value?.currentUrl?.ifEmpty { null }
            ?: preview?.startUrl
        if (origin == null || store.page(origin.session.id) == null || url.isNullOrEmpty()) {
            openPeekInPlaceNow()
            return null
        }
        val opener = origin.session
        if (active?.id != opener.id) activate(opener.id)
        val view = opener.pageView
        if (view != null) view.loadUrl(url) else opener.wakeLoad = url
        return opener
    }

    private fun openPeekInPlaceNow(): Boolean {
        val origin = peekOrigin as? PeekOrigin.Link
        val preview = peek
        val url = preview?.pageView?.url
            ?: preview?.viewModel?.state?.value?.currentUrl
            ?: preview?.startUrl
        if (origin == null || store.page(origin.session.id) == null) {
            return openPeekAsPage() != null
        }
        endPeek()
        val opener = origin.session
        // The page that becomes the link is the one the reader is on, awake
        // before it takes the new address.
        if (active?.id != opener.id) activate(opener.id)
        if (!url.isNullOrEmpty()) {
            // A page still asleep has no page view yet. It restores its own
            // back/forward list as it wakes, so the link is left for the wake:
            // loaded on top of that list, as an awake loadUrl would.
            val view = opener.pageView
            if (view != null) view.loadUrl(url) else opener.wakeLoad = url
        }
        return false
    }

    /**
     * A long press on a link. From a page it peeks the link over the browser;
     * inside the preview it loads there, so the reader can go on browsing it.
     */
    fun peekLink(
        url: String,
        from: PageSession,
        at: androidx.compose.ui.geometry.Offset? = null,
        lift: LinkLift? = null,
    ) {
        if (peek === from) {
            lift?.release()
            from.pageView?.loadUrl(url)
            return
        }
        startPeek(url, title = null, origin = PeekOrigin.Link(from), anchor = at, lift = lift)
    }

    /**
     * Starts a split from [from]: the page stays in the first pane while the
     * picker waits in the second for a page or an address.
     */
    fun beginSplitSetup(from: String) {
        store.beginSplitSetup(from)
    }

    /** Closes the split picker without changing the page on screen. */
    fun cancelSplitSetup() {
        store.cancelSplitSetup()
    }

    /**
     * Joins two open pages into one split tab. The first is the top/left
     * pane, the second is the bottom/right one; both halves stay live and
     * resumed while the split is on screen, and the second becomes active.
     */
    fun makeSplit(firstId: String, secondId: String): OpenSplit? {
        if (firstId == secondId || store.page(firstId) == null || store.page(secondId) == null) return null
        val previousTabIds = activeTabPageIds()
        val previousSplits = store.splits.value
        val split = store.makeSplit(firstId, secondId) ?: return null
        finishSplitChange(previousTabIds)
        pictureSeparatedPages(previousSplits)
        return split
    }

    /**
     * Joins a page with a freshly opened page at [adding], for a split started
     * with an address typed into its picker. The new page gets a live session
     * like any other page opened by the browser.
     */
    fun makeSplit(firstId: String, adding: String, title: String = ""): OpenSplit? {
        val first = store.page(firstId) ?: return null
        val previousTabIds = activeTabPageIds()
        val previousSplits = store.splits.value
        // Typed beside a private page, it is private too, with data of its own.
        val profile = first.privateProfile?.let { PrivateBrowsing.newProfile() }
        val split = store.makeSplit(firstId, adding, title, profile) ?: return null
        if (profile != null) PrivateTabLock.didOpenPrivately(split.secondId, opener = firstId)
        finishSplitChange(previousTabIds)
        pictureSeparatedPages(previousSplits)
        return split
    }

    /**
     * A link preview becomes the second half of a new split with the page it
     * was pressed in. Null when no link's preview was up, or when its page has
     * gone: the link then opens as a tab of its own. The preview's own profile
     * is kept, so a private link stays private in the new page.
     */
    fun openPeekInSplit(): OpenSplit? {
        val origin = peekOrigin as? PeekOrigin.Link ?: return null
        val preview = peek ?: return null
        val openerId = origin.session.id
        if (store.page(openerId) == null) {
            openPeekAsPage()
            return null
        }
        val url = preview.pageView?.url
            ?: preview.viewModel.state.value.currentUrl.ifEmpty { preview.startUrl }
        val title = preview.viewModel.state.value.currentTitle
        peek = null
        peekOrigin = null
        peekAnchor = null
        peekLift?.release()
        peekLift = null
        val page = store.open(
            url,
            title,
            openerId = openerId,
            privateProfile = preview.privateProfile,
            activates = false,
            id = preview.id,
        )
        // It is the page from now on, just as it is: scrolled, filled in, with
        // its own way back.
        connectToStore(preview.viewModel, page)
        sessions[page.id] = preview
        if (preview.isPrivate) {
            preview.lockOwner = page.id
            PrivateTabLock.didOpenPrivately(page.id, opener = openerId)
        }
        preview.viewHolder?.beginMove()
        val previousTabIds = activeTabPageIds()
        val previousSplits = store.splits.value
        val split = store.makeSplit(firstId = openerId, secondId = page.id) ?: return null
        finishSplitChange(previousTabIds)
        pictureSeparatedPages(previousSplits)
        // Loaded as a preview, it is visited and kept as a page from here on.
        // One still loading says so itself once it is done.
        if (preview.pageView != null && !preview.viewModel.state.value.isLoading) pageLoaded(preview)
        return split
    }

    /**
     * Swaps the two halves' places. The active side stays the same, so both
     * halves keep their live sessions and the new active half takes the bar.
     */
    fun swapSplit(splitId: String) {
        if (store.split(splitId) == null) return
        store.swapSplit(splitId)
        bringActiveTabLive()
        syncActive()
    }

    /**
     * Ends the split, keeping both pages as normal tabs. The half that is not
     * active becomes a background tab at once: it leaves the screen and its
     * sound stops; the active page stays on screen.
     */
    fun separateSplit(splitId: String) {
        val split = store.split(splitId) ?: return
        val previousSplits = store.splits.value
        val activeId = store.activeId.value
        val activeSide = activeId?.let { split.sideOf(it) }
        val otherId = activeId?.let { split.otherId(it) }
        store.separateSplit(splitId)
        if (activeSide != null && otherId != null) leaveScreen(otherId)
        bringActiveTabLive()
        syncActive()
        pictureSeparatedPages(previousSplits)
    }

    /** The halves that were in a split before and are tabs of their own now. */
    private fun pictureSeparatedPages(before: List<OpenSplit>) {
        before.flatMap { listOf(it.firstId, it.secondId) }
            .filter { it != store.activeId.value && store.splitContaining(it) == null }
            .forEach(::pictureSeparatedPage)
    }

    /**
     * The half that went to the background was last pictured in its pane, even
     * squeezed shut: the card would show a strip of the page. In the stack it
     * gets the whole page's room again; once it has, it is pictured anew.
     */
    private fun pictureSeparatedPage(id: String) {
        val pane = sessions[id]?.pageView?.let { it.width to it.height } ?: return
        CoroutineScope(Dispatchers.Main.immediate).launch {
            repeat(SEPARATED_SHOT_TRIES) {
                delay(SEPARATED_SHOT_MS)
                val session = sessions[id] ?: return@launch
                val view = session.pageView ?: return@launch
                // Opened meanwhile, it is pictured like any page on screen.
                if (store.activeId.value == id || store.splitContaining(id) != null) return@launch
                // Still the pane's size: the next try finds it laid out.
                if ((view.width to view.height) == pane) return@repeat
                // A paused page keeps painting only the strip its pane showed:
                // it is woken until it has painted the whole of its new size.
                view.wake()
                view.awaitPainted()
                val pictured = store.splitContaining(id) == null && drawShot(session)
                if (id !in activeTabPageIds()) view.pausePage()
                if (pictured) return@launch
            }
        }
    }

    /** Keeps the handle's position on the split, clamped by the store. */
    fun setSplitRatio(ratio: Float, splitId: String) {
        store.setSplitRatio(ratio, splitId)
    }

    /**
     * The pages of the active tab: one page, or both halves of a split. They
     * all leave the screen together and are all protected from the live trim.
     */
    private fun activeTabPageIds(): List<String> {
        val activeId = store.activeId.value ?: return emptyList()
        val tab = store.tabContaining(activeId)
        return tab?.pages?.map { it.id } ?: listOf(activeId)
    }

    /** The private pages of the tab on screen: a split's two lock as one. */
    fun frontTabLockIds(): Set<String> =
        activeTabPageIds().mapNotNull { session(it)?.privateLockId }.toSet()

    /** A private page is in the tab on screen, whichever half has the bar. */
    fun frontTabIsPrivate(): Boolean = activeTabPageIds().any { store.page(it)?.isPrivate == true }

    /** The active tab leaves the screen: both halves of a split pause together. */
    private fun leaveActiveTabScreen() {
        activeTabPageIds().forEach(::leaveScreen)
    }

    /** The active tab's pages are all live and resumed; both halves stay awake. */
    private fun bringActiveTabLive() {
        val activeId = store.activeId.value ?: return
        val tab = store.tabContaining(activeId)
        val pageIds = tab?.pages?.map { it.id } ?: listOf(activeId)
        pageIds.forEach { id -> session(id)?.let(::bringLive) }
    }

    /** The store's split change may have moved the active tab: settle both tabs. */
    private fun finishSplitChange(previousTabIds: List<String>) {
        val active = store.activeId.value
        val targetTab = active?.let(store::tabContaining)
        val targetIds = targetTab?.pages?.map { it.id }?.toSet() ?: setOfNotNull(active)
        previousTabIds.filter { it !in targetIds }.forEach(::leaveScreen)
        bringActiveTabLive()
        syncActive()
    }

    fun activate(id: String) {
        if (store.page(id) == null) return
        val current = store.activeId.value
        val currentTab = current?.let(store::tabContaining)
        val targetTab = store.tabContaining(id)
        val sameTab = currentTab != null && targetTab != null && currentTab.id == targetTab.id
        if (current != id && !sameTab) {
            leaveActiveTabScreen()
        } else if (current != id) {
            // Moving to the other half of the same split keeps both pages awake.
            session(current)?.viewModel?.commitPendingPinSave()
        }
        store.activate(id)
        bringActiveTabLive()
        syncActive()
    }

    private fun syncActive() {
        active = store.activeId.value?.let(::session)
        Extensions.frontChanged()
    }

    /** A tab of its own came to the front without a tap in the browser: whatever covers it goes. */
    var onBrowserWanted: (() -> Unit)? = null

    /** What extensions get to do with the tabs. Private ones stay out of all of it. */
    private inner class TabsForExtensions : ExtensionTabs {
        /** The link sheet's page is one an extension works in too. */
        private val everywhere: List<BrowserPages> get() = listOfNotNull(this@BrowserPages, LinkSheet.current?.pages)

        /** The link sheet's while it covers the tabs. */
        private val inFront: BrowserPages
            get() = LinkSheet.current?.takeIf { it.isShown }?.pages ?: this@BrowserPages

        private fun ownerOf(page: PageView): Pair<BrowserPages, PageSession>? =
            everywhere.firstNotNullOfOrNull { pages ->
                pages.sessions.values.firstOrNull { it.pageView === page && !it.isPrivate }?.let { pages to it }
            }

        override fun front(): PageView? = inFront.run { active?.takeUnless { frontTabIsPrivate() }?.pageView }

        override fun open(window: PendingWindow, active: Boolean) {
            // A window an extension wants in front belongs to what the reader sees.
            if (active && inFront.isLinkSheet) {
                inFront.open(null, openerId = inFront.active?.id, popup = window)
                return
            }
            val toFront = active && !frontTabIsPrivate()
            // The only tab there is is the one in front: pages load only with one there.
            this@BrowserPages.open(null, popup = window, activates = toFront || store.activeId.value == null)
            if (toFront) onBrowserWanted?.invoke()
        }

        override fun openPage(url: String, byReader: Boolean) {
            // What the reader asked for in the settings is a tab: the sheet makes way.
            if (!byReader && inFront.isLinkSheet) {
                inFront.open(url, openerId = inFront.active?.id)
                return
            }
            val toFront = byReader || !frontTabIsPrivate()
            this@BrowserPages.open(url, activates = toFront)
            if (toFront) onBrowserWanted?.invoke()
        }

        override fun update(page: PageView, loads: Boolean, toFront: Boolean) {
            val (pages, session) = ownerOf(page) ?: return
            // Its doing, not a redirect the page tried on its own.
            if (loads) AppLoadClock.mark(page)
            if (toFront && pages.isLinkSheet) {
                pages.activate(session.id)
            } else if (toFront && !frontTabIsPrivate()) {
                activate(session.id)
                onBrowserWanted?.invoke()
            }
        }

        override fun close(page: PageView): Boolean {
            val (pages, session) = ownerOf(page) ?: return false
            pages.closePage(session.id)
            return true
        }

        override fun closePagesOf(baseUrl: String) = everywhere.forEach { pages ->
            pages.store.pages.value
                .filter { page -> (pages.sessions[page.id]?.pageView?.url ?: page.url).startsWith(baseUrl) }
                .forEach { pages.discard(it.id) }
        }

        override fun showsPagesOf(baseUrl: String): Boolean = everywhere.any { pages ->
            pages.sessions.values.any { it.pageView?.url?.startsWith(baseUrl) == true }
        }

        override fun usesStorePrivately(): Boolean = !ExtensionStore.isFrom(front()?.url) &&
            (sessions.values + listOfNotNull(peek)).any { it.isPrivate && ExtensionStore.isFrom(it.pageView?.url) }

        override fun canRenew(page: PageView): Boolean =
            (sessions.values + listOfNotNull(peek)).any { it.isPrivate && it.pageView === page }

        override fun hasPrivatePages(): Boolean = store.pages.value.any { it.isPrivate } || peek?.isPrivate == true

        override fun privateJars() = profilesInUse()

        override fun renewPrivatePages() = (sessions.values + listOfNotNull(peek))
            .filter { it.isPrivate && it.pageView != null }
            .forEach { it.pageViewGeneration++ }
    }

    /** The page leaves the screen: its sound stops and its pin goes through. */
    private fun leaveScreen(id: String?) {
        val session = id?.let { sessions[it] } ?: return
        // Off screen at once, even before the next frame says so: the download
        // question may not be claimed by a page the reader has left.
        session.onScreen = false
        // A link armed for a wake that never came does not wait for a later one.
        session.wakeLoad = null
        session.viewModel.commitPendingPinSave()
        session.viewModel.collapseMenu()
        saveHistory(session)
        session.pageView?.pausePage()
    }

    private fun bringLive(session: PageSession) {
        if (session !in live) live.add(session)
        recent.remove(session)
        recent.add(session)
        session.pageView?.wake()
        trimLive()
    }

    /** Lets the oldest views go past the limit, never one of the tab on screen. */
    private fun trimLive() {
        val protected = activeTabPageIds().toSet()
        while (live.size > LIVE_LIMIT) {
            val oldest = recent.firstOrNull { it in live && it.id !in protected } ?: break
            recent.remove(oldest)
            live.remove(oldest)
        }
    }

    private val settling = Handler(Looper.getMainLooper())

    /** A swipe started: the order holds until the user settles on a page. */
    fun beginSwitching() {
        settling.removeCallbacksAndMessages(null)
        store.beginSwitching()
    }

    /** A swipe ended. A page stayed on for a moment becomes the most recent one. */
    fun finishSwitching(afterMs: Long = SETTLE_MS) {
        settling.removeCallbacksAndMessages(null)
        settling.postDelayed({
            store.releaseSwitchingOrder()
            // A swipe wakes its neighbours, two pages for each split.
            trimLive()
        }, afterMs)
    }

    /** A page was chosen in the deck: it is the current one at once. */
    fun releaseSwitchingOrder() {
        settling.removeCallbacksAndMessages(null)
        store.releaseSwitchingOrder()
    }

    /** Wakes the pages beside the active one, so they follow the finger as real pages. */
    fun prepareNeighbours() {
        val (previousTab, nextTab) = store.neighbourTabs()
        for (tab in listOfNotNull(previousTab, nextTab)) {
            for (page in tab.pages) {
                val session = session(page.id) ?: continue
                // The swipe shows this picture until the woken page paints.
                loadShot(session)
                if (session !in live) live.add(session)
                recent.remove(session)
                recent.add(0, session)
                session.pageView?.wake()
            }
        }
        captureActiveTab()
    }

    /** Both halves of a split: it slides off as a picture of itself. */
    fun captureActiveTab() {
        activeTabPageIds().forEach { id -> session(id)?.let(::capture) }
    }

    fun close(id: String) {
        store.close(id)
        bringActiveTabLive()
        syncActive()
    }

    /**
     * Closes a page for the one it was opened from. In a split [close] would
     * leave the other half on screen instead.
     */
    fun closeToOpener(id: String) {
        val opener = store.page(id)?.openerId
        close(id)
        if (opener != null && store.page(opener) != null && store.activeId.value != opener) activate(opener)
    }

    /** A page that ends itself, or that an extension ends. */
    fun closePage(id: String) {
        close(id)
        // The sheet's last page takes the sheet with it.
        if (isLinkSheet && store.pages.value.isEmpty()) LinkSheet.current?.close()
    }

    /**
     * A page that never loaded (a blank new tab) is taken away without an
     * archive entry: it did not close, it was never anything.
     */
    fun discard(id: String) {
        store.discard(id)
        bringActiveTabLive()
        syncActive()
    }

    /**
     * Ends one half of a split as a tab; the other half stays as a normal
     * full-screen tab. Same as [close], and the page on screen follows the
     * store's choice afterwards.
     */
    fun closeSplitPane(pageId: String): Boolean {
        val stillOpen = store.closeSplitPane(pageId)
        bringActiveTabLive()
        syncActive()
        return stillOpen
    }

    /**
     * Closes a whole card in the tab switcher. A split's pages and a group's
     * tabs close together, and the next tab's halves (if it is a split) wake
     * as one.
     */
    fun closeTab(tabId: String): Boolean {
        val stillOpen = store.closeTab(tabId)
        bringActiveTabLive()
        syncActive()
        return stillOpen
    }

    /**
     * Turns a new page private or back. Its page view belongs to the other
     * profile, so a fresh one takes its place.
     */
    fun setPrivate(session: PageSession, isPrivate: Boolean) {
        if (session.isPrivate == isPrivate) return
        val profile = if (isPrivate) PrivateBrowsing.newProfile() else null
        // Made private by the one holding the phone: it opens without a prompt.
        session.makePrivate(profile)
        session.privateLockId?.let(PrivateTabLock::didOpenPrivately)
        store.setPrivate(session.id, profile)
        session.pageViewGeneration++
        if (!isPrivate) releasePrivateData()
    }

    /**
     * Whether "Keep tab open" has something to say: with tabs that never expire it
     * is only there to be turned off again.
     */
    fun offersKeepOpen(tab: OpenTab): Boolean =
        !isLinkSheet && tab.primary.url.isNotEmpty() && (tab.staysOpen || (lifetime() != KeptPageLifetime.NEVER &&
            (tab.primary.groupId == null || BrowserSettings.getArchiveTabsInGroups(context))))

    fun closeAll() {
        if (store.tabs().any { it.staysOpen }) {
            store.closeAll()
            bringActiveTabLive()
            syncActive()
            return
        }
        // Every page's translation ends before its session goes: closing all
        // pages is not a reset, so nothing of the old tab stays on the scope.
        sessions.values.forEach { it.translation.reset() }
        store.closeAll()
        live.clear()
        recent.clear()
        sessions.clear()
        // Nothing of the pages stays in memory either: this is the reader
        // closing every page, not a sign-out.
        shotBitmaps.clear()
        syncActive()
    }

    // MARK: - The link sheet

    /** The link sheet lies over these pages. */
    val isCovered: Boolean get() = !isLinkSheet && LinkSheet.current?.isShown == true

    /** Opens [url] as the only page: what was there goes to the archive. */
    fun openAlone(url: String) {
        endPeek()
        val before = store.pages.value
        open(url)
        before.forEach { close(it.id) }
    }

    /** Ends every page into the archive. */
    fun closeEverything(reason: ClosedPageReason) {
        endPeek()
        sessions.values.forEach { it.viewModel.commitPendingPinSave() }
        store.closeEverything(reason)
        syncActive()
    }

    /**
     * Moves every page into [other] just as it is: scrolled, filled in, with
     * its own way back. The one on screen comes to the front there.
     */
    fun handOver(other: BrowserPages) {
        endPeek()
        val front = store.activeId.value ?: return
        val moving = store.pages.value.mapNotNull { page -> session(page.id)?.let { page to it } }
        moving.forEach { (_, session) ->
            session.laterShots?.cancel()
            session.viewHolder?.beginMove()
        }
        store.takeAll()
        live.clear()
        recent.clear()
        sessions.clear()
        shotBitmaps.clear()
        active = null
        other.adopt(moving, front)
    }

    private fun adopt(moved: List<Pair<OpenPage, PageSession>>, front: String) {
        store.adopt(moved.map { it.first })
        for ((page, session) in moved) {
            session.isActive = { active?.id == page.id }
            connectToStore(session.viewModel, page)
            sessions[page.id] = session
            // Its picture's file was the other store's.
            session.shotStored = false
            session.shot?.let { shotBitmaps[page.id] = it.asAndroidBitmap() }
            if (session.pageView != null && session !in live) {
                live.add(session)
                recent.add(session)
            }
        }
        keptShotsToDisk()
        activate(front)
        // One still loading says so itself once it is done.
        moved.map { it.second }
            .filter { it.pageView != null && !it.viewModel.state.value.isLoading }
            .forEach(::pageLoaded)
    }

    /** Back on a page a link opened, with no history left in it. */
    fun canReturnToOpener(id: String): Boolean = store.page(id)?.openerId != null

    /** Called as a page view goes: a kept page's history stays with the page. */
    fun pageViewReleased(session: PageSession, view: PageView) {
        if (session.pageView === view) {
            session.dismissPrompts()
            saveHistory(session)
            // The engine says once more where the page was, a moment after it
            // went to rest: better than what it last happened to report.
            val handovers = session.historyHandovers
            view.onStateChanged = { last ->
                if (session.pageView == null && session.historyHandovers == handovers) keepHistory(session, last)
            }
            // The document goes with this view: no engine may stay holding
            // models for messages a page without a view cannot send.
            session.translation.reset()
            session.pageView = null
            // A file the page was still reading has nowhere to land now.
            onPageLeft?.invoke(session.id)
        }
    }

    /**
     * The renderer of [session]'s page is gone. The view is still the session's
     * here, so the engine is looking at the document that just died: it ends
     * with it instead of waiting for it to come back.
     *
     * Pages can share a renderer, so this comes for each one it held. A page out
     * of sight just goes to sleep and loads when it is shown. One on screen gets
     * a fresh view with its history. False when the page keeps failing: the
     * caller shows the error panel.
     */
    fun rendererGone(session: PageSession): Boolean {
        session.dismissPrompts()
        session.translation.reset()
        // Without a renderer the view may refuse; what the page last saved
        // stands in, with the address it has moved on to since on top.
        saveHistory(session)
        val address = session.viewModel.state.value.currentUrl
        if (session.history != null && address.isNotEmpty() && session.historyUrl != address) {
            session.wakeLoad = address
        }
        session.pageView = null
        if (session.id !in activeTabPageIds()) {
            live.remove(session)
            recent.remove(session)
            return true
        }
        val recovers = session.recovery.shouldRecover()
        if (!recovers) {
            // The fresh view must not load the page that keeps failing.
            session.history = null
            session.wakeLoad = null
        }
        session.pageViewGeneration++
        return recovers
    }

    /**
     * The browser is closing. What happens to each page is the store's call.
     * [captured]: the page on screen was already shot while it still showed —
     * once the browser has slid away its page view is off the window and would
     * draw blank.
     */
    fun leaveBrowser(captured: Boolean = false) {
        if (!captured) active?.let { capture(it) }
        sessions.values.forEach {
            it.viewModel.commitPendingPinSave()
            saveHistory(it)
            it.pageView?.pausePage()
        }
        store.endSession(::exit)
        // Kept pages let go of their page views; the history is saved on release.
        live.clear()
        recent.clear()
        syncActive()
        keptShotsToDisk()
    }

    /**
     * The spaces cover the browser. Every page goes on as it is, with its
     * upload, its form and its sound; what the app would need is saved.
     */
    fun spacesOpened() {
        val page = active ?: return
        capture(page)
        page.viewModel.collapseMenu()
        sessions.values.forEach {
            it.viewModel.commitPendingPinSave()
            saveHistory(it)
        }
        store.promote(::exit)
        store.markActiveUsed()
        keptShotsToDisk()
    }

    /**
     * Another page was opened from the spaces: a space's tab that was only
     * looked at, and a page with nothing in it, do not pile up behind it.
     */
    fun closePassing() {
        store.closePassing(::exit)
        syncActive()
    }

    /**
     * The app is going to the background and may not come back, but no page
     * leaves the screen: a pin still waiting to save goes through, every page's
     * history is written, and the pages that stay are saved as they are.
     */
    fun saveStayingPages() {
        sessions.values.forEach {
            it.viewModel.commitPendingPinSave()
            saveHistory(it)
            it.recovery.appWentToBackground()
        }
        store.promote(::exit)
        store.writeNow()
    }

    /** The app is on screen again: a renderer that ends now counts for its page. */
    fun appCameBack() {
        sessions.values.forEach { it.recovery.appCameBack() }
    }

    /** A page that stays is saved now: the app can end without saying so. */
    fun pageLoaded(session: PageSession) {
        store.promote(session.id, ::exit)
        saveHistory(session)
        recordVisit(session)
    }

    /** A page that changes its address without loading, as single-page sites do. */
    fun pageAddressChanged(session: PageSession) {
        if (!session.viewModel.state.value.isLoading) recordVisit(session)
    }

    private fun recordVisit(session: PageSession) {
        // A preview is not a page: it writes no history until it becomes one
        // (see openPeekAsPage).
        if (session.isPrivate || peek === session) return
        val state = session.viewModel.state.value
        val address = historyAddress(session.pageView?.url) ?: return
        // A failed load also ends in `onPageFinished`.
        if (state.pageError != null || address == session.lastVisit) return
        session.lastVisit = address
        BrowserHistory.record(address, state.currentTitle)
    }

    /** Titles often arrive after the page has finished. */
    fun pageTitleChanged(session: PageSession) {
        if (session.isPrivate) return
        val address = session.lastVisit ?: return
        if (historyAddress(session.pageView?.url) != address) return
        BrowserHistory.updateTitle(address, session.viewModel.state.value.currentTitle)
    }

    /** The app went to the background and may not come back. */
    fun appWentToBackground() {
        store.promote(::exit)
        store.markActiveUsed()
        BrowserHistory.saveNow()
        ClosedPages.saveNow()
        sessions.values.forEach(::saveHistory)
        keptShotsToDisk()
        store.writeNow()
    }

    fun closeExpired() {
        store.closeExpired(lifetime(), BrowserSettings.getArchiveTabsInGroups(context))
    }

    fun lifetime(): KeptPageLifetime = BrowserSettings.getKeptPageLifetime(context)

    private fun exit(page: OpenPage): OpenPagesStore.PageExit {
        val session = sessions[page.id]
        val state = session?.viewModel?.state?.value
        return OpenPagesStore.PageExit(
            failed = state?.pageError != null,
            browsedAway = session?.pageView?.canGoBack() ?: (state?.canGoBack == true),
        )
    }

    // MARK: - History

    /** Reads a kept page's history file, once, if nothing newer is in memory. */
    private fun loadHistory(session: PageSession) {
        if (session.historyLoaded) return
        session.historyLoaded = true
        if (session.history == null && store.page(session.id)?.isKept == true) {
            session.history = readHistory(store.historyFile(session.id))
        }
    }

    /** The back and forward list a new page view starts from; the page view holds it from then on. */
    fun takeHistory(session: PageSession): String? {
        loadHistory(session)
        session.historyHandovers++
        return session.history.also { session.history = null }
    }

    /** Takes the page view's back and forward list while it still has one. */
    fun saveHistory(session: PageSession) {
        val view = session.pageView
        // A sleeping page holds what its page view gave up. One whose history
        // was never read has nothing here: its file is already current.
        (if (view != null) view.state else session.history)?.let { keepHistory(session, it) }
        // What the reader did last, such as scrolling, follows a moment later.
        view?.onStateChanged = { last ->
            view.onStateChanged = null
            if (session.pageView === view) keepHistory(session, last)
        }
        view?.renewState()
    }

    private fun keepHistory(session: PageSession, history: String) {
        session.history = history
        // The engine reports the list a moment after the page has moved on.
        if (session.pageView != null) session.historyUrl = PageView.addressIn(history)
        if (store.page(session.id)?.isKept == true) {
            val file = store.historyFile(session.id)
            writeKept(session.id, file) { writeHistory(file, history) }
        }
    }

    /** Nothing of a page outlasts its keeping, whichever comes first. */
    private fun writeKept(id: String, file: File, write: () -> Unit) =
        writes.launch {
            if (store.page(id)?.isKept != true) return@launch
            write()
            if (store.page(id)?.isKept != true) file.delete()
        }

    // MARK: - Pictures

    /**
     * Draws what the page shows right now. Only the page view is drawn, so the
     * bar and menus never end up in it.
     */
    fun capture(session: PageSession) {
        drawShot(session)
    }

    /**
     * Pictures a page that has just loaded, and again while it stays on
     * screen: loaded comes before its text and photos are drawn, and a page
     * left by a link from another app is not pictured on the way out.
     */
    fun captureLoaded(session: PageSession) {
        session.laterShots?.cancel()
        val shots = CoroutineScope(Dispatchers.Main.immediate).launch {
            for (wait in LATER_SHOTS_MS) {
                delay(wait)
                if (!store.isOnScreen(session.id)) return@launch
                capture(session)
            }
        }
        session.laterShots = shots
        session.pageView?.onceDrawn {
            if (shots.isActive && store.isOnScreen(session.id)) capture(session)
        }
    }

    /**
     * Draws the page into [session.shot], and says whether a picture was kept.
     *
     * A page asked for its picture right after the screen turned has not
     * laid out at the new size yet and shows one flat colour, usually white;
     * storing that made the card white until the screen turned back. When the
     * card already has a picture, this one is left alone instead, and the
     * caller may ask again a moment later.
     */
    private fun drawShot(session: PageSession): Boolean {
        val view = session.pageView ?: return false
        val width = view.width
        val height = view.height
        if (width <= 0 || height <= 0) return false
        val scale = minOf(1f, SHOT_WIDTH_PX.toFloat() / width)
        val bitmap = view.picture((width * scale).toInt(), (height * scale).toInt())?.onWhite() ?: return false
        // Nothing drawn yet: the card keeps the picture it has rather than
        // trade it for a blank. A page with no picture at all still gets this
        // one, since there is nothing better for it to show.
        if (session.shot != null && bitmap.isFlatColour()) return false
        // The screen turned: the picture the card was showing is of the other
        // shape, and the one being drawn is of this one. Keep both, so a page
        // that is asleep by the time it turns back can still show that shape.
        session.shot?.let { held ->
            if (!pictureMatches(held.width.toFloat(), held.height.toFloat(), width.toFloat(), height.toFloat())) {
                session.shotAlt = held
            }
        }
        session.shot = bitmap.asImageBitmap()
        session.shotStored = false
        if (store.page(session.id)?.isKept == true) {
            writeShot(session.id, bitmap)
            // On its way to disk: the map is for pages that are not kept.
            shotBitmaps.remove(session.id)
        } else {
            shotBitmaps[session.id] = bitmap
        }
        return true
    }

    /**
     * Whether [this] is one colour over all of it. Read a row at a time so a
     * page with one line of text is never taken for blank.
     */
    private fun Bitmap.isFlatColour(): Boolean {
        val row = IntArray(width)
        getPixels(row, 0, width, 0, 0, width, 1)
        val colour = row[0]
        for (y in 0 until height) {
            if (y > 0) getPixels(row, 0, width, 0, y, width, 1)
            if (!pictureIsFlat(row, colour)) return false
        }
        return true
    }

    /**
     * The pictures of pages that are not kept, so a page kept later can still
     * store its own. A kept page's picture leaves as it is queued for writing.
     */
    private val shotBitmaps = HashMap<String, Bitmap>()

    /** Picture writes queued or running, per page: until done the disk may be behind. */
    private val shotWrites = HashMap<String, Int>()

    private fun keptShotsToDisk() {
        val kept = store.pages.value.filter { it.isKept }.map { it.id }.toSet()
        shotBitmaps.filterKeys { it in kept }.forEach { (id, bitmap) -> writeShot(id, bitmap) }
        shotBitmaps.keys.removeAll(kept)
        shotBitmaps.keys.retainAll(sessions.keys)
    }

    private fun writeShot(id: String, bitmap: Bitmap) {
        val target = store.snapshotFile(id)
        shotWrites[id] = (shotWrites[id] ?: 0) + 1
        // Whether this write put this very picture on disk. One that fails
        // leaves the older file behind, so the card keeps the newer picture.
        var written = false
        writeKept(id, target) {
            written = runCatching {
                target.parentFile?.mkdirs()
                val temp = File(target.path + ".tmp")
                val compressed = temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 72, it) }
                compressed && temp.moveOver(target)
            }.getOrDefault(false)
        }.invokeOnCompletion {
            launchOnMain {
                val left = (shotWrites[id] ?: 1) - 1
                if (left > 0) {
                    shotWrites[id] = left
                } else {
                    shotWrites.remove(id)
                    sessions[id]?.shotStored = written
                    // The card asked to drop its picture during the write and
                    // nothing else calls it: it can go only if the disk now
                    // holds what the page shows.
                    if (written) sessions[id]?.takeIf { it.shotDropWanted }?.let(::dropShot)
                }
            }
        }
    }

    /** Loads the stored picture of a page that has none in memory. */
    fun loadShot(session: PageSession) {
        // Back in range: a drop wanted earlier is no longer wanted.
        session.shotDropWanted = false
        if (session.shot != null) return
        val file = store.snapshotFile(session.id)
        if (!file.exists()) return
        val generation = session.shotGeneration
        io.launch {
            // Pictures are opaque: 565 needs half the memory at the same size.
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val image = runCatching { BitmapFactory.decodeFile(file.path, options) }.getOrNull() ?: return@launch
            launchOnMain {
                // Let go again while it loaded: the card is no longer near.
                if (session.shot == null && session.shotGeneration == generation) {
                    session.shot = image.asImageBitmap()
                    session.shotStored = true
                }
            }
        }
    }

    /** For a page that may never have been looked at: that one gets no session for it. */
    fun dropShot(pageId: String) {
        sessions[pageId]?.let(::dropShot)
    }

    /**
     * A card far from the deck's focus lets go of its picture, but only when
     * the disk can give it back: the page is kept, its picture is written and
     * no newer one is on its way. The page on screen and pages with a page view
     * keep theirs.
     */
    fun dropShot(session: PageSession) {
        val id = session.id
        // Nothing to drop: the card keeps its picture on purpose, or has none
        // on disk to load again later.
        if (id == store.activeId.value || session.pageView != null) {
            session.shotDropWanted = false
            return
        }
        if (store.page(id)?.isKept != true) {
            session.shotDropWanted = false
            return
        }
        // Still in memory or on its way to disk. Nothing calls this again when
        // the write ends, so remember the wish and finish it there.
        if (id in shotBitmaps || id in shotWrites) {
            session.shotDropWanted = true
            return
        }
        session.shotDropWanted = false
        if (session.shot != null && !(session.shotStored && store.snapshotFile(id).exists())) return
        session.shotGeneration++
        session.shot = null
        session.shotAlt = null
        session.shotStored = false
    }

    /**
     * The deck's cards changed shape (the screen turned): every page's picture
     * is of the shape it had and would be squeezed into the new card, showing
     * its content at the wrong scale. A page that still holds a view is drawn
     * again at the size it has now. One that does not is asleep, so nothing can draw it
     * again; it shows the picture it had on the shape the card has now, if it
     * kept one, rather than the other shape squeezed thin.
     *
     * A view is not asked for its picture with the card: the page lays out
     * at the new size a moment after the screen turns, and one drawn before
     * that gives a flat white frame, which used to become the page's picture.
     * The picture is taken once the view has the card's shape, and again if it
     * still came out blank.
     */
    suspend fun refreshShots(cardWidthPx: Float, cardHeightPx: Float) {
        if (cardWidthPx <= 0f || cardHeightPx <= 0f) return
        val redraw = ArrayList<PageSession>()
        sessions.values.forEach { session ->
            val shot = session.shot ?: return@forEach
            if (pictureMatches(shot.width.toFloat(), shot.height.toFloat(), cardWidthPx, cardHeightPx)) {
                return@forEach
            }
            // Whether the view has laid out at the new size yet says nothing
            // here: the turn reaches this call before the page view has it, and
            // a page with a view is drawn again either way, after the wait
            // below. Only a page with no view at all shows its other picture.
            if (session.pageView != null) redraw += session else showSleepingShot(session, cardWidthPx, cardHeightPx)
        }
        var tries = 0
        while (redraw.isNotEmpty() && tries < TURN_SHOT_TRIES) {
            delay(if (tries == 0) TURN_LAYOUT_MS else TURN_SHOT_RETRY_MS)
            // A session leaves the list once its picture is stored; one whose
            // view is still at the old size waits for the next try.
            redraw.retainAll { session ->
                val view = session.pageView
                if (view == null) {
                    // Fell asleep while waiting: nothing can draw it any more.
                    showSleepingShot(session, cardWidthPx, cardHeightPx)
                    return@retainAll false
                }
                if (view.width <= 0 || view.height <= 0) return@retainAll true
                if (!pictureMatches(view.width.toFloat(), view.height.toFloat(), cardWidthPx, cardHeightPx)) {
                    return@retainAll true
                }
                !drawShot(session)
            }
            tries++
        }
        // A view that never came back gives the card its other shape's picture
        // rather than the old one squeezed thin.
        redraw.forEach { showSleepingShot(it, cardWidthPx, cardHeightPx) }
    }

    /**
     * A page the deck cannot draw again shows the picture it kept of this
     * shape, if it has one. Both pictures stay: a turn back finds the one it
     * needs. The screen's picture also goes to disk, so a cold start on this
     * shape comes back to the picture that fits it.
     */
    private fun showSleepingShot(session: PageSession, cardWidthPx: Float, cardHeightPx: Float) {
        val shot = session.shot ?: return
        val alt = session.shotAlt ?: return
        if (!pictureMatches(alt.width.toFloat(), alt.height.toFloat(), cardWidthPx, cardHeightPx)) return
        session.shotAlt = shot
        session.shot = alt
        session.shotStored = false
        if (store.page(session.id)?.isKept == true) writeShot(session.id, alt.asAndroidBitmap())
    }

    private fun launchOnMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }

    companion object {
        /** Pages with a live page view, the one on screen included. */
        const val LIVE_LIMIT = 4

        /** How long a page swiped to has to stay on to count as the current one. */
        private const val SETTLE_MS = 3_000L

        /** The same hold after a card is chosen, short enough not to feel stuck. */
        const val CHOSEN_SETTLE_MS = 1_500L

        /** Sharp enough to stand in for the whole page while it zooms. */
        private const val SHOT_WIDTH_PX = 720

        /** How long the page view takes to lay out at the new size after a turn. */
        private const val TURN_LAYOUT_MS = 500L

        /** For a page to lay out at its new size after a split came apart. */
        /** The waits between the pictures of a page that has loaded. */
        private val LATER_SHOTS_MS = listOf(500L, 1_000L, 1_500L)
        private const val SEPARATED_SHOT_MS = 400L
        private const val SEPARATED_SHOT_TRIES = 4

        /** The longest a woken page may take to paint before it is pictured anyway. */
        internal const val WOKEN_PAINT_MS = 1_000L

        /** Wait between tries at a picture the page had not drawn yet. */
        private const val TURN_SHOT_RETRY_MS = 250L

        /** How often a turned card's picture is asked for before its old one stays. */
        private const val TURN_SHOT_TRIES = 6

        @Volatile private var shared: BrowserPages? = null

        fun shared(context: Context, repository: BrowserRepository): BrowserPages =
            shared ?: synchronized(this) {
                shared ?: BrowserPages(
                    context.applicationContext,
                    OpenPagesStore.shared(context),
                    repository,
                ).also { shared = it }
            }

        internal fun linkSheet(context: Context, repository: BrowserRepository) = BrowserPages(
            context.applicationContext,
            OpenPagesStore.linkSheet(context),
            repository,
            isLinkSheet = true,
        )

        private fun writeHistory(file: File, history: String) {
            runCatching {
                file.parentFile?.mkdirs()
                val temp = File(file.path + ".tmp")
                temp.writeText(history)
                temp.moveOver(file)
            }
        }

        /** A file neither this app nor one before it wrote just reopens the page at its address. */
        private fun readHistory(file: File): String? {
            if (!file.exists()) return null
            val saved = runCatching { file.readBytes() }.getOrNull() ?: return null
            return WebViewHistory.convert(saved) ?: String(saved)
        }
    }
}

/** The page leaves the screen: sound and video stop with it. */
internal fun PageView.pausePage() {
    evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(m){m.pause()})")
    rest()
}

/** A page's picture as the cards keep it: small, and on the white a page without a ground shows. */
internal fun Bitmap.onWhite(): Bitmap {
    val flat = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    Canvas(flat).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(this@onWhite, 0f, 0f, null)
    }
    return flat
}

/** Waits until what the page holds now, at the size it has now, can be drawn. */
private suspend fun PageView.awaitPainted() {
    withTimeoutOrNull(BrowserPages.WOKEN_PAINT_MS) {
        suspendCancellableCoroutine { waiting ->
            onceDrawn { if (waiting.isActive) waiting.resume(Unit) }
        }
    }
}
