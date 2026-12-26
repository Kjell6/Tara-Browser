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
    private const val TEXT_LIMIT = 4 * 1024 * 1024
    private val SIGNATURES = setOf("META-INF/mozilla.rsa", "META-INF/cose.sig")

    /** [file] itself when there is nothing to do or it is no extension: the engine then says why. */
    fun prepare(file: File, place: File): File = runCatching {
        ZipFile(file).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toSet()
            val top = topOf(names) ?: return file
            // Null where it has to stay as it is, or Mozilla's signature would no longer fit.
            val manifest = if (SIGNATURES.any { top + it in names }) null else withId(zip, top)
            if (manifest == null && top.isEmpty()) return file
            val packed = File(place, "extension.xpi")
            ZipOutputStream(packed.outputStream().buffered()).use { out ->
                for (entry in zip.entries()) {
                    val name = entry.name.removePrefix(top)
                    if (entry.isDirectory || !entry.name.startsWith(top) || name.isEmpty()) continue
                    out.putNextEntry(ZipEntry(name))
                    if (name == MANIFEST && manifest != null) {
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

    /** Where the manifest lies: at the top, or in the one folder that has one. */
    private fun topOf(names: Set<String>): String? {
        if (MANIFEST in names) return ""
        return names.filter { it.endsWith("/$MANIFEST") && it.count { sign -> sign == '/' } == 1 }
            // What a Mac adds beside the folder is not part of it.
            .filterNot { it.startsWith("__MACOSX/") }
            .singleOrNull()?.removeSuffix(MANIFEST)
    }

    private fun ZipFile.text(name: String): String? {
        val entry = getEntry(name)?.takeIf { it.size <= TEXT_LIMIT } ?: return null
        return getInputStream(entry).use { it.readBytes() }.decodeToString().removePrefix("\uFEFF")
    }

    /** The manifest with an id where the engine looks for it; null when it has one there. */
    private fun withId(zip: ZipFile, top: String): JSONObject? {
        val manifest = JSONObject(checkNotNull(zip.text(top + MANIFEST)))
        val settings = manifest.optJSONObject("browser_specific_settings")
        // The older key. The engine reads it only without the newer one, and not from Manifest V3 on.
        val older = manifest.optJSONObject("applications")?.optJSONObject("gecko")
        val current = settings?.optJSONObject("gecko")
        val gecko = current ?: older ?: JSONObject()
        val isRead = current != null || manifest.optInt("manifest_version") < 3
        val hasId = gecko.optString("id").isNotEmpty()
        if (hasId && isRead) return null
        if (!hasId) gecko.put("id", idFor(nameOf(manifest, zip, top)))
        return manifest.put("browser_specific_settings", (settings ?: JSONObject()).put("gecko", gecko))
    }

    /** The same name is the same extension: a later version takes the place of the one before. */
    internal fun idFor(name: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(name.trim().toByteArray())
        return hash.take(16).joinToString("") { "%02x".format(it) } + "@file.tara-browser"
    }

    /** `__MSG_name__` stands for a text in the extension's own language files. */
    private fun nameOf(manifest: JSONObject, zip: ZipFile, top: String): String {
        val name = manifest.getString("name")
        if ("__MSG_" !in name) return name
        // The engine takes en_US and en-US for the same.
        fun plain(language: String) = language.replace('_', '-').lowercase()
        val language = plain(manifest.optString("default_locale"))
        val file = zip.entries().asSequence().map { it.name }.firstOrNull {
            it.startsWith("${top}_locales/") && it.endsWith("/messages.json") &&
                plain(it.removePrefix("${top}_locales/").removeSuffix("/messages.json")) == language
        } ?: return name
        val texts = zip.text(file)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return name
        return Regex("__MSG_([A-Za-z0-9@_]+?)__").replace(name) { found ->
            val key = texts.keys().asSequence().firstOrNull { it.equals(found.groupValues[1], ignoreCase = true) }
            key?.let(texts::optJSONObject)?.optString("message") ?: found.value
        }
    }
}
