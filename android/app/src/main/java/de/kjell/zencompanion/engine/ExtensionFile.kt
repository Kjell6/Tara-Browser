package de.kjell.zencompanion.engine

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/**
 * Makes an extension of the reader's own one the engine can keep. Such a file
 * often has no id, which only Mozilla's signature would give it, and one packed
 * as a folder has everything one level too deep. Signed files stay as they are.
 */
internal object ExtensionFile {
    private const val MANIFEST = "manifest.json"
    private const val MANIFEST_LIMIT = 4 * 1024 * 1024
    private val SIGNATURES = setOf("META-INF/mozilla.rsa", "META-INF/cose.sig")

    /** [file] itself when there is nothing to do or it is no extension: the engine then says why. */
    fun prepare(file: File, place: File): File = runCatching {
        ZipFile(file).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            if (names.any { it in SIGNATURES }) return file
            val top = topOf(names) ?: return file
            val manifest = JSONObject(zip.text(top + MANIFEST) ?: return file)
            val hasId = hasId(manifest)
            if (hasId && top.isEmpty()) return file
            if (!hasId) giveId(manifest, idFor(nameOf(manifest) { zip.text(top + it) }))
            val packed = File(place, "extension.xpi")
            ZipOutputStream(packed.outputStream().buffered()).use { out ->
                for (entry in zip.entries()) {
                    val name = entry.name.removePrefix(top)
                    if (entry.isDirectory || !entry.name.startsWith(top) || name.isEmpty()) continue
                    out.putNextEntry(ZipEntry(name))
                    if (name == MANIFEST) {
                        out.write(manifest.toString().toByteArray())
                    } else {
                        zip.getInputStream(entry).use { it.copyTo(out) }
                    }
                    out.closeEntry()
                }
            }
            packed
        }
    }.getOrDefault(file)

    /** Where the manifest lies: at the top, or in the one folder that holds everything. */
    private fun topOf(names: List<String>): String? {
        if (MANIFEST in names) return ""
        // What a Mac adds beside the folder is not part of it.
        val folders = names.filterNot { it.startsWith("__MACOSX/") }.map { it.substringBefore('/', "") }.toSet()
        val top = folders.singleOrNull()?.takeIf { it.isNotEmpty() }?.plus("/")
        return top?.takeIf { it + MANIFEST in names }
    }

    private fun ZipFile.text(name: String): String? {
        val entry = getEntry(name)?.takeIf { it.size <= MANIFEST_LIMIT } ?: return null
        return getInputStream(entry).use { it.readBytes() }.decodeToString().removePrefix("\uFEFF")
    }

    private fun hasId(manifest: JSONObject): Boolean =
        listOf("browser_specific_settings", "applications").any {
            !manifest.optJSONObject(it)?.optJSONObject("gecko")?.optString("id").isNullOrEmpty()
        }

    private fun giveId(manifest: JSONObject, id: String) {
        // With this key the engine no longer looks at the older one, so it takes over what stands there.
        val settings = manifest.optJSONObject("browser_specific_settings")
            ?: (manifest.optJSONObject("applications") ?: JSONObject()).also { manifest.put("browser_specific_settings", it) }
        val gecko = settings.optJSONObject("gecko") ?: JSONObject().also { settings.put("gecko", it) }
        gecko.put("id", id)
    }

    /** The same name is the same extension: a later version takes the place of the one before. */
    internal fun idFor(name: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(name.trim().toByteArray())
        return hash.take(16).joinToString("") { "%02x".format(it) } + "@file.tara-browser"
    }

    /** `__MSG_name__` stands for a text in the extension's own language files. */
    private fun nameOf(manifest: JSONObject, read: (String) -> String?): String {
        val name = manifest.getString("name")
        val key = Regex("__MSG_(.+)__").matchEntire(name)?.groupValues?.get(1) ?: return name
        val language = manifest.optString("default_locale")
        val texts = read("_locales/$language/messages.json")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return name
        val match = texts.keys().asSequence().firstOrNull { it.equals(key, ignoreCase = true) } ?: return name
        return texts.optJSONObject(match)?.optString("message")?.takeIf { it.isNotBlank() } ?: name
    }
}
