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
  Suggestions: "resource://android/assets/gecko/TaraSuggestions.sys.mjs",
});

/** Script text -> its compiled form, or the promise of it. */
const compiled = new Map();
const CACHE = 24;

function compile(code) {
  const known = compiled.get(code);
  if (known) {
    return known;
  }
  const entry = { script: null, promise: null };
  entry.promise = ChromeUtils.compileScript(
    "data:text/javascript;charset=utf-8," + encodeURIComponent(code),
    { hasReturnValue: true, filename: "tara" }
  ).then(script => {
    entry.script = script;
    return script;
  });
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
  zTranslate: ["postMessage"],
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
    // Most pages have no such field, so nothing is made for them.
    if (!this.suggestions) {
      if (!event.composedTarget?.list) {
        return;
      }
      this.suggestions = new lazy.Suggestions(this.contentWindow);
    }
    this.suggestions.handleEvent(event);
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
    for (const { key, bridges, top, cosmetics } of page.scripts) {
      if (top && !isTop) {
        continue;
      }
      const code = Services.cpmm.sharedData.get(`tara:code:${key}`);
      if (!code) {
        continue;
      }
      const entry = compile(this.wrapped(code, bridges || []));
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
      for (const { entry, bridges } of run) {
        try {
          this.call(entry.script, bridges);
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
      this.cosmetics = await this.sendQuery("Cosmetics", {
        host: this.document?.location?.hostname || "",
      });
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
