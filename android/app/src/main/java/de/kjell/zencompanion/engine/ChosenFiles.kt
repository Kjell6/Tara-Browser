package de.kjell.zencompanion.engine

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/**
 * The files the reader hands to a page. The engine only opens plain files, but
 * the phone's file screen answers with documents of other apps: those are
 * copied to the cache first, and go with the next start of the app.
 */
internal object ChosenFiles {
    /** Hands over what can be opened as files, on the main thread. */
    fun open(context: Context, chosen: List<Uri>, done: (List<Uri>) -> Unit) {
        val app = context.applicationContext
        thread(name = "chosen-files") {
            val files = chosen.mapNotNull { uri -> runCatching { fileFor(app, uri) }.getOrNull() }.map(Uri::fromFile)
            Handler(Looper.getMainLooper()).post { done(files) }
        }
    }

    /** No page is open yet: nothing needs the copies of the last run. */
    fun forgetCopies(context: Context) {
        val old = folder(context).takeIf { it.exists() } ?: return
        // Out of the way at once, so that a copy made meanwhile is not caught.
        val gone = File(context.cacheDir, "uploads-${UUID.randomUUID()}")
        if (!old.renameTo(gone)) return
        thread(name = "chosen-files") { gone.deleteRecursively() }
    }

    /** An empty folder for one copy. */
    fun place(context: Context) = File(folder(context), UUID.randomUUID().toString()).apply { mkdirs() }

    private fun folder(context: Context) = File(context.cacheDir, "uploads")

    private fun fileFor(context: Context, uri: Uri): File? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.path?.let(::File)?.takeIf { isShareable(context, it) }
        // The app's own documents are not another app's to hand out.
        if (uri.authority.orEmpty().startsWith(context.packageName)) return null
        return plainFile(context, uri) ?: copy(context, uri)
    }

    /** Pictures and videos mostly lie where the app may read them: nothing to copy. */
    private fun plainFile(context: Context, uri: Uri): File? = runCatching {
        @Suppress("DEPRECATION")
        val column = android.provider.MediaStore.MediaColumns.DATA
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { row ->
            val index = row.getColumnIndex(column)
            if (index >= 0 && row.moveToFirst()) row.getString(index)?.let(::File) else null
        }?.takeIf { it.canRead() && isShareable(context, it) }
    }.getOrNull()

    private fun copy(context: Context, uri: Uri): File? {
        val place = place(context)
        val copy = File(place, chosenFileName(displayName(context, uri) ?: uri.lastPathSegment))
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { from -> copy.outputStream().use(from::copyTo) }
        }.getOrNull()
        if (copied == null) place.deleteRecursively()
        return copy.takeIf { copied != null }
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getString(0) else null
        }
    }.getOrNull()

    /** Another app may name any path: never one inside this app's own storage. */
    private fun isShareable(context: Context, file: File): Boolean {
        val own = listOf(context.dataDir, context.createDeviceProtectedStorageContext().dataDir) +
            // Downloads on their way lie there.
            (context.getExternalFilesDirs(null) + context.externalCacheDirs).filterNotNull()
        val path = file.canonicalFile
        return own.none { path.startsWith(it.canonicalFile) }
    }
}

/** A name the page can see and the disk can hold, whatever the other app calls the file. */
internal fun chosenFileName(name: String?): String {
    val plain = name.orEmpty().substringAfterLast('/').filterNot { it.isISOControl() }.trim()
    if (plain.isEmpty() || plain.all { it == '.' }) return "file"
    if (plain.toByteArray().size <= MAX_NAME_BYTES) return plain
    val ending = plain.substringAfterLast('.', "").takeIf { it.length in 1..10 }?.let { ".$it" }.orEmpty()
    var start = plain.removeSuffix(ending)
    while ((start + ending).toByteArray().size > MAX_NAME_BYTES) start = start.dropLast(1)
    return start + ending
}

private const val MAX_NAME_BYTES = 200
