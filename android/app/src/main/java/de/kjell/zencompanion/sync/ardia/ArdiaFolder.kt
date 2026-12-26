package de.kjell.zencompanion.sync.ardia

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** What can go wrong between this phone and an Ardia sync folder. */
sealed class ArdiaSyncException : Exception() {
    /** The folder can't be opened: moved, deleted, or access was taken back. */
    class FolderUnavailable : ArdiaSyncException()

    /** The folder opens, but holds no Ardia sync at all. */
    class NotASyncFolder : ArdiaSyncException()

    /** The folder holds a sync that belongs to other words. */
    class OtherPhrase : ArdiaSyncException()

    /** The files of the sync are still on their way to this phone. */
    class StillDownloading : ArdiaSyncException()
}

/** One folder of the sync, as the storage behind it shows it. */
interface ArdiaDirectory {
    val name: String

    /** The files here by name, and the folders. Throws [IOException] when this folder can't be read. */
    fun list(): Listing

    /** Null when the file can't be read now. */
    fun read(file: String): ByteArray?

    /** Creates [file]; it must not show up under that name half written, where the storage allows it. */
    fun create(file: String, data: ByteArray)

    fun createDirectory(name: String): ArdiaDirectory

    class Listing(val files: Set<String>, val directories: List<ArdiaDirectory>)
}

/** A folder the reader chose in the system's picker, or one inside it. */
class DocumentDirectory private constructor(
    private val context: Context,
    private val tree: Uri,
    private val id: String,
    override val name: String,
) : ArdiaDirectory {
    private var fileIds: Map<String, String>? = null

    private fun uri(document: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, document)

    override fun list(): ArdiaDirectory.Listing {
        val files = mutableMapOf<String, String>()
        val directories = mutableListOf<ArdiaDirectory>()
        guarded {
            val cursor = context.contentResolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            ) ?: throw IOException("no listing")
            cursor.use {
                while (it.moveToNext()) {
                    val child = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        directories += DocumentDirectory(context, tree, child, name)
                    } else {
                        files[name] = child
                    }
                }
            }
        }
        fileIds = files
        return ArdiaDirectory.Listing(files.keys, directories)
    }

    override fun read(file: String): ByteArray? = runCatching {
        if (fileIds == null) list()
        val id = fileIds?.get(file) ?: return null
        context.contentResolver.openInputStream(uri(id))?.use(::readCapped)
    }.getOrNull()

    /** Null for a file no sync would write: it could be too large for the memory. */
    private fun readCapped(stream: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 shl 10)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) return out.toByteArray()
            if (out.size() + count > MOST_BYTES) return null
            out.write(buffer, 0, count)
        }
    }

    override fun create(file: String, data: ByteArray) = guarded {
        val resolver = context.contentResolver
        // Written under another name first, so an app that copies this folder
        // never picks up half a file.
        val draft = DocumentsContract.createDocument(resolver, uri(id), MIME, "$file$DRAFT") ?: throw IOException("not created")
        try {
            write(draft, data)
            // Null as well as an exception means it did not happen.
            val renamed = runCatching { DocumentsContract.renameDocument(resolver, draft, file) }.getOrNull()
            if (renamed != null) return@guarded
        } catch (error: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, draft) }
            throw error
        }
        // This storage can't rename.
        runCatching { DocumentsContract.deleteDocument(resolver, draft) }
        val created = DocumentsContract.createDocument(resolver, uri(id), MIME, file) ?: throw IOException("not created")
        try {
            write(created, data)
        } catch (error: Exception) {
            // Half a file under this name would pass for the finished one.
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw error
        }
    }

    private fun write(document: Uri, data: ByteArray) {
        val stream = context.contentResolver.openOutputStream(document) ?: throw IOException("not writable")
        stream.use { it.write(data) }
    }

    override fun createDirectory(name: String): ArdiaDirectory = guarded {
        val created = DocumentsContract.createDocument(
            context.contentResolver, uri(id), DocumentsContract.Document.MIME_TYPE_DIR, name,
        ) ?: throw IOException("not created")
        DocumentDirectory(context, tree, DocumentsContract.getDocumentId(created), name)
    }

    /** Storage providers report trouble with many kinds of exception. */
    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (error: IOException) {
        throw error
    } catch (error: Exception) {
        throw IOException(error)
    }

    companion object {
        private const val MIME = "application/octet-stream"
        private const val DRAFT = ".tmp"
        private const val MOST_BYTES = 64 shl 20

        fun open(context: Context, tree: Uri): DocumentDirectory {
            val id = DocumentsContract.getTreeDocumentId(tree)
            return DocumentDirectory(context, tree, id, displayName(context, tree) ?: id)
        }

        /** The folder's name as the picker showed it; null when it can't be asked. */
        fun displayName(context: Context, tree: Uri): String? = runCatching {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            context.contentResolver
                .query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }
}

/** A plain folder, for tests. */
class FileDirectory(private val folder: File) : ArdiaDirectory {
    override val name: String get() = folder.name

    override fun list(): ArdiaDirectory.Listing {
        val all = folder.listFiles() ?: throw FileNotFoundException(folder.path)
        return ArdiaDirectory.Listing(
            all.filter { it.isFile }.map { it.name }.toSet(),
            all.filter { it.isDirectory }.map(::FileDirectory),
        )
    }

    override fun read(file: String): ByteArray? = runCatching { File(folder, file).readBytes() }.getOrNull()

    override fun create(file: String, data: ByteArray) = File(folder, file).writeBytes(data)

    override fun createDirectory(name: String): ArdiaDirectory =
        FileDirectory(File(folder, name).also { if (!it.mkdirs()) throw IOException(it.path) })
}

/**
 * The folder an Ardia sync lives in. Every call blocks; the engine makes them
 * off the main thread. Port of `ArdiaFolder.swift`; iCloud's placeholder files
 * don't occur here, because another app copies the folder to this phone.
 */
class ArdiaFolder(root: ArdiaDirectory, chainTag: String) {
    /** The folder with one folder per scope inside. */
    private val chain: ArdiaDirectory = locate(chainTag, root)
    private var scopes: MutableMap<String, ArdiaDirectory>? = null

    class Files(
        val files: List<Pair<String, ByteArray>>,
        /** Every file the scope has, read or not. */
        val present: Set<String>,
        /** Files that are listed but can't be read yet. */
        val waiting: Int,
    )

    private fun scopes(): MutableMap<String, ArdiaDirectory> = scopes ?: try {
        chain.list().directories.associateByTo(mutableMapOf()) { it.name }.also { scopes = it }
    } catch (_: IOException) {
        throw ArdiaSyncException.FolderUnavailable()
    }

    /** Reads a scope's files except the [known] ones. */
    fun read(scopeTag: String, known: Set<String>): Files {
        // A profile nothing was written for yet has no folder.
        val folder = scopes()[scopeTag] ?: return Files(emptyList(), emptySet(), 0)
        val names = try {
            folder.list().files
        } catch (_: IOException) {
            throw ArdiaSyncException.FolderUnavailable()
        }
        val present = names.mapNotNull(::fileId).toSet()
        val files = mutableListOf<Pair<String, ByteArray>>()
        var waiting = 0
        for (id in present) {
            if (id in known) continue
            val data = folder.read("$id$EXTENSION")
            if (data == null) waiting++ else files += id to data
        }
        return Files(files, present, waiting)
    }

    /**
     * Creates a file. One that is already there is this very file from an
     * attempt that didn't get to note it.
     */
    fun write(data: ByteArray, id: String, scopeTag: String) {
        try {
            val folder = scopes().getOrPut(scopeTag) { chain.createDirectory(scopeTag) }
            if ("$id$EXTENSION" !in folder.list().files) folder.create("$id$EXTENSION", data)
        } catch (_: IOException) {
            throw ArdiaSyncException.FolderUnavailable()
        }
    }

    companion object {
        private const val EXTENSION = ".nns"

        /** The names Ardia gives the folder it creates. */
        private val FOLDER_NAMES = listOf("Ardia Sync", "Netnyahoo Sync")

        /**
         * Finds the sync [chainTag] names in [root]: directly, in an "Ardia
         * Sync" folder inside, or [root] being that sync's own folder.
         */
        private fun locate(chainTag: String, root: ArdiaDirectory): ArdiaDirectory {
            if (root.name == chainTag) return root
            val inside = try {
                root.list().directories
            } catch (_: IOException) {
                throw ArdiaSyncException.FolderUnavailable()
            }
            // Only the chosen folder has to be readable.
            val nested = inside.filter { it.name in FOLDER_NAMES }
                .flatMap { folder -> runCatching { folder.list().directories }.getOrDefault(emptyList()) }
            val all = inside + nested
            all.firstOrNull { it.name == chainTag }?.let { return it }
            throw if (all.any { isTag(it.name) }) ArdiaSyncException.OtherPhrase() else ArdiaSyncException.NotASyncFolder()
        }

        /** Every sync has a folder with a name like this. */
        fun isTag(name: String): Boolean = name.length == 26 && name.all { it in 'a'..'z' || it in '2'..'7' }

        private fun fileId(name: String): String? =
            name.takeIf { it.endsWith(EXTENSION) }?.removeSuffix(EXTENSION)?.takeIf(::isTag)
    }
}
