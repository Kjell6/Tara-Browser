/**
 * The browser process's side of the app's pages: which scripts a page gets,
 * what they say back, which requests load, and what a page's window asked for.
 * The Kotlin side is `engine/PageView.kt` and `engine/Engine.kt`.
 *
 * Every GeckoSession has a chrome window of its own with an event dispatcher
 * that reaches its Java object. Everything about one page goes through that.
 */
import { EventDispatcher } from "resource://gre/modules/Messaging.sys.mjs";
import { gAutofillManager } from "resource://gre/modules/GeckoViewAutofill.sys.mjs";
import { GeckoViewAutoFillParent } from "resource:///actors/GeckoViewAutoFillParent.sys.mjs";
import { GeckoViewPermissionProcessParent } from "resource:///actors/GeckoViewPermissionProcessParent.sys.mjs";
import { userScriptCode } from "resource://android/assets/gecko/TaraUserScripts.sys.mjs";

const lazy = {};
ChromeUtils.defineESModuleGetters(lazy, {
  AddonManager: "resource://gre/modules/AddonManager.sys.mjs",
  AddonManagerPrivate: "resource://gre/modules/AddonManager.sys.mjs",
  TranslationsParent: "resource://gre/actors/TranslationsParent.sys.mjs",
  XPIExports: "resource://gre/modules/addons/XPIExports.sys.mjs",
  setTimeout: "resource://gre/modules/Timer.sys.mjs",
});

const ACTOR = "TaraPage";
const BASE = "resource://android/assets/gecko/";

/** Chrome window -> { scripts, filters, zoom, scheme } of the page in it. */
const pages = new WeakMap();

const shared = () => Services.ppmm.sharedData;

function browserOf(window) {
  return window.browser || window.document.querySelector("browser");
}

function dispatcherOf(window) {
  return window?.WindowEventDispatcher;
}

/** Hands a page's script list to the processes its documents run in. */
function publish(window) {
  const page = pages.get(window);
  const id = browserOf(window)?.browsingContext?.browserId;
  if (!page || !id) {
    return;
  }
  if (page.publishedId && page.publishedId !== id) {
    shared().delete(`tara:page:${page.publishedId}`);
  }
  page.publishedId = id;
  shared().set(`tara:page:${id}`, {
    scripts: page.scripts,
  });
  shared().flush();
}

/** The page's zoom and light or dark look, which belong to its document's place. */
function applyLook(window) {
  const page = pages.get(window);
  const context = browserOf(window)?.browsingContext;
  if (!page || !context) {
    return;
  }
  if (page.zoom && context.fullZoom !== page.zoom) {
    context.fullZoom = page.zoom;
  }
  if (page.scheme && context.prefersColorSchemeOverride !== page.scheme) {
    context.prefersColorSchemeOverride = page.scheme;
  }
}

/** Sends a finished form with the page, as if its own site had. */
function post(window, { url, type, body }) {
  const bytes = Cc["@mozilla.org/io/string-input-stream;1"].createInstance(
    Ci.nsIStringInputStream
  );
  bytes.setByteStringData(atob(body));
  const data = Cc["@mozilla.org/network/mime-input-stream;1"].createInstance(
    Ci.nsIMIMEInputStream
  );
  data.addHeader("Content-Type", type);
  data.setData(bytes);
  browserOf(window).browsingContext.loadURI(Services.io.newURI(url), {
    triggeringPrincipal: Services.scriptSecurityManager.getSystemPrincipal(),
    postData: data,
  });
}

/** Where a page's data lives: its jar, and in memory only for one in private mode. */
const attributesOf = ({ contextId, inPrivate }) => ({
  ...(contextId ? { geckoViewSessionContextId: contextId } : {}),
  ...(inPrivate ? { privateBrowsingId: 1 } : {}),
});

/** Jars lose what they keep on the phone, not what private mode holds in memory. */
async function clearOutsidePrivateMode({ contextIds }) {
  for (const contextId of contextIds || []) {
    const jar = { geckoViewSessionContextId: contextId, privateBrowsingId: 0 };
    const failed = await new Promise(resolve =>
      Services.clearData.deleteDataFromOriginAttributesPattern(jar, {
        onDataDeleted: resolve,
      })
    );
    if (failed) {
      throw new Error(`Not all of a jar went: ${failed}`);
    }
    // As the engine does for a whole jar, around its bug 1537882.
    Services.qms.clearStoragesForOriginAttributesPattern(JSON.stringify(jar));
  }
}

/** The `Cookie` header the engine would send to an address, from one jar. */
function cookiesFor({ url, contextId, inPrivate }) {
  const uri = Services.io.newURI(url);
  const now = Date.now();
  return Services.cookies
    .getCookiesFromHost(uri.host, attributesOf({ contextId, inPrivate }), /* the longest path first */ true)
    .filter(cookie => {
      const domain = cookie.host.startsWith(".")
        ? uri.host === cookie.host.slice(1) || uri.host.endsWith(cookie.host)
        : uri.host === cookie.host;
      const path = uri.filePath;
      const under =
        path === cookie.path ||
        (path.startsWith(cookie.path) &&
          (cookie.path.endsWith("/") || path[cookie.path.length] === "/"));
      return (
        domain &&
        under &&
        (!cookie.isSecure || uri.schemeIs("https")) &&
        (cookie.isSession || cookie.expiry > now)
      );
    })
    .map(cookie => `${cookie.name}=${cookie.value}`)
    .join("; ");
}

/** The longest the engine keeps any cookie. */
const LASTING_MS = 400 * 24 * 60 * 60 * 1000;

function setCookie(cookie, expiry, attributes = {}) {
  Services.cookies.add(
    cookie.host,
    cookie.path,
    cookie.name,
    cookie.value,
    cookie.isSecure,
    cookie.isHttpOnly,
    /* only for this run */ false,
    Services.cookies.maybeCapExpiry(expiry),
    attributes,
    cookie.sameSite,
    cookie.isSecure ? Ci.nsICookie.SCHEME_HTTPS : Ci.nsICookie.SCHEME_UNSET,
    /* partitioned */ false
  );
}

/**
 * A cookie "until the browser closes" stays: on a phone the app is closed all
 * day long without anyone doing it, and each time would be a logout. Private
 * pages have jars of their own, which go with them.
 */
function onCookie(subject) {
  const change = subject?.QueryInterface?.(Ci.nsICookieNotification);
  if (
    change?.action !== Ci.nsICookieNotification.COOKIE_ADDED &&
    change?.action !== Ci.nsICookieNotification.COOKIE_CHANGED
  ) {
    return;
  }
  const cookie = change.cookie;
  const attributes = cookie?.originAttributes;
  if (
    !cookie?.isSession ||
    cookie.isPartitioned ||
    attributes.geckoViewSessionContextId ||
    attributes.partitionKey ||
    attributes.privateBrowsingId
  ) {
    return;
  }
  setCookie(cookie, Date.now() + LASTING_MS, attributes);
}

/** Takes over what the browser before this one remembered. */
function addCookies({ cookies }) {
  const from = Date.now();
  for (const cookie of cookies || []) {
    try {
      setCookie(
        { ...cookie, sameSite: cookie.sameSite < 0 ? Ci.nsICookie.SAMESITE_UNSET : cookie.sameSite },
        cookie.expiry || Date.now() + LASTING_MS
      );
    } catch (e) {
      // One the engine finds malformed is no reason to lose the others.
    }
  }
  if (cookies?.length) {
    Services.prefs.setStringPref(MOVED_PREF, `${from},${Date.now() + 1}`);
  }
}

const overrides = () =>
  Cc["@mozilla.org/security/certoverride;1"].getService(
    Ci.nsICertOverrideService
  );

/** Site -> the certificate its last failed connection showed; the engine keeps it to itself. */
const refused = new Map();

function onStop(subject) {
  if (!(subject instanceof Ci.nsIHttpChannel) || Components.isSuccessCode(subject.status)) {
    return;
  }
  const certificate = subject.securityInfo?.serverCert;
  if (!certificate) {
    return;
  }
  refused.delete(subject.URI.prePath);
  refused.set(subject.URI.prePath, certificate.getBase64DERString());
  if (refused.size > 20) {
    refused.delete(refused.keys().next().value);
  }
}

/** Lets one site through with the very certificate the reader accepted. */
function trustCertificate({ url, contextId, inPrivate, certificate }) {
  const uri = Services.io.newURI(url);
  const cert = Cc["@mozilla.org/security/x509certdb;1"]
    .getService(Ci.nsIX509CertDB)
    .constructX509FromBase64(certificate);
  overrides().rememberValidityOverride(
    uri.asciiHost,
    uri.port,
    attributesOf({ contextId, inPrivate }),
    cert,
    /* until the app ends */ true
  );
}

function mainActor(window) {
  const global = browserOf(window)?.browsingContext?.currentWindowGlobal;
  return global?.getActor(ACTOR);
}

/** How long a page the engine is ready for may show nothing new before it counts as done. */
const NOTHING_TO_SHOW_MS = 10000;

/** The engine's own translator of the document in the page. Throws where it has none. */
const translatorOf = window =>
  browserOf(window).browsingContext.currentWindowGlobal.getActor("Translations");

/** Settles once translated text shows, or it is clear that none will. */
function translationShows(window, actor, run) {
  const { languageState } = actor;
  return new Promise((resolve, reject) => {
    let timer = 0;
    let settled = false;
    const settle = (done, value) => {
      settled = true;
      window.clearTimeout(timer);
      window.removeEventListener("TranslationsParent:LanguageState", look);
      done(value);
    };
    const look = () => {
      // Asking for a new actor here would report its state, and so ask again.
      const { currentWindowGlobal } = browserOf(window).browsingContext;
      if (currentWindowGlobal?.getExistingActor("Translations") !== actor) {
        settle(reject, new Error("Another document"));
      } else if (pages.get(window)?.translation !== run) {
        if (languageState.requestedLanguagePair) {
          // The reader changed their mind while the engine started.
          actor.restorePage();
        }
        settle(reject, new Error("No longer wanted"));
      } else if (!languageState.requestedLanguagePair) {
        if (!run.starting) {
          settle(reject, new Error(languageState.error || "Not translated"));
        }
      } else if (languageState.hasVisibleChange) {
        settle(resolve);
      } else if (languageState.isEngineReady && !timer) {
        timer = window.setTimeout(() => settle(resolve), NOTHING_TO_SHOW_MS);
      }
    };
    window.addEventListener("TranslationsParent:LanguageState", look);
    // The start itself ends only once every frame in the page has started too:
    // what counts is the state, unless the start came to nothing.
    run.started.finally(() => {
      run.starting = false;
      if (!settled) {
        look();
      }
    });
    look();
  });
}

/** Firefox's page translation, for the app's own menu. */
const PAGE_TRANSLATION = {
  /** The page's language as it reads now; it may have grown since the engine last looked. */
  async "Tara:PageLanguage"(window) {
    const actor = translatorOf(window);
    if (!actor.languageState.requestedLanguagePair) {
      actor.languageState.detectedLanguages = null;
    }
    const languages = await actor.getLangTags();
    pages.get(window).translatable = actor;
    return languages?.docLangTag;
  },

  async "Tara:TranslatePage"(window, { source, target }) {
    const page = pages.get(window);
    const actor = translatorOf(window);
    if (page.translatable !== actor) {
      throw new Error("Not the document whose language was read");
    }
    // Asked twice, the engine would load the page again.
    const started = actor.languageState.requestedLanguagePair
      ? Promise.resolve()
      : actor.translate({ sourceLanguage: source, targetLanguage: target }, false);
    page.translation = { starting: true, started: started.catch(e => console.error("Tara:", e)) };
    await translationShows(window, actor, page.translation);
    return true;
  },

  "Tara:PageTranslated": window => !!translatorOf(window).languageState.requestedLanguagePair,

  /** What Firefox tells its pages when the find bar opens; on Android nobody does. */
  "Tara:TranslateAll"(window) {
    for (const context of browserOf(window).browsingContext.getAllBrowsingContextsInSubtree()) {
      context.currentWindowGlobal
        ?.getExistingActor("Translations")
        ?.sendAsyncMessage("Translations:FindBarOpen");
    }
  },

  /** Answers whether the page loads again, which is how the engine undoes a translation. */
  "Tara:ShowOriginal"(window) {
    const page = pages.get(window);
    const run = page.translation;
    page.translation = null;
    const actor = translatorOf(window);
    if (actor.languageState.requestedLanguagePair) {
      actor.restorePage();
      return true;
    }
    return !!run?.starting;
  },
};

/** One session's window: what the app asks of it. */
class PageListener {
  constructor(window) {
    this.window = window;
  }

  async onEvent(event, data, callback) {
    const { window } = this;
    try {
      switch (event) {
        case "Tara:Scripts": {
          const page = pages.get(window);
          page.scripts = data.scripts || [];
          page.filters = !!data.filters;
          publish(window);
          callback?.onSuccess(true);
          break;
        }
        case "Tara:Evaluate": {
          const actor = mainActor(window);
          if (!actor) {
            callback?.onSuccess(null);
            return;
          }
          callback?.onSuccess(
            await actor.sendQuery("Evaluate", {
              code: data.code,
              bridges: data.bridges || [],
            })
          );
          break;
        }
        case "Tara:Look": {
          const page = pages.get(window);
          page.zoom = data.zoom;
          page.scheme = data.scheme;
          applyLook(window);
          callback?.onSuccess(true);
          break;
        }
        case "Tara:Settled":
          pages.get(window).settled = Services.io.newURI(data.url).specIgnoringRef;
          break;
        case "Tara:Post":
          post(window, data);
          callback?.onSuccess(true);
          break;
        default:
          callback?.onSuccess(String((await PAGE_TRANSLATION[event](window, data || {})) ?? ""));
      }
    } catch (e) {
      // A document that goes away mid-question has no answer to give.
      if (event !== "Tara:Evaluate") {
        console.error("Tara:", event, e);
      }
      callback?.onSuccess(null);
    }
  }
}

function adopt(window) {
  if (pages.has(window)) {
    return;
  }
  pages.set(window, { scripts: [], filters: false, zoom: 0, scheme: "" });
  dispatcherOf(window).registerListener(new PageListener(window), [
    "Tara:Scripts",
    "Tara:Evaluate",
    "Tara:Look",
    "Tara:Settled",
    "Tara:Post",
    ...Object.keys(PAGE_TRANSLATION),
  ]);
  watchWindows(window);
  shareCookies(jarOf(window));
  // The page moved to another process: its place there starts out plain.
  window.addEventListener("DidChangeBrowserRemoteness", () => {
    publish(window);
    applyLook(window);
  }, true);
  window.addEventListener(
    "unload",
    () => {
      const id = pages.get(window)?.publishedId;
      if (id) {
        shared().delete(`tara:page:${id}`);
      }
      pages.delete(window);
    },
    { once: true }
  );
}

/**
 * A window a page asks for reaches the app with its address alone. Whether the
 * reader's tap opened it is said here, just before.
 */
function watchWindows(window) {
  const target = window.browserDOMWindow;
  if (!target) {
    return;
  }
  const report = (uri, info) => {
    dispatcherOf(window).sendRequest("Tara:WindowAsked", {
      uri: uri ? uri.displaySpec : "",
      gesture: !!info?.hasValidUserGestureActivation,
    });
  };
  // The engine's own object cannot be changed, so one of ours stands before it.
  window.browserDOMWindow = {
    QueryInterface: ChromeUtils.generateQI(["nsIBrowserDOMWindow"]),
    createContentWindow(uri, info, where, ...rest) {
      report(uri, info);
      return target.createContentWindow(uri, info, where, ...rest);
    },
    openURI(uri, info, where, ...rest) {
      report(uri, info);
      return target.openURI(uri, info, where, ...rest);
    },
    createContentWindowInFrame(uri, params, where, ...rest) {
      report(uri, params?.openWindowInfo);
      return target.createContentWindowInFrame(uri, params, where, ...rest);
    },
    openURIInFrame(uri, params, where, ...rest) {
      report(uri, params?.openWindowInfo);
      return target.openURIInFrame(uri, params, where, ...rest);
    },
    canClose: () => target.canClose(),
  };
}

/**
 * What an extension loads for its own pages, or from its script in a website.
 * That is between the reader and the extension: the app's blocker and its
 * link cleaning are for what websites do.
 */
function isExtensions(loadInfo) {
  const principal = loadInfo?.loadingPrincipal;
  return !!(principal?.addonPolicy || principal?.contentScriptAddonPolicy);
}

/** Every request a page makes, asked of the app before it leaves. */
function onRequest(subject) {
  if (!(subject instanceof Ci.nsIHttpChannel)) {
    return;
  }
  // A page with a jar of its own is a private one, or the sign-in: what it
  // loads stays in memory, for the jar's end does not reach the disk cache.
  if (subject.loadInfo?.originAttributes.geckoViewSessionContextId) {
    subject.loadFlags |= Ci.nsIRequest.INHIBIT_PERSISTENT_CACHING;
  }
  // The engine only looks at this mark in HTTPS-only mode, and first tries
  // https:// for everything else either way.
  if (subject.loadInfo && subject.URI.schemeIs("http") && staysPlain(subject.URI)) {
    subject.loadInfo.httpsOnlyStatus |= Ci.nsILoadInfo.HTTPS_ONLY_EXEMPT;
  }
  const channel = ChannelWrapper.get(subject);
  // After a redirect the wrapper still speaks for the request before it.
  if (channel.channel !== subject) {
    channel.channel = subject;
  }
  const window = channel.browserElement?.documentGlobal;
  const page = pages.get(window);
  if (!window || !page?.filters || isExtensions(subject.loadInfo)) {
    return;
  }
  // An address the app itself loads was decided before: it leaves at once,
  // and the app only hears of it.
  if (channel.type === "main_frame" && page.settled) {
    const settled =
      channel.method === "GET" && page.settled === subject.URI.specIgnoringRef;
    // The engine may move it to https:// on its way, which changes nothing.
    page.settled =
      settled && subject.URI.schemeIs("http") ? page.settled.replace(/^http:/, "https:") : "";
    if (settled) {
      dispatcherOf(window).sendRequest("Tara:Request", {
        url: channel.finalURL,
        type: channel.type,
        method: channel.method,
        settled: true,
      });
      return;
    }
  }
  // On the request itself, not on the wrapper: extensions share that one, and
  // whoever resumes it first would let the request go before the other's answer.
  subject.suspend();
  dispatcherOf(window)
    .sendRequestForResult("Tara:Request", {
      // The lists speak of a web socket's address as they do of any other.
      url: channel.finalURL.replace(/^ws/, "http"),
      type: channel.type,
      method: channel.method,
    })
    .then(
      answer => {
        // Before it goes on, or the request would still leave.
        try {
          if (answer === "block") {
            subject.loadInfo.requestBlockingReason =
              Ci.nsILoadInfo.BLOCKING_REASON_EXTENSION_WEBREQUEST;
            subject.cancel(Cr.NS_ERROR_ABORT);
          } else if (answer?.startsWith("stand-in ")) {
            subject.transparentRedirectTo(
              Services.io.newURI(answer.slice("stand-in ".length))
            );
          } else if (answer) {
            subject.redirectTo(Services.io.newURI(answer));
          }
        } finally {
          subject.resume();
        }
      },
      () => subject.resume()
    )
    .catch(e => console.error("Tara: request", e));
}

/**
 * The app keeps every site's answer itself, private pages apart, and asks
 * again when it changes. An answer the engine remembered would outlive that.
 */
function onPermission(subject, topic, change) {
  const permission = subject?.QueryInterface?.(Ci.nsIPermission);
  if (change === "added" && ASKED_BY_APP.has(permission?.type)) {
    Services.perms.removePermission(permission);
  }
}
const ASKED_BY_APP = new Set(["geolocation"]);

/** The one answer the engine keeps, for a page reads it: Site Settings changed it. */
function setNotifications({ host, choice }) {
  for (const permission of Services.perms.getAllByTypes(["desktop-notification"])) {
    if (permission.principal.host.replace(/^www\./, "") !== host) {
      continue;
    }
    if (choice) {
      Services.perms.addFromPrincipal(
        permission.principal,
        permission.type,
        choice === "allow" ? Services.perms.ALLOW_ACTION : Services.perms.DENY_ACTION,
        Services.perms.EXPIRE_NEVER
      );
    } else {
      Services.perms.removePermission(permission);
    }
  }
}

/** The engine's own exception for a site: what is inside its pages keeps the cookies it has elsewhere. */
const SHARES_COOKIES = "trackingprotection";
/** The same for a page in private mode. */
const SHARES_COOKIES_PRIVATELY = "trackingprotection-pb";

/** The hosts with that exception, `www.` left off. */
let sharingHosts = [];

/**
 * Gives a jar its exceptions: the shared one, or a private page's own. They
 * last until the app closes, so nothing about a private page is written down.
 */
function shareCookies(originAttributes) {
  for (const host of sharingHosts) {
    try {
      const principal = Services.scriptSecurityManager.createContentPrincipal(
        Services.io.newURI(`https://${host}`),
        originAttributes
      );
      const { ALLOW_ACTION, EXPIRE_SESSION } = Services.perms;
      const type = originAttributes.privateBrowsingId ? SHARES_COOKIES_PRIVATELY : SHARES_COOKIES;
      Services.perms.addFromPrincipal(principal, type, ALLOW_ACTION, EXPIRE_SESSION);
    } catch (e) {
      console.error("Tara:", host, e);
    }
  }
}

/** The jar a page was opened with. It is on the page's element before anything loads. */
function jarOf(window) {
  const id = browserOf(window)?.getAttribute("geckoViewSessionContextId");
  return attributesOf({
    contextId: id,
    inPrivate: window.browsingContext.usePrivateBrowsing,
  });
}

function setSharedCookies({ hosts }) {
  sharingHosts = hosts || [];
  Services.perms.removeByType(SHARES_COOKIES);
  Services.perms.removeByType(SHARES_COOKIES_PRIVATELY);
  shareCookies({});
  for (const window of Services.wm.getEnumerator("navigator:geckoview")) {
    shareCookies(jarOf(window));
  }
}

/** Hosts the reader chose to open over HTTP, until the app closes. */
const plainHosts = new Set();
const plainHost = host => host.toLowerCase().replace(/\.$/, "");

/** Names that can only be reached on the reader's own network, where no certificate can exist. */
const LOCAL_SUFFIXES = [".local", ".localhost", ".internal", ".lan", ".home.arpa"];

/**
 * Whether an http:// address stays as it is in HTTPS-only mode: it is local or
 * a bare number, it names a port of its own (a development server), or the
 * reader chose to go on without.
 */
function staysPlain(uri) {
  const host = plainHost(uri.asciiHost);
  return (
    (uri.port !== -1 && uri.port !== 80) ||
    !host.includes(".") ||
    host.includes(":") ||
    /^[\d.]+$/.test(host) ||
    LOCAL_SUFFIXES.some(suffix => host.endsWith(suffix)) ||
    plainHosts.has(host)
  );
}

/** When the cookies of the browser before this one came over: [from, to], in ms. */
const MOVED_PREF = "tara.cookies.moved";

/**
 * When the reader first opened the sites whose storage outlived the history
 * that knew it, in ms by host. Without it such a site would look new at its
 * next visit, and clearing that day would end a sign-in from long before.
 */
const OLD_SITES_PREF = "tara.sites.old";

function oldSites() {
  try {
    return JSON.parse(Services.prefs.getStringPref(OLD_SITES_PREF, "{}"));
  } catch {
    return {};
  }
}

function setOldSites(sites) {
  Services.prefs.setStringPref(OLD_SITES_PREF, JSON.stringify(sites));
}

const withoutWww = host => host.replace(/^www\./, "");

/** Whoever has something stored, private pages left out. */
function storedPrincipals() {
  return new Promise((resolve, reject) => {
    Services.qms.listOrigins().callback = request => {
      if (request.resultCode !== Cr.NS_OK) {
        reject(new Error("The engine cannot say who stored something"));
        return;
      }
      const principals = [];
      for (const origin of request.result) {
        try {
          const principal =
            Services.scriptSecurityManager.createContentPrincipalFromOrigin(origin);
          if (!principal.originAttributes.geckoViewSessionContextId) {
            principals.push(principal);
          }
        } catch {
          // Not a website's.
        }
      }
      resolve(principals);
    };
  });
}

/** Asks the engine's data service for a deletion, and fails when a part of it did. */
const deleting = begin =>
  new Promise((resolve, reject) =>
    begin({ onDataDeleted: failed => (failed ? reject(new Error(`Not deleted: ${failed}`)) : resolve()) })
  );

/** One after the other: each reads what the one before it wrote. */
let siteWork = Promise.resolve();
function afterSiteWork(work) {
  const done = siteWork.then(work);
  siteWork = done.catch(e => console.error("Tara:", e));
  return done;
}

/** The history lets go of pages, by host with their first visit. Only a site that has something stored is kept. */
function rememberSites(first) {
  return afterSiteWork(async () => {
    const principals = await storedPrincipals().catch(() => null);
    const stored = principals && new Set(principals.map(one => withoutWww(one.host)));
    const sites = oldSites();
    for (const [host, time] of Object.entries(first)) {
      sites[host] = Math.min(sites[host] ?? time, time);
    }
    setOldSites(Object.fromEntries(Object.entries(sites).filter(([host]) => stored?.has(host) ?? true)));
  });
}

/**
 * Takes back what sites stored from one moment to another. A cookie keeps the time it was
 * first set through every change, so a sign-in from before stays. Private pages
 * keep their own. Storage says nothing about its age: it goes only for sites
 * that were new, and that no older cookie speaks against.
 */
async function clearSince({ since, until, hosts, old }) {
  const remembered = rememberSites(old || {});
  const [movedFrom, movedTo] = Services.prefs
    .getStringPref(MOVED_PREF, "0,0")
    .split(",")
    .map(Number);
  const known = new Set();
  for (const cookie of Services.cookies.cookies) {
    const { originAttributes } = cookie;
    if (originAttributes.geckoViewSessionContextId) {
      continue;
    }
    const created = cookie.creationTime / 1000;
    const moved = created >= movedFrom && created <= movedTo;
    if (created < since || moved || created > until) {
      known.add(cookie.host.replace(/^\./, "").replace(/^www\./, ""));
      continue;
    }
    Services.cookies.remove(cookie.host, cookie.name, cookie.path, originAttributes);
  }
  await Promise.all([
    remembered,
    deleting(done => Services.clearData.deleteData(Ci.nsIClearDataService.CLEAR_ALL_CACHES, done)),
    afterSiteWork(() => clearSites(since, hosts || [], [...known])),
  ]);
}

async function clearSites(since, hosts, known) {
  const gone = new Set();
  const sites = oldSites();
  const recent = Object.keys(sites).filter(host => sites[host] >= since);
  for (const host of new Set([...hosts, ...recent])) {
    if (sites[host] < since || known.some(one => host === one || host.endsWith("." + one) || one.endsWith("." + host))) {
      continue;
    }
    delete sites[host];
    gone.add(host);
  }
  const principals = (await storedPrincipals()).filter(one => gone.has(withoutWww(one.host)));
  await Promise.all(
    principals.map(one =>
      deleting(done =>
        Services.clearData.deleteDataFromPrincipal(one, true, Ci.nsIClearDataService.CLEAR_DOM_QUOTA, done)
      )
    )
  );
  setOldSites(sites);
}

/** What every model has on one of its two sides; other pairs go through it. */
const PIVOT = "en";

/** The models a translation runs through, as "source,target". */
const modelsBetween = ({ source, target }) =>
  source === PIVOT || target === PIVOT
    ? [`${source},${target}`]
    : [`${source},${PIVOT}`, `${PIVOT},${target}`];

/** The bytes still to come before a pair can be translated. */
async function translationMissing(pair) {
  const needed = modelsBetween(pair);
  const records = [
    ...(await lazy.TranslationsParent.getRecordsForTranslatingToAndFromPair(
      pair.source,
      pair.target,
      /* the models from and to English too */ true
    )),
  ].filter(r => needed.includes(`${r.sourceLanguage},${r.targetLanguage}`));
  if (!needed.every(key => records.some(r => `${r.sourceLanguage},${r.targetLanguage}` === key))) {
    throw new Error(`No model for ${needed}`);
  }
  const { nonDownloadedPairs } =
    await lazy.TranslationsParent.getDownloadedFileStatusToAndFromPair(pair.source, pair.target);
  return records
    .filter(r => nonDownloadedPairs.has(`${r.sourceLanguage},${r.targetLanguage}`))
    .reduce((sum, r) => sum + r.attachment.size, 0);
}

/** The engine's own delayed save, when it is due or under way. Gives up after two seconds. */
async function saved(task) {
  for (let i = 0; i < 100 && (task?.isArmed || task?.isRunning); i++) {
    await new Promise(resolve => lazy.setTimeout(resolve, 20));
  }
}

/** One after the other: two at once would write the same file. */
let keeping = Promise.resolve();
function keepExtensions() {
  const done = keeping.then(writeExtensions);
  keeping = done.catch(() => {});
  return done;
}

/**
 * Writes the engine's start-up list of extensions down at once. The engine takes
 * 1.5 seconds: an app that ends before then comes back with an extension that
 * counts as on but does not run, or the other way round.
 */
async function writeExtensions() {
  const { XPIDatabase, XPIInternal } = lazy.XPIExports;
  const { XPIStates } = XPIInternal;
  // Missing there after such an end: the engine would drop them at the next start,
  // also those that nobody turned on again.
  for (const entry of await XPIDatabase.getVisibleAddons(new Set(["extension"]))) {
    // Removed while the list was being read.
    const isLeft = XPIDatabase.addonDB.has(entry._key) && !entry.pendingUninstall;
    if (isLeft && !entry.location.has(entry.id)) {
      XPIStates.addAddon(entry);
    }
  }
  XPIStates.save();
  const file = XPIStates._jsonFile;
  file._saver.disarm();
  // One that is being written right now may be too old.
  await saved(file._saver);
  await file._save();
  // The list of all extensions follows 20 ms after a change, by itself.
  await saved(XPIDatabase._saveTask);
}

/** Whether an extension really runs, whatever the engine's list says. */
async function runs(id) {
  const policy = WebExtensionPolicy.getByID(id);
  return !!(policy?.readyPromise ? await policy.readyPromise : policy);
}

/** Turns an extension on or off, also when the engine believes that it already is. */
async function turnExtension({ id, on }) {
  const addon = await lazy.AddonManager.getAddonByID(id);
  if (on) {
    if (addon.isActive && !(await runs(id))) {
      await addon.disable();
    }
    await addon.enable();
  } else {
    await addon.disable();
    if (await runs(id)) {
      const { XPIDatabase, XPIInternal } = lazy.XPIExports;
      const entry = await XPIDatabase.getVisibleAddonForID(id);
      await XPIInternal.BootstrapScope.get(entry).disable();
      XPIDatabase.updateXPIStates(entry);
    }
  }
  await keepExtensions();
}

/** The file the reader chose, for as long as the engine installs it, and the extension in it. */
let chosenFile = null;
let chosenId = null;

/** Installed from a file the reader chose. The engine keeps where one came from. */
function isOwn(addon) {
  return (
    addon.type === "extension" &&
    addon.location?.name === "app-profile" &&
    !!addon.sourceURI?.startsWith("file:")
  );
}

/**
 * The engine goes on asking for Mozilla's signature. Only what the reader
 * chose as a file does without one: while it is installed, and from then on.
 * Whatever comes from the store or as an update still needs it.
 */
function allowOwnExtensions() {
  const { AddonInternal, XPIDatabase } = lazy.XPIExports;
  const { get } = Object.getOwnPropertyDescriptor(AddonInternal.prototype, "isCorrectlySigned");
  Object.defineProperty(AddonInternal.prototype, "isCorrectlySigned", {
    configurable: true,
    get() {
      return get.call(this) || isOwn(this);
    },
  });
  // The engine asks this about every file it has just read, right before it
  // looks at the signature.
  const { isUsableAddon } = XPIDatabase;
  XPIDatabase.isUsableAddon = function (addon) {
    if (chosenFile && !addon.inDatabase && addon._sourceBundle?.path === chosenFile) {
      chosenId = addon.id;
      if (addon.signedState <= lazy.AddonManager.SIGNEDSTATE_MISSING) {
        addon.signedState = lazy.AddonManager.SIGNEDSTATE_NOT_REQUIRED;
        // Mozilla's word in the file counts only with Mozilla's signature.
        addon.recommendationState = null;
      }
    }
    return isUsableAddon.call(this, addon);
  };
  // An extension may put its own update off, until the next start. Not one the
  // reader has just asked for.
  lazy.AddonManager.addInstallListener({
    onInstallPostponed(install) {
      if (install.addon?.id === chosenId && install.sourceURI?.schemeIs("file")) {
        lazy.setTimeout(() => {
          // The extension may have let it go on itself.
          if (install.state === lazy.AddonManager.STATE_POSTPONED) {
            install.continuePostponedInstall();
          }
        }, 0);
      }
    },
  });
  restoreOwnExtensions().catch(e => console.error("Tara:", e));
}

/** A new version of the engine looks at all extensions before this file is there, and turns these off. */
async function restoreOwnExtensions() {
  await lazy.AddonManager.readyPromise;
  const { XPIDatabase } = lazy.XPIExports;
  for (const addon of await XPIDatabase.getAddonList(a => a.appDisabled && isOwn(a))) {
    await XPIDatabase.updateAddonDisabledState(addon);
  }
}

const onExtensionChanged = addon => {
  if (addon.type === "extension" && !addon.isBuiltin) {
    keepExtensions().catch(e => console.error("Tara:", addon.id, e));
  }
};

/**
 * The engine keeps one autofill session for all tabs: as soon as another tab
 * names a form, the one on screen gets no suggestions any more. Every window,
 * so every tab, gets a manager of its own here.
 */
function autofillForEveryTab() {
  const managers = new WeakMap();
  const page = GeckoViewAutoFillParent.prototype;
  page.add = function (node) {
    const { window, eventDispatcher } = this;
    if (!eventDispatcher) {
      return null;
    }
    if (!managers.has(window)) {
      managers.set(window, new gAutofillManager.constructor());
    }
    this.tabAutofill = managers.get(window);
    return this.tabAutofill.ensure(this.sessionId, eventDispatcher)?.add(node);
  };
  Object.defineProperty(page, "autofill", {
    get() {
      return this.tabAutofill?.get(this.sessionId);
    },
  });
  page.clear = function () {
    this.tabAutofill?.delete(this.sessionId);
  };
}

const COMMANDS = {
  "Tara:TurnExtension": turnExtension,
  "Tara:ChosenExtension"({ path }) {
    chosenFile = path || null;
    chosenId = null;
  },
  "Tara:TranslationMissing": async pair => String(await translationMissing(pair)),
  /** Loading a pair's models once leaves their files on the phone. */
  async "Tara:TranslationDownload"({ source, target }) {
    await lazy.TranslationsParent.getTranslationsEnginePayload({
      sourceLanguage: source,
      targetLanguage: target,
    });
  },
  /** A script's text, once for all pages; a page's list names it by its key. */
  "Tara:Code"({ key, code }) {
    if (code === undefined) {
      shared().delete(`tara:code:${key}`);
    } else {
      shared().set(`tara:code:${key}`, code);
    }
    shared().flush();
  },
  /** Whether a userscript can be read as JavaScript. Nothing of it runs. */
  "Tara:CheckUserScript": ({ code }) =>
    Promise.all([code, userScriptCode(code)].map(source => ChromeUtils.compileScript(
      "data:text/javascript;charset=utf-8," + encodeURIComponent(source.toWellFormed()),
      { hasReturnValue: true, filename: "userscript" }
    ))).then(() => "true", () => "false"),
  "Tara:AllowHttp": ({ host }) => void plainHosts.add(plainHost(host)),
  "Tara:Notifications": setNotifications,
  "Tara:SharedCookies": setSharedCookies,
  "Tara:ClearSince": clearSince,
  "Tara:ClearOutsidePrivateMode": clearOutsidePrivateMode,
  "Tara:RememberSites": rememberSites,
  "Tara:ForgetSites": () => afterSiteWork(() => Services.prefs.clearUserPref(OLD_SITES_PREF)),
  "Tara:Cookies": cookiesFor,
  "Tara:AddCookies": addCookies,
  "Tara:RefusedCertificate": ({ url }) => refused.get(Services.io.newURI(url).prePath),
  "Tara:TrustCertificate": trustCertificate,
  "Tara:ForgetCertificates": () => overrides().clearAllOverrides(),
};

export const TaraEngine = {
  started: false,

  start() {
    if (!this.started) {
      this.started = true;
      ChromeUtils.registerWindowActor(ACTOR, {
        parent: { esModuleURI: BASE + "TaraPageParent.sys.mjs" },
        child: {
          esModuleURI: BASE + "TaraPageChild.sys.mjs",
          events: {
            DOMDocElementInserted: {},
            click: { createActor: false, mozSystemGroup: true },
            input: { createActor: false, mozSystemGroup: true },
            focusin: { createActor: false, mozSystemGroup: true },
            focusout: { createActor: false, mozSystemGroup: true },
            pagehide: { createActor: false, mozSystemGroup: true },
          },
        },
        allFrames: true,
        messageManagerGroups: ["browsers"],
        safeForUntrustedWebProcess: true,
      });
      autofillForEveryTab();
      EventDispatcher.instance.registerListener(this, Object.keys(COMMANDS));
      Services.obs.addObserver(onPermission, "perm-changed");
      // The engine would ask the system for the camera before anyone asked the
      // reader about the site, and on whichever page opened last. The app asks
      // both in its own order once the site's question comes.
      GeckoViewPermissionProcessParent.prototype.askDevicePermission =
        async () => {};
      // "Remove" on the store's page would take an extension and all it saved
      // without a word. The app asks first, and removes it itself.
      lazy.AddonManager.webAPI.addonUninstall = async (_target, id) => {
        const gone =
          (await EventDispatcher.instance.sendRequestForResult(
            "Tara:RemoveExtension",
            { id }
          )) === true;
        const addon = gone ? null : await lazy.AddonManager.getAddonByID(id);
        // The store does not look at the answer: without this its button waits on.
        if (addon) {
          lazy.AddonManagerPrivate.callAddonListeners("onOperationCancelled", addon);
        }
        return gone;
      };
      // It changes the engine's own parts. If they are different one day, only
      // unsigned files stop working, not the browser.
      try {
        allowOwnExtensions();
      } catch (e) {
        console.error("Tara: own extensions", e);
      }
      lazy.AddonManager.addAddonListener({
        onInstalled: onExtensionChanged,
        onEnabled: onExtensionChanged,
        onDisabled: onExtensionChanged,
        onUninstalled: onExtensionChanged,
      });
      Services.obs.addObserver(adopt, "geckoview-window-created");
      for (const window of Services.wm.getEnumerator("navigator:geckoview")) {
        // One that is still being set up says so itself in a moment, above.
        if (dispatcherOf(window)) {
          adopt(window);
        }
      }
      Services.obs.addObserver(onRequest, "http-on-modify-request");
      Services.obs.addObserver(onStop, "http-on-stop-request");
      Services.obs.addObserver(onCookie, "cookie-changed");
    }
    EventDispatcher.instance.sendRequest("Tara:Ready", {});
  },

  async onEvent(event, data, callback) {
    try {
      // Not inside the call: without a callback it would never be worked out.
      const answer = (await COMMANDS[event](data || {})) ?? null;
      callback?.onSuccess(answer);
    } catch (e) {
      console.error("Tara:", event, e);
      callback?.onError(String(e));
    }
  },
};
