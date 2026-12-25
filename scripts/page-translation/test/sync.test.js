"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { execFileSync } = require("node:child_process");

const here = path.join(__dirname, "..");

test("sync.sh --check reports the app's copy as current", function () {
  const output = execFileSync("bash", ["sync.sh", "--check"], {
    cwd: here,
    encoding: "utf8"
  });
  assert.match(output, /ok .*ios\/ZenCompanion\/Browser\/Translation\/page-translation\.js/);
});
