package de.kjell.zencompanion

import de.kjell.zencompanion.sync.TabsToSave
import org.json.JSONArray
import org.json.JSONObject

/**
 * Loads the golden contract fixtures from `shared/contract/fixtures/{crypto,wire,auth,bookmarks,ardia}/`
 * (on the test classpath via `android/app/build.gradle.kts`). Every load asserts the
 * top-level `contract == 1` and `id == basename`, so an out-of-sync fixture
 * fails loudly instead of silently testing the wrong vector.
 */
internal object FixtureLoader {
    /** `save` in the fixtures `wire-save-tabs` and `ardia-save-tabs`. */
    fun tabsToSave(save: JSONObject): TabsToSave {
        fun list(from: JSONObject, key: String) = from.getJSONArray(key).let { arr -> List(arr.length()) { arr.getJSONObject(it) } }
        return TabsToSave(
            folder = save.optJSONObject("folder")?.let { TabsToSave.Folder(it.getString("id"), it.getString("name")) },
            entries = list(save, "entries").map { entry ->
                TabsToSave.Entry(
                    entry.getString("id"),
                    list(entry, "tabs").map { TabsToSave.Tab(it.getString("id"), it.getString("url"), it.getString("title")) },
                )
            },
        )
    }

    /** All fixture basenames; kept static so drift detection can enumerate them. */
    val allFixtureNames = listOf(
        "ardia-edits",
        "ardia-keys",
        "ardia-positions",
        "ardia-save-tabs",
        "ardia-sync-1",
        "ardia-sync-2",
        "ardia-sync-3",
        "auth-errno-103",
        "bookmarks-decode-table",
        "bookmarks-tree",
        "bookmarks-write-add",
        "bookmarks-write-add-duplicate",
        "bookmarks-write-add-folder",
        "bookmarks-write-add-mobile-occupied",
        "bookmarks-write-add-no-mobile",
        "bookmarks-write-add-recovery",
        "bookmarks-write-delete",
        "bookmarks-write-delete-parent-only",
        "bookmarks-write-delete-parent-unlisted",
        "bookmarks-write-delete-recovery",
        "bookmarks-write-delete-reserved",
        "bookmarks-write-delete-url-changed",
        "bookmarks-write-move",
        "bookmarks-write-readonly",
        "bookmarks-write-rename",
        "bso-ids-percent-encoding",
        "crypto-bso-envelope-tampered-hmac",
        "crypto-bso-envelope-valid",
        "crypto-client-state-bytes-kb-zero",
        "crypto-hkdf-rfc5869-case1",
        "crypto-sync-key-bundle-kb-zero",
        "crypto-token-material-session-token",
        "crypto-unbundle-account-keys",
        "hawk-authorization-resource",
        "hawk-payload-hash",
        "wire-deleted-string",
        "wire-folder-basic",
        "wire-folder-live-github",
        "wire-folder-live-object",
        "wire-folder-live-shapes",
        "wire-folder-missing-folderid",
        "wire-ignored-records",
        "wire-layout-basic",
        "wire-layout-essentials-dup-url",
        "wire-meta-global-write-gate",
        "wire-prefs-normal-tabs",
        "wire-prefs-normal-tabs-capability",
        "wire-prefs-separate-essentials",
        "wire-save-tabs",
        "wire-space-basic",
        "wire-space-numeric-uuid",
        "wire-space-object-dots",
        "wire-space-rgb-dots",
        "wire-split-basic",
        "wire-split-normal-pinned-false",
        "wire-tab-normal-pinned-false",
        "wire-tab-pinned-default",
        "wire-tab-pinned-string-false",
    )

    /** Parsed fixture root; fails loudly on missing resource or contract drift. */
    fun json(name: String): JSONObject {
        val root = JSONObject(String(data(name), Charsets.UTF_8))
        val contract = root.optInt("contract", Int.MIN_VALUE)
        check(contract == 1) {
            "fixture '$name': expected contract 1, found $contract (SPEC drift?)"
        }
        val id = root.optString("id")
        check(id == name) {
            "fixture '$name': id mismatch, file says '$id'"
        }
        return root
    }

    /** Raw fixture bytes (same resource lookup, no contract assertions). */
    fun data(name: String): ByteArray = bytes("$name.json")

    /**
     * Cases array of a multi-case fixture; each case must carry `input` and
     * `expect` so a malformed case fails at load time, not mid-test.
     */
    fun cases(name: String): JSONArray {
        val root = json(name)
        val cases = root.optJSONArray("cases")
            ?: throw IllegalStateException("fixture '$name' has no 'cases' array (single-case fixture?)")
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            check(case.has("input") && case.has("expect")) {
                "fixture '$name' case $i ('${case.optString("id")}'): missing input/expect"
            }
        }
        return cases
    }

    private fun bytes(resourceName: String): ByteArray {
        val loader: ClassLoader =
            FixtureLoader::class.java.classLoader ?: ClassLoader.getSystemClassLoader()
        val stream = loader.getResourceAsStream(resourceName)
            ?: loader.getResourceAsStream("/$resourceName")
            ?: throw IllegalStateException(
                "fixture resource '$resourceName' not found on test classpath " +
                    "(classpath=${System.getProperty("java.class.path")})",
            )
        return stream.use { it.readBytes() }
    }
}
