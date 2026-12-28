// The sign-in page's bridge, taken from the Android app's source and run
// against a stand-in for Mozilla's page. Needs no account and no packages:
//   node --test scripts/mozilla-sign-in/bridge.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const source = readFileSync(
  new URL("../../android/app/src/main/java/de/kjell/zencompanion/ui/screens/MozillaSignInScreen.kt", import.meta.url),
  "utf8"
);
const template = source.match(/fun bridgeJS\([^)]*\): String = """([\s\S]*?)"""/)[1];
const script = template.replaceAll("$ua", "Firefox/140").replaceAll("$nonce", "secret");

const LOGIN = {
  email: "reader@example.com",
  uid: "u1",
  sessionToken: "s1",
  keyFetchToken: "k1",
  unwrapBKey: "b1",
};
const TOLD = { command: "zencompanion:login", ...LOGIN, znonce: "secret" };

/** A page at [origin] with the bridge in it; `posts` is what the app is told. */
function open(origin = "https://accounts.firefox.com", stored = new Map()) {
  const posts = [];
  const replies = [];
  const window = new EventTarget();
  window.addEventListener("WebChannelMessageToContent", ({ detail }) => {
    if (typeof detail !== "string") replies.push(detail.message);
  });
  const page = {
    window,
    document: Object.assign(new EventTarget(), { documentElement: {}, querySelectorAll: () => [] }),
    location: { origin },
    navigator: {},
    sessionStorage: {
      getItem: key => stored.get(key) ?? null,
      setItem: (key, value) => stored.set(key, value),
    },
    AndroidBridge: { fxa: json => posts.push(JSON.parse(json)) },
    MutationObserver: class {
      observe() {}
    },
    setInterval: () => 0,
    clearInterval() {},
  };
  new Function(...Object.keys(page), script)(...Object.values(page));
  const say = (message, { id = "account_updates", text = true } = {}) => {
    const detail = { id, message };
    window.dispatchEvent(
      new CustomEvent("WebChannelMessageToChrome", { detail: text ? JSON.stringify(detail) : detail })
    );
  };
  return { posts, replies, say, stored, window };
}

test("answers the page's first questions as Firefox does", () => {
  const { replies, say, posts } = open();
  say({ command: "fxaccounts:fxa_status", messageId: "m1", data: { service: "sync" } });
  say({ command: "fxaccounts:can_link_account", messageId: "m2" });
  assert.deepEqual(replies.map(reply => reply.messageId), ["m1", "m2"]);
  assert.equal(replies[0].data.signedInUser, null);
  assert.equal(replies[0].data.clientId, "sync");
  assert.equal(replies[1].data.ok, true);
  assert.deepEqual(posts, []);
});

for (const command of ["fxaccounts:login", "fxaccounts:verified", "fxaccounts:change_password"]) {
  for (const text of [true, false]) {
    test(`${command} reaches the app, sent as ${text ? "text" : "an object"}`, () => {
      const { posts, say } = open();
      say({ command, data: { ...LOGIN, verified: true } }, { text });
      assert.deepEqual(posts, [TOLD]);
    });
  }
}

test("an unverified login says so and still hands the login over", () => {
  const { posts, say } = open();
  say({ command: "fxaccounts:login", data: { ...LOGIN, verified: false } });
  assert.deepEqual(posts.map(post => post.command), ["zencompanion:unverified", "zencompanion:login"]);
});

test("a login is told again after the page went on to another address", () => {
  const first = open();
  first.say({ command: "fxaccounts:login", data: LOGIN });
  assert.deepEqual(open(undefined, first.stored).posts, [TOLD]);
});

test("half a login and other channels are ignored", () => {
  const { posts, say, stored } = open();
  say({ command: "fxaccounts:login", data: { ...LOGIN, keyFetchToken: "" } });
  say({ command: "fxaccounts:login", data: LOGIN }, { id: "something_else" });
  assert.deepEqual(posts, []);
  assert.equal(stored.size, 0);
});

test("stays out of every page but Mozilla's", () => {
  const { posts, say, window } = open("https://accounts.firefox.com.example.org");
  say({ command: "fxaccounts:login", data: LOGIN });
  assert.deepEqual(posts, []);
  assert.equal(window.__znonce, undefined);
});
