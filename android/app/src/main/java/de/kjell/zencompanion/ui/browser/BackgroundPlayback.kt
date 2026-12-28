package de.kjell.zencompanion.ui.browser

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import de.kjell.zencompanion.BuildConfig
import de.kjell.zencompanion.StoreScreenshots
import de.kjell.zencompanion.data.ImageSearch
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.engine.UserScripts
import org.json.JSONArray

/** The name the page's script knows the media bridge by. */
internal const val MEDIA_BRIDGE_NAME = "TaraMedia"

/**
 * Makes a page believe it is always on screen, whatever the app is doing, and
 * reports whether it is playing something.
 *
 * Sites like YouTube stop their own playback as soon as `document.visibilityState`
 * becomes "hidden", which is what Android reports once the app leaves the
 * foreground. A browser keeps its page visible, so the page keeps its state:
 * `hidden` always answers false, `visibilityState` always "visible", and the
 * `visibilitychange` events stop at the browser's own capture listener instead
 * of reaching the page's.
 *
 * The playback events tell [BackgroundPlayback] whether a page still has sound,
 * so the app can hold a foreground service while it does. Added at document
 * start, so the page's own scripts never see a hidden document, and in every
 * frame. Each frame answers for itself under its own id, so a parent that falls
 * silent does not hide a player inside one of its frames.
 *
 * The script is idempotent.
 */
internal val MEDIA_BACKGROUND_SCRIPT = """
    (function () {
      if (window.__taraMedia) return;
      window.__taraMedia = true;
      try {
        var proto = Document.prototype;
        Object.defineProperty(proto, 'hidden', {
          configurable: true,
          get: function () { return false; }
        });
        Object.defineProperty(proto, 'visibilityState', {
          configurable: true,
          get: function () { return 'visible'; }
        });
        Object.defineProperty(proto, 'webkitHidden', {
          configurable: true,
          get: function () { return false; }
        });
        Object.defineProperty(proto, 'webkitVisibilityState', {
          configurable: true,
          get: function () { return 'visible'; }
        });
      } catch (e) {}
      // A capture listener on the way down runs before the page's own, and
      // stopImmediatePropagation keeps the event from ever reaching it.
      function swallow(event) { event.stopImmediatePropagation(); }
      ['visibilitychange', 'webkitvisibilitychange'].forEach(function (name) {
        window.addEventListener(name, swallow, true);
        document.addEventListener(name, swallow, true);
      });

      // One id per document: a frame's answer is only ever about that frame.
      var frameId = Math.random().toString(36).slice(2);
      var lastPlaying = null;
      var lastVideo = null;
      var lastAudible = null;
      var lastTitle = null;
      // Players a page keeps outside its document (`new Audio(url).play()`):
      // remembered from their first play(), so they count and pause too.
      var detached = new Set();
      try {
        var nativePlay = HTMLMediaElement.prototype.play;
        HTMLMediaElement.prototype.play = function () {
          if (!this.__taraWatched) {
            this.__taraWatched = true;
            var element = this;
            ['play', 'playing', 'pause', 'ended', 'emptied', 'volumechange'].forEach(function (name) {
              element.addEventListener(name, function (event) {
                // Only a player that plays stays remembered: a page that makes
                // a new Audio per sound does not pile up finished ones. Its
                // next play() remembers it again.
                // Events can arrive after a quicker pause()/play() pair, so the
                // player's own state decides, not the event's name.
                if (!element.paused && !element.ended) detached.add(element);
                else detached.delete(element);
                report();
              });
            });
          }
          var player = this;
          detached.add(player);
          var result = nativePlay.apply(player, arguments);
          // A refused play() (no user gesture) fires no pause event: forget the
          // player here. The page still gets the rejection from `result`.
          try {
            if (result && result.catch) {
              result.catch(function () { if (player.paused) detached.delete(player); });
            }
          } catch (e) {}
          return result;
        };
      } catch (e) {}
      function allMedia() {
        var list = [];
        try {
          var inDocument = document.querySelectorAll('video,audio');
          for (var i = 0; i < inDocument.length; i++) list.push(inDocument[i]);
        } catch (e) {}
        detached.forEach(function (m) { if (list.indexOf(m) < 0) list.push(m); });
        return list;
      }
      function mediaState() {
        var state = { playing: false, video: false, audible: false };
        try {
          var media = allMedia();
          for (var i = 0; i < media.length; i++) {
            var m = media[i];
            if (m.paused || m.ended) continue;
            state.playing = true;
            if (!m.muted && m.volume > 0) state.audible = true;
            if (typeof HTMLVideoElement !== 'undefined' && m instanceof HTMLVideoElement) {
              state.video = true;
            }
          }
        } catch (e) {}
        return state;
      }
      function send(playing, video, title, audible) {
        try { $MEDIA_BRIDGE_NAME.onMediaState(frameId, playing, video, title, audible); } catch (e) {}
      }
      function report() {
        var state = mediaState();
        var title = String(document.title || '');
        if (state.playing === lastPlaying && state.video === lastVideo && title === lastTitle &&
            state.audible === lastAudible) {
          return;
        }
        lastPlaying = state.playing;
        lastVideo = state.video;
        lastTitle = title;
        lastAudible = state.audible;
        send(state.playing, state.video, title, state.audible);
      }

      // The reader's Pause: this document and every frame under it, which gets
      // the same message and passes it on to its own frames in turn.
      function pauseHere() {
        held.length = 0;
        try {
          allMedia().forEach(function (m) { m.pause(); });
        } catch (e) {}
        try {
          for (var i = 0; i < window.frames.length; i++) {
            window.frames[i].postMessage('__tara_pause_all__', '*');
          }
        } catch (e) {}
      }
      window.__taraPauseAll = pauseHere;
      // Another app takes the sound for a moment, a call say: what plays waits
      // for it here and in every frame, and goes on after it.
      var held = [];
      function holdHere(on) {
        try {
          if (on) {
            allMedia().forEach(function (m) {
              if (m.paused || m.ended || m.muted) return;
              held.push(m);
              m.pause();
            });
          } else {
            held.splice(0).forEach(function (m) { if (m.paused) m.play(); });
          }
        } catch (e) {}
        try {
          for (var i = 0; i < window.frames.length; i++) {
            window.frames[i].postMessage(on ? '__tara_hold_all__' : '__tara_go_on__', '*');
          }
        } catch (e) {}
      }
      window.__taraHold = holdHere;
      window.addEventListener('message', function (event) {
        if (event.data === '__tara_pause_all__') pauseHere();
        if (event.data === '__tara_hold_all__') holdHere(true);
        if (event.data === '__tara_go_on__') holdHere(false);
      });

      // Media events do not bubble, but their capture phase passes the document.
      ['play', 'playing', 'pause', 'ended', 'emptied', 'volumechange'].forEach(function (name) {
        document.addEventListener(name, report, true);
      });
      document.addEventListener('DOMContentLoaded', report, true);
      // A frame that navigates away is not playing anything any more: its id
      // must not keep the service alive after the document is gone.
      function leaving() {
        lastPlaying = false;
        lastVideo = false;
        lastAudible = false;
        lastTitle = '';
        send(false, false, '', false);
      }
      window.addEventListener('pagehide', leaving);
      window.addEventListener('unload', leaving);
      // A player can fall silent without one of those events (a stalled stream,
      // a stopped live feed); a slow check keeps the service honest.
      setInterval(report, 5000);
    })()
""".trimIndent()

/**
 * Which frames of which pages have sound.
 *
 * A page may hold several frames at once: the top
 * document, an embedded player, an ad. Each frame answers only for itself, so
 * the top document going quiet does not hide a player in a frame, and a frame
 * that navigates away stops counting once it says so ([remove] drops a page
 * that is gone altogether).
 *
 * Android-free on purpose: plain Kotlin, so a unit test can drive it. Main
 * thread only, from [BackgroundPlayback].
 */
internal class PlaybackFrames<K : Any> {
    private data class Frame(val video: Boolean)

    /** Each owner's frames that are playing, with whether they play video. */
    private val playing = LinkedHashMap<K, LinkedHashMap<String, Frame>>()

    /** The owners that play, from the one that started first to the newest. */
    private val recency = LinkedHashSet<K>()

    /**
     * One frame's answer. Only a frame that plays is kept, so a page's frames
     * cannot pile up across the documents it loads.
     */
    fun update(owner: K, frameId: String, playing: Boolean, video: Boolean) {
        if (frameId.isEmpty()) return
        val ownerWasPlaying = this.playing[owner]?.isNotEmpty() == true
        val frames = this.playing.getOrPut(owner) { LinkedHashMap() }
        if (playing) {
            val frameWasPlaying = frames.containsKey(frameId)
            frames[frameId] = Frame(video)
            // A frame that starts is the newest sound, even when its page
            // already had some: the Pause action belongs to it from now on.
            if (!ownerWasPlaying || !frameWasPlaying) {
                recency.remove(owner)
                recency.add(owner)
            }
        } else {
            frames.remove(frameId)
        }
        if (frames.isEmpty()) {
            this.playing.remove(owner)
            recency.remove(owner)
        }
    }

    /** The page is gone: so is its sound. */
    fun remove(owner: K) {
        playing.remove(owner)
        recency.remove(owner)
    }

    /** Everything was paused on purpose: nothing plays anywhere. */
    fun clear() {
        playing.clear()
        recency.clear()
    }

    fun anyPlaying(): Boolean = playing.isNotEmpty()

    fun anyVideoPlaying(): Boolean = playing.values.any { frames ->
        frames.values.any { it.video }
    }

    fun ownerPlaysVideo(owner: K): Boolean = playing[owner]?.values?.any { it.video } == true

    fun ownerPlays(owner: K): Boolean = playing[owner]?.isNotEmpty() == true

    /** Every page with sound, for the reader's Pause. */
    fun playingOwners(): List<K> = playing.keys.toList()

    /**
     * The page that most recently started playing: the Pause action's target
     * and the notification's title. A page that stops hands the lead to the
     * newest one still playing.
     */
    fun latestPlayingOwner(): K? = recency.lastOrNull()
}

/**
 * Holds a foreground service while a page is playing, so a video or a radio
 * keeps running once the reader leaves the app, and keeps the pages that own
 * the sound for the notification's Pause action.
 *
 * Main thread only.
 */
internal object BackgroundPlayback {
    /** A paused page waits this long before its service goes: a seek is not a stop. */
    private const val STOP_DELAY_MS = 1_000L

    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null

    private val frames = PlaybackFrames<PageView>()

    /** Each page's frames that can be heard; a muted video takes no one's sound away. */
    private val audible = HashMap<PageView, HashSet<String>>()

    /** The title each playing page last reported, for the notification. */
    private val titles = HashMap<PageView, String>()

    /** Pages that fell silent in the background, waiting to rest. */
    private val rests = HashMap<PageView, Runnable>()

    /** The pages that run on a private profile: their notification stays generic. */
    private val privatePages = HashSet<PageView>()

    private var started = false
    private var notifiedTitle = ""
    private var notifiedPrivate = false

    private val stop = Runnable {
        // Another frame may have started in the meantime: only go when all of
        // them, in every live page, are quiet.
        if (frames.anyPlaying()) refresh() else stopService()
    }

    /**
     * A frame's answer: whether it still has something playing, and whether it
     * is a video. Every frame of every page counts, so one that stops while
     * another still plays keeps the service; [STOP_DELAY_MS] rides out a pause
     * that is only a moment between two elements of the same player.
     */
    fun report(
        context: Context,
        view: PageView,
        frameId: String,
        playing: Boolean,
        video: Boolean,
        title: String,
        isPrivate: Boolean,
        heard: Boolean = playing,
    ) {
        val app = context.applicationContext
        main.post {
            appContext = app
            if (view.isDestroyed) return@post
            frames.update(view, frameId, playing, video)
            audible.getOrPut(view) { HashSet() }.run { if (playing && heard) add(frameId) else remove(frameId) }
            if (isPrivate) privatePages.add(view)
            // A private page's title is never the notification's to show.
            if (playing) titles[view] = if (isPrivate) "" else title
            else if (!frames.ownerPlays(view)) titles.remove(view)
            if (frames.ownerPlays(view)) {
                // Sound again in a page whose window is away (the next track
                // of a playlist): it runs on once more.
                rests.remove(view)?.let { main.removeCallbacks(it) }
                view.updateActive()
            } else if (view.windowVisibility != View.VISIBLE && !rests.containsKey(view)) {
                // Fell silent while the app is away: after the same grace as the
                // service it rests, as it would without any sound. A track that
                // starts in between keeps it.
                val rest = Runnable {
                    rests.remove(view)
                    view.updateActive()
                }
                rests[view] = rest
                main.postDelayed(rest, STOP_DELAY_MS)
            }
            refresh()
        }
    }

    /** A page is gone: its sound is too. */
    fun released(view: PageView) {
        main.post {
            frames.remove(view)
            audible.remove(view)
            titles.remove(view)
            privatePages.remove(view)
            rests.remove(view)?.let { main.removeCallbacks(it) }
            if (fullscreenOwner === view) fullscreenOwner = null
            updatePictureInPicture()
            heldPages = heldPages - view
            if (!frames.anyPlaying()) {
                main.removeCallbacks(stop)
                SoundFocus.settle()
                stopService()
            } else {
                refresh()
            }
        }
    }

    /**
     * The notification's Pause action: every page with sound is silenced (its
     * own document and every frame under it), then the service goes.
     */
    fun pauseAll() {
        main.post {
            main.removeCallbacks(stop)
            // The ones silenced for a call have the same answer: they do not go on after it.
            (frames.playingOwners() + heldPages).distinct().forEach { owner ->
                // A page may have been destroyed between its last report and now.
                runCatching { owner.evaluateJavascript(PAUSE_ALL_SCRIPT) }
            }
            frames.clear()
            audible.clear()
            titles.clear()
            privatePages.clear()
            updatePictureInPicture()
            heldPages = emptyList()
            SoundFocus.stopWaiting()
            SoundFocus.settle()
            stopService()
        }
    }

    /** The page whose video is on the whole screen, if any: PiP is about it alone. */
    private var fullscreenOwner: PageView? = null

    /** A page went to the whole screen. */
    fun fullscreenStarted(view: PageView) {
        main.post {
            fullscreenOwner = view
            updatePictureInPicture()
        }
    }

    /** The page's full screen ended. */
    fun fullscreenEnded(view: PageView) {
        main.post {
            if (fullscreenOwner === view) fullscreenOwner = null
            updatePictureInPicture()
        }
    }

    /** Whether a frame of this page plays right now. Main thread. */
    fun isPlaying(view: PageView): Boolean = frames.ownerPlays(view)

    /** Whether any page plays right now. Main thread. */
    val isPlayingAnything: Boolean get() = frames.anyPlaying()

    /** A page's title changed: the notification follows while it plays. */
    fun titleChanged(view: PageView) {
        main.post { if (frames.ownerPlays(view)) refresh() }
    }

    /**
     * The app is in front again. A start the system refused earlier (the page
     * began to play while the app was not allowed to start the service) is
     * retried now; a running service is left alone, and nothing playing does
     * nothing.
     */
    fun appResumed() {
        main.post { if (!started && frames.anyPlaying()) refresh() }
    }

    /** PiP is armed only while the fullscreen page itself plays a video. */
    private fun updatePictureInPicture() {
        val owner = fullscreenOwner
        PictureInPicture.videoPlayingChanged(owner != null && frames.ownerPlaysVideo(owner))
    }

    /**
     * Brings the service and the notification in line with the frames: nothing
     * playing stops it (after the pause's grace), anything playing starts it or
     * retitles it for the page that owns the sound.
     */
    private fun refresh() {
        val anyPlaying = frames.anyPlaying()
        updatePictureInPicture()
        if (audible.values.any { it.isNotEmpty() }) SoundFocus.take(appContext) else SoundFocus.settle()
        if (!anyPlaying) {
            main.removeCallbacks(stop)
            if (started) main.postDelayed(stop, STOP_DELAY_MS)
            return
        }
        main.removeCallbacks(stop)
        val owner = frames.latestPlayingOwner() ?: return
        start(owner)
    }

    /** Another app plays now for good, or only for a moment ([held] true, then false). */
    private fun soundTaken(held: Boolean?) {
        if (held == null) {
            pauseAll()
            return
        }
        val pages = if (held) frames.playingOwners().also { heldPages = it } else heldPages.also { heldPages = emptyList() }
        pages.forEach { it.evaluateJavascript("window.__taraHold && window.__taraHold($held)") }
    }

    private var heldPages: List<PageView> = emptyList()

    /**
     * The phone's sound belongs to one app at a time: a page that can be heard
     * takes it from the music player, and gives way to a call.
     */
    private object SoundFocus {
        /** Between two tracks the sound is kept, so nobody else starts in the gap. */
        private const val KEEP_MS = 5_000L

        private var held = false
        private var waiting = false
        private var manager: AudioManager? = null
        private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setOnAudioFocusChangeListener(::changed, main)
            .build()
        private val giveBack = Runnable {
            // Paused for a call: the sound comes back to these pages after it.
            if (waiting || !held) return@Runnable
            held = false
            manager?.abandonAudioFocusRequest(request)
        }

        fun take(context: Context?) {
            // During a call the frames fall silent one after the other: what
            // is left of them does not end the wait for the sound.
            if (waiting) return
            main.removeCallbacks(giveBack)
            if (held) return
            val audio = manager ?: context?.getSystemService(AudioManager::class.java)?.also { manager = it } ?: return
            held = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        /** The reader paused: nothing goes on by itself after the call. */
        fun stopWaiting() {
            waiting = false
        }

        fun settle() {
            main.removeCallbacks(giveBack)
            if (held) main.postDelayed(giveBack, KEEP_MS)
        }

        private fun changed(change: Int) {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    held = false
                    waiting = false
                    soundTaken(null)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    waiting = true
                    soundTaken(true)
                }
                AudioManager.AUDIOFOCUS_GAIN -> if (waiting) {
                    waiting = false
                    soundTaken(false)
                }
            }
        }
    }

    private fun start(owner: PageView) {
        val app = appContext ?: return
        val isPrivate = privatePages.contains(owner)
        // The page's own title, not that of the frame that plays: an embedded
        // player reports its frame's title, the reader knows the page's.
        val title = if (isPrivate) "" else owner.title?.takeIf { it.isNotBlank() } ?: titles[owner].orEmpty()
        // Already posting exactly this: a repeated answer needs no new intent.
        if (started && title == notifiedTitle && isPrivate == notifiedPrivate) return
        val intent = MediaPlaybackService.startIntent(app, title, isPrivate)
        // Playback starts from a tap, so the app is in the foreground; a start
        // the system still refuses (a moment's lag) is no reason to crash.
        try {
            ContextCompat.startForegroundService(app, intent)
            started = true
            notifiedTitle = title
            notifiedPrivate = isPrivate
        } catch (e: Exception) {
            Log.w("BackgroundPlayback", "Could not start playback service", e)
        }
    }

    private fun stopService() {
        val app = appContext ?: return
        started = false
        notifiedTitle = ""
        notifiedPrivate = false
        runCatching { app.stopService(MediaPlaybackService.intent(app)) }
    }
}

/**
 * Stops every media element in the page, the reader's Pause. A page that got
 * the script pauses its own document and passes the message on to its frames;
 * one without it falls back to its top document alone.
 */
internal const val PAUSE_ALL_SCRIPT =
    "window.__taraPauseAll ? window.__taraPauseAll() " +
        ": document.querySelectorAll('video,audio').forEach(function (m) { m.pause(); })"

/** The page's side of [BackgroundPlayback]. */
internal class MediaBridge(
    private val context: Context,
    private val view: PageView,
    /** A private page's title never leaves the phone's lock screen. */
    private val isPrivate: Boolean,
    /** The private page's lock ID: while it is locked, nothing of it plays. */
    private val privateLockId: () -> String? = { null },
) {
    /** What the page script's `onMediaState` was called with. */
    fun onMediaState(args: JSONArray) = onMediaState(
        frameId = args.optString(0),
        playing = args.optBoolean(1),
        playingVideo = args.optBoolean(2),
        title = args.optString(3),
        audible = args.optBoolean(4),
    )

    private fun onMediaState(frameId: String, playing: Boolean, playingVideo: Boolean, title: String, audible: Boolean) {
        if (playing && PrivateTabLock.state.value.isLocked(privateLockId())) {
            // Behind its cover a locked page stays silent: it is paused at
            // once, and no notification or player ever learns of it.
            view.evaluateJavascript(PAUSE_ALL_SCRIPT)
            BackgroundPlayback.report(context, view, frameId, false, false, "", isPrivate)
            return
        }
        BackgroundPlayback.report(context, view, frameId, playing, playingVideo, title, isPrivate, audible)
    }
}

/**
 * Whether a web video is on the whole screen, for Picture in Picture.
 *
 * A fullscreen video already sits on the window above the app, so the system's
 * PiP window shows exactly it; the activity only has to say that leaving the
 * app is allowed to put it there. Set from the browser's own fullscreen state,
 * and only while some page actually plays video: a fullscreen photo or a
 * fullscreen game must not arm it.
 */
internal object PictureInPicture {
    private var fullscreen by mutableStateOf(false)
    private var videoPlaying by mutableStateOf(false)

    /** A fullscreen page with a playing video: leaving the app may enter PiP. */
    val fullscreenVideoActive: Boolean get() = fullscreen && videoPlaying

    fun fullscreenChanged(active: Boolean) {
        fullscreen = active
    }

    /** The fullscreen page itself plays a video, from [BackgroundPlayback]. Main thread. */
    fun videoPlayingChanged(playing: Boolean) {
        videoPlaying = playing
    }
}

/**
 * A page of the browser, which keeps playing once the app is left: while a
 * frame of it plays, it runs on without its window; a silent one rests.
 */
internal class BrowserPageView(context: Context, dataContext: String?) : PageView(context, dataContext) {
    init {
        keepsRunning = { BackgroundPlayback.isPlaying(this) }
        UserScripts.follow(this)
    }

    /**
     * HTTPS-only mode: every address the app loads in this page passes here
     * first, and a non-null answer is loaded in its place.
     */
    var addressRewrite: ((String) -> String?)? = null

    /**
     * The picture on its way to a search engine, kept until the result is in
     * the page: an upload that failed is tried again with it.
     */
    private var imageSearch: ImageSearch? = null

    fun searchImage(search: ImageSearch) {
        imageSearch = search
        post(search.url, search.contentType, search.body())
    }

    /** A document took the page: any other than the upload's own ends the search. */
    fun documentCommitted(url: String?) {
        if (url != imageSearch?.url) imageSearch = null
    }

    override fun loadUrl(url: String) {
        imageSearch?.takeIf { it.url == url }?.let {
            searchImage(it)
            return
        }
        imageSearch = null
        val address = addressRewrite?.invoke(url) ?: url
        // Decided here, so the request need not wait for the main thread, which
        // is busy putting the page on screen at that very moment.
        load(address, settled = !(BuildConfig.DEBUG && StoreScreenshots.standIn(address) != null))
    }
}
