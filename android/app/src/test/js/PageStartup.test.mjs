import assert from "node:assert/strict";
import test from "node:test";

globalThis.JSWindowActorChild = class {};
globalThis.ChromeUtils = {
  defineESModuleGetters() {},
  async compileScript() { return { executeInGlobal() {} }; },
};
const { TaraPageChild } = await import("../../main/assets/gecko/TaraPageChild.sys.mjs");

test("startup reads shared code once per bridge signature but runs it in every document", async () => {
  let reads = 0, calls = 0;
  globalThis.Services = { cpmm: { sharedData: { get() { reads++; return "true"; } } } };
  for (const bridges of [[], [], ["ZenScroll"], ["ZenScroll"]]) {
    const actor = new TaraPageChild();
    const context = {};
    let ready;
    Object.assign(actor, {
      document: { location: { protocol: "https:" }, nodePrincipal: {}, blockParsing(p) { ready = p; } },
      browsingContext: context, contentWindow: {},
      call() { calls++; },
    });
    context.top = context;
    Object.defineProperty(actor, "page", { value: { scripts: [{ key: "shared", bridges }] } });
    actor.documentStarted();
    await ready;
  }
  assert.equal(reads, 2);
  assert.equal(calls, 4);
});

test("in-flight frames keep their requested CSS version across a list refresh", async () => {
  const request = async (version, reply) => {
    const actor = new TaraPageChild();
    actor.sendQuery = (_, data) => {
      assert.equal(data.cached, version);
      return reply;
    };
    await actor.fetchCosmetics();
    return actor.cosmetics.css;
  };
  assert.equal(await request(0, { version: 1, generic: '["a"]', css: "[]" }), '["a"]');
  let finish;
  const late = request(1, new Promise(resolve => { finish = resolve; }));
  assert.equal(await request(1, { version: 2, generic: '["b"]', css: "[]" }), '["b"]');
  finish({ version: 1, css: '["c"]' });
  assert.equal(await late, '["a","c"]');
  assert.equal(await request(2, { version: 0, css: "[]" }), "[]");
  assert.equal(await request(2, { version: 2, css: "[]" }), '["b"]');
});
