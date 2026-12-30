import assert from "node:assert/strict";
import test from "node:test";
import { permits, UserScripts, userScriptCode } from "../../main/assets/gecko/TaraUserScripts.sys.mjs";

const rules = {
  id: "docs",
  matches: ["https://*.example.com/docs/*?a=*"],
  exclusions: ["*://example.com/docs/private*"],
};
const address = { scheme: "https", host: "example.com", path: "/docs/page?a=1" };

test("only the chosen hosts, schemes, paths and queries match", () => {
  assert.ok(permits(rules, address));
  assert.ok(permits(rules, { ...address, host: "a.example.com" }));
  for (const change of [
    { host: "badexample.com" }, { host: "example.com.evil" }, { scheme: "http" },
    { path: "/docs/private?a=1" }, { path: "/docs/page" }, { path: "/docs/pageXa=1" },
  ]) assert.ok(!permits(rules, { ...address, ...change }));
  const all = { matches: ["*://*/*"], exclusions: [] };
  assert.ok(!permits(all, { ...address, scheme: "file" }));
  assert.ok(!permits({ ...all, matches: ["*://*/abc*bc"] }, { ...address, path: "/abc" }));
});

function page() {
  const schemeIs = scheme => scheme === "https";
  return {
    document: {
      nodePrincipal: { isContentPrincipal: true, schemeIs, originAttributes: {} },
      documentURIObject: {
        schemeIs, scheme: "https", asciiHost: address.host, prePath: "https://example.com",
        specIgnoringRef: "https://example.com/docs/page?a=1",
      },
    },
  };
}

test("internal and private documents never qualify even at a matching address", () => {
  const window = page();
  const scripts = new UserScripts(window);
  assert.ok(scripts.isWanted(rules));
  window.document.nodePrincipal.originAttributes.privateBrowsingId = 1;
  assert.ok(!scripts.isWanted(rules));
  window.document.nodePrincipal = { isContentPrincipal: false };
  assert.ok(!scripts.isWanted(rules));
});

test("recheck the current URL at load and drop work after destruction", () => {
  const executed = [];
  globalThis.Cu = {
    Sandbox() {
      return {};
    },
    nukeSandbox() {},
  };
  try {
    const window = page();
    const scripts = new UserScripts(window);
    let onLoad;
    window.addEventListener = (name, callback) => {
      assert.equal(name, "load");
      onLoad = callback;
    };
    scripts.schedule({ ...rules, at: "idle" }, { script: { executeInGlobal() { executed.push("ran"); } } });
    onLoad();
    assert.equal(executed.length, 1);
    assert.equal(scripts.ran.size, 1);

    const changedWindow = page();
    const changed = new UserScripts(changedWindow);
    let changedOnLoad;
    changedWindow.addEventListener = (name, callback) => {
      assert.equal(name, "load");
      changedOnLoad = callback;
    };
    changed.schedule({ ...rules, at: "idle" }, { script: { executeInGlobal() { executed.push("should not run"); } } });
    changedWindow.document.documentURIObject.specIgnoringRef = "https://example.com/docs/private?a=1";
    changedOnLoad();
    assert.equal(changed.ran.size, 0);
    changed.end();
    changedOnLoad();
    assert.equal(changed.ran.size, 0);
    assert.deepEqual(executed, ["ran"]);
  } finally {
    delete globalThis.Cu;
  }
});

test("the wrapper accepts trailing comments and catches syntax errors without running code", () => {
  assert.doesNotThrow(() => new Function(userScriptCode("throw Error(); // end")));
  assert.throws(() => new Function(userScriptCode("let = ;")), SyntaxError);
});
