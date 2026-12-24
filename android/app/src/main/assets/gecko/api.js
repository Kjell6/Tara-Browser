/* global ExtensionAPI, ChromeUtils */
"use strict";

// Loads the app's engine module into the browser process. The module itself
// lives beside this file and stays loaded for the life of the process. As the
// extension starts, not from a background page: the engine holds those back
// until a page is open, and the app opens none before this has run.
this.taraEngine = class extends ExtensionAPI {
  onStartup() {
    const { TaraEngine } = ChromeUtils.importESModule(
      "resource://android/assets/gecko/TaraEngine.sys.mjs"
    );
    TaraEngine.start();
  }

  getAPI() {
    return { taraEngine: {} };
  }
};
