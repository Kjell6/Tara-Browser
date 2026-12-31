/**
 * Runs the app's scripts in a page's documents, before the page's own, and
 * whatever the app asks later. They run in the page's own world: several of
 * them have to change what the page's scripts see.
 *
 * A script talks to the app through objects handed to it as arguments, which
 * the page never gets to see.
 */

const lazy = {};
ChromeUtils.defineESModuleGetters(lazy, {
  FormLikeFactory: "resource://gre/modules/FormLikeFactory.sys.mjs",
  Suggestions: "resource://android/assets/gecko/TaraSuggestions.sys.mjs",
  UserScripts: "resource://android/assets/gecko/TaraUserScripts.sys.mjs",
  userScriptCode: "resource://android/assets/gecko/TaraUserScripts.sys.mjs",
});

/** The kinds of field a phone's contact data can go into. */
const FILLABLE = ["text", "email", "tel", "number"];

/** Script text -> its compiled form, or the promise of it. */
const compiled = new Map();
// Keyed by script digest and bridge arguments. Evaluations use a separate
// cache so one-off page queries cannot evict the large startup scripts.
const startup = new Map();
let genericSheet = { version: 0, css: "[]" };
const CACHE = 24;

function compile(code, cache = true) {
  const known = cache && compiled.get(code);
  if (known) {
    return known;
  }
  const entry = { script: null, promise: null };
  entry.promise = ChromeUtils.compileScript(
    "data:text/javascript;charset=utf-8," + encodeURIComponent(code.toWellFormed()),
    { hasReturnValue: true, filename: "tara" }
  ).then(script => {
    entry.script = script;
    return script;
  });
  if (!cache) return entry;
  compiled.set(code, entry);
  if (compiled.size > CACHE) {
    compiled.delete(compiled.keys().next().value);
  }
  return entry;
}

/** The methods each bridge offers a script. All of them only tell. */
const BRIDGES = {
  ZenScroll: ["update", "sync", "pull"],
  ZenPopup: ["opening", "tapped"],
  ZenPageFile: ["begin", "chunk", "end", "fail"],
  TaraMedia: ["onMediaState"],
  ZenCookieBannerClick: ["postMessage"],
  AndroidBridge: ["fxa"],
};

export class TaraPageChild extends JSWindowActorChild {
  get page() {
    const id = this.browsingContext?.browserId;
    return id ? Services.cpmm.sharedData.get(`tara:page:${id}`) : null;
  }

  handleEvent(event) {
    if (event.type === "DOMDocElementInserted") {
      this.documentStarted();
      return;
    }
    if (event.type === "focusin") {
      this.offerForm(event.composedTarget);
      return;
    }
    // Most pages have no such field, so nothing is made for them.
    if (!this.suggestions) {
      if (!event.composedTarget?.list) {
        return;
      }
      this.suggestions = new lazy.Suggestions(this.contentWindow);
    }
    this.suggestions.handleEvent(event);
  }

  /**
   * Hands the form of a focused field to Android's autofill. The engine does
   * that by itself only for forms with a password, so an address form would
   * get no suggestions from the phone.
   */
  async offerForm(input) {
    const fillable = field =>
      this.contentWindow?.HTMLInputElement.isInstance(field) && FILLABLE.includes(field.type);
    if (!fillable(input) || input.form?.querySelector("input[type=password]")) {
      return;
    }
    try {
      const autofill = this.manager.getActor("GeckoViewAutoFill");
      if (autofill._autofillInfos?.has(input)) {
        return;
      }
      const form = input.form
        ? lazy.FormLikeFactory.createFromForm(input.form)
        : lazy.FormLikeFactory.createFromField(input);
      // The engine trips over a form that starts with a list or a group.
      const fields = Array.from(form.elements).filter(fillable);
      Object.defineProperty(form, "elements", { value: fields });
      await autofill.addElement(form);
    } catch (e) {}
  }

  documentStarted() {
    const { document, contentWindow } = this;
    const principal = document?.nodePrincipal;
    if (!contentWindow || !principal || principal.isSystemPrincipal) {
      return;
    }
    const { protocol } = document.location;
    if (protocol !== "http:" && protocol !== "https:" && protocol !== "about:" && protocol !== "data:" && protocol !== "blob:") {
      return;
    }
    const page = this.page;
    if (!page) {
      return;
    }
    const isTop = this.browsingContext === this.browsingContext.top;
    const waits = [];
    const run = [];
    for (const { key, bridges, top, cosmetics, user } of page.scripts) {
      if (top && !isTop) {
        continue;
      }
      if (user) {
        const code = Services.cpmm.sharedData.get(`tara:code:${key}`);
        if (!code) continue;
        this.userScripts ??= new lazy.UserScripts(contentWindow);
        if (this.userScripts.isWanted(user)) {
          const entry = compile(lazy.userScriptCode(code), false);
          if (user.at === "start" && !entry.script) {
            waits.push(entry.promise);
          }
          run.push({ entry, user });
        }
        continue;
      }
      const cacheKey = key + ":" + (bridges || []).join(",");
      let entry = startup.get(cacheKey);
      if (!entry) {
        const code = Services.cpmm.sharedData.get(`tara:code:${key}`);
        if (!code) continue;
        entry = compile(this.wrapped(code, bridges || []), false);
        startup.set(cacheKey, entry);
        if (startup.size > CACHE) startup.delete(startup.keys().next().value);
      }
      if (!entry.script) {
        waits.push(entry.promise);
      }
      if (cosmetics) {
        waits.push(this.fetchCosmetics());
      }
      run.push({ entry, bridges: bridges || [] });
    }
    if (!run.length) {
      return;
    }
    const start = () => {
      for (const { entry, bridges, user } of run) {
        try {
          if (user) {
            this.userScripts.schedule(user, entry);
          } else {
            this.call(entry.script, bridges);
          }
        } catch (e) {}
      }
    };
    if (!waits.length) {
      start();
      return;
    }
    // The page's own scripts wait until these have run.
    const ready = Promise.allSettled(waits).then(() => {
      if (this.contentWindow === contentWindow) {
        start();
      }
    });
    try {
      document.blockParsing(ready, { blockScriptCreated: false });
    } catch (e) {}
  }

  didDestroy() {
    this.userScripts?.end();
  }

  wrapped(code, bridges) {
    return bridges.length ? `(function (${bridges.join(", ")}) {${code}\n})` : code;
  }

  call(script, bridges) {
    const window = this.contentWindow;
    if (!script || !window) {
      return undefined;
    }
    const result = script.executeInGlobal(window);
    if (!bridges.length) {
      return result;
    }
    const args = bridges.map(name => this.bridge(name, window));
    return Cu.waiveXrays(result)(...args);
  }

  bridge(name, window) {
    if (name === "ZenCosmetic") {
      return this.cosmeticBridge(window);
    }
    const methods = {};
    for (const method of BRIDGES[name] || []) {
      methods[method] = (...args) => {
        const plain = args.map(value =>
          value === null || value === undefined
            ? ""
            : typeof value === "object"
              ? String(value)
              : value
        );
        try {
          this.sendAsyncMessage("Bridge", {
            name,
            method,
            args: JSON.stringify(plain),
          });
        } catch (e) {}
      };
    }
    return Cu.cloneInto(methods, window, { cloneFunctions: true });
  }

  /** The element rules for this document, fetched before its script runs. */
  async fetchCosmetics() {
    try {
      // Hold the exact version we offered while other frames await updates.
      const cached = genericSheet;
      const reply = await this.sendQuery("Cosmetics", {
        host: this.document?.location?.hostname || "",
        cached: cached.version,
      });
      if (reply?.version) {
        const base = reply.version === cached.version ? cached : { version: reply.version, css: reply.generic };
        if (base.version > genericSheet.version) genericSheet = base;
        if (reply.css === "[]") reply.css = base.css;
        else if (base.css !== "[]") reply.css = base.css.slice(0, -1) + "," + reply.css.slice(1);
      }
      this.cosmetics = reply;
    } catch (e) {}
  }

  cosmeticBridge(window) {
    const answer = kind => {
      const value = this.cosmetics?.[kind];
      // Still being read as the app starts: the script asks again shortly.
      if (value === "loading") {
        this.fetchCosmetics();
      }
      return value ?? (kind === "css" ? "[]" : "");
    };
    return Cu.cloneInto(
      { css: () => answer("css"), runtime: () => answer("runtime") },
      window,
      { cloneFunctions: true }
    );
  }

  async receiveMessage({ name, data }) {
    if (name !== "Evaluate") {
      return null;
    }
    const entry = compile(this.wrapped(data.code, data.bridges));
    const script = entry.script || (await entry.promise);
    try {
      const value = Cu.waiveXrays(this.call(script, data.bridges));
      const json = JSON.stringify(value);
      return json === undefined ? "null" : json;
    } catch (e) {
      return "null";
    }
  }
}
