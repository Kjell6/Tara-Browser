/**
 * The reader's own scripts in one document. Each runs in a world of its own, as
 * an extension's script does: it sees the document, but neither the page's
 * scripts nor another extension's, and they do not see it.
 * The rules come checked from `UserScripts.kt`; here they only meet the address.
 */

/** A userscript as one function: a `return` at its top ends it, and its names stay its own. */
export const userScriptCode = source => `(function () {${source}\n}).call(globalThis)`;

/** Whether an address is one a pattern such as `https://*.example.com/docs/*` means. */
function matches(pattern, { scheme, host, path }) {
  const [wanted, rest] = pattern.split(/:\/\/(.*)/s);
  if (wanted !== "*" && wanted !== scheme) {
    return false;
  }
  const slash = rest.indexOf("/");
  const site = rest.slice(0, slash).toLowerCase();
  const isSite =
    site === "*" ||
    site === host ||
    (site.startsWith("*.") && (host === site.slice(2) || host.endsWith(site.slice(1))));
  if (!isSite) {
    return false;
  }
  // '*' stands for any text; everything else is taken literally.
  const parts = rest.slice(slash).split("*");
  if (parts.length === 1) {
    return path === parts[0];
  }
  const first = parts.shift();
  const last = parts.pop();
  if (!path.startsWith(first) || !path.endsWith(last)) {
    return false;
  }
  let index = first.length;
  for (const piece of parts) {
    index = path.indexOf(piece, index);
    if (index < 0) {
      return false;
    }
    index += piece.length;
  }
  return index <= path.length - last.length;
}

export function permits(script, address) {
  return (
    ["http", "https"].includes(address.scheme) &&
    script.matches.some(pattern => matches(pattern, address)) &&
    !script.exclusions.some(pattern => matches(pattern, address))
  );
}

/** What of a document's address the rules look at; null for one that is no website. */
function addressOf(document) {
  const principal = document?.nodePrincipal;
  // The engine's own pages, such as the PDF viewer, stand at a website's address.
  if (!principal?.isContentPrincipal || principal.originAttributes.privateBrowsingId ||
      (!principal.schemeIs("http") && !principal.schemeIs("https"))) {
    return null;
  }
  const uri = document.documentURIObject;
  if (!uri.schemeIs("http") && !uri.schemeIs("https")) {
    return null;
  }
  return {
    scheme: uri.scheme,
    host: uri.asciiHost,
    path: uri.specIgnoringRef.slice(uri.prePath.length),
  };
}

export class UserScripts {
  constructor(window) {
    this.window = window;
    this.ran = new Set();
    this.sandboxes = [];
  }

  isWanted(script) {
    const address = addressOf(this.window.document);
    return !!address && permits(script, address);
  }

  /** Runs a script at the moment its header asks for. `entry` holds its compiled form, or the promise of it. */
  schedule(script, entry) {
    if (script.at === "start") {
      this.run(script, entry.script);
      return;
    }
    const { window } = this;
    const event = script.at === "end" ? "DOMContentLoaded" : "load";
    window.addEventListener(
      event,
      () => {
        if (entry.script) {
          this.run(script, entry.script);
        } else {
          entry.promise.then(compiled => this.run(script, compiled), () => {});
        }
      },
      // The page can neither send these itself nor keep them from arriving.
      { once: true, capture: true, mozSystemGroup: true, wantUntrusted: false }
    );
  }

  run(script, compiled) {
    // The address may have changed since the document began.
    if (!compiled || !this.window || this.ran.has(script.id) || !this.isWanted(script)) {
      return;
    }
    this.ran.add(script.id);
    const { window } = this;
    const principal = window.document.nodePrincipal;
    // As the engine sets up an extension's user scripts, with the page's own rights and no more.
    const sandbox = Cu.Sandbox([principal], {
      sandboxName: `Userscript ${script.id}`,
      sandboxPrototype: window,
      sameZoneAs: window,
      wantXrays: true,
      isWebExtensionContentScript: true,
      wantGlobalProperties: ["XMLHttpRequest", "fetch", "WebSocket", "structuredClone"],
      originAttributes: principal.originAttributes,
    });
    this.sandboxes.push(sandbox);
    compiled.executeInGlobal(sandbox, { reportExceptions: true });
  }

  /** The document is gone for good. */
  end() {
    this.window = null;
    this.sandboxes.forEach(sandbox => Cu.nukeSandbox(sandbox));
    this.sandboxes = [];
  }
}
