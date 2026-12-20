package com.readinghisword.app.userdata.sync

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.IOException

/**
 * A folder the reader picked with the system file picker (ACTION_OPEN_DOCUMENT_TREE), through any document
 * provider: Google Drive, Dropbox, OneDrive, Nextcloud, Syncthing, an SD card. No SDKs or accounts: the provider
 * does the network part, and the app only sees documents.
 *
 * Writing the own file: the new text goes to a temporary document first and is read back to check it. Where the
 * provider can rename, the old file is then removed and the checked copy renamed into place, so the folder never
 * holds a half-written sync file (at worst, for a moment, none). Where it can't, the file is rewritten in place
 * and read back; the checked temporary copy stays until that succeeded.
 */
class SafSyncFolder(private val resolver: ContentResolver, private val tree: Uri) : SyncFolder {

    private data class Doc(val id: String, val name: String, val flags: Int, val isDir: Boolean)

    private fun docUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun children(): List<Doc> {
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS, Document.COLUMN_MIME_TYPE)
        val out = ArrayList<Doc>()
        val c = try {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            resolver.query(uri, cols, null, null, null)
        } catch (e: FileNotFoundException) {
            throw SecurityException("folder is gone", e)
        } catch (e: IllegalArgumentException) {
            throw SecurityException("folder is gone", e)
        } ?: throw IOException("provider gave no listing")
        c.use {
            while (it.moveToNext()) {
                out += Doc(it.getString(0) ?: continue, it.getString(1).orEmpty(), it.getInt(2), it.getString(3) == Document.MIME_TYPE_DIR)
            }
        }
        return out
    }

    private fun find(name: String): Doc? = children().firstOrNull { !it.isDir && it.name == name }

    override fun list(): List<String> = children().filter { !it.isDir }.map { it.name }

    override fun read(name: String): String? {
        val doc = find(name) ?: return null
        return readUri(docUri(doc.id))
    }

    private fun readUri(uri: Uri): String =
        (resolver.openInputStream(uri) ?: throw IOException("can't open $uri")).use { it.readBytes().decodeToString() }

    private fun writeUri(uri: Uri, bytes: ByteArray) {
        // "wt" truncates; a few providers only know "w" (the read-back below catches one that leaves old bytes).
        val out = try {
            resolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            resolver.openOutputStream(uri, "w")
        } catch (_: UnsupportedOperationException) {
            resolver.openOutputStream(uri, "w")
        }
        (out ?: throw IOException("can't write $uri")).use { it.write(bytes) }
        if (!readUri(uri).toByteArray().contentEquals(bytes)) throw IOException("$uri didn't keep what was written")
    }

    private fun create(name: String, mime: String): Uri {
        val parent = docUri(DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(resolver, parent, mime, name) ?: throw IOException("can't create $name")
    }

    private fun flags(uri: Uri): Int =
        resolver.query(uri, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { if (it.moveToFirst()) it.getInt(0) else 0 } ?: 0

    override fun writeAtomically(name: String, text: String) {
        val bytes = text.toByteArray()
        val tmpName = SyncEngine.tempName(name)
        children().filter { it.name == tmpName }.forEach { runCatching { DocumentsContract.deleteDocument(resolver, docUri(it.id)) } }
        // octet-stream, so no provider adds an extension of its own to the temporary name.
        val tmp = create(tmpName, "application/octet-stream")
        try {
            writeUri(tmp, bytes)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, tmp) }
            throw e
        }
        val old = find(name)
        if (flags(tmp) and Document.FLAG_SUPPORTS_RENAME != 0) {
            if (old != null) DocumentsContract.deleteDocument(resolver, docUri(old.id))
            val renamed = runCatching { DocumentsContract.renameDocument(resolver, tmp, name) }.getOrNull()
            if (renamed != null || find(name) != null) return
            // Rename failed after all: fall through and write the file in place from the checked copy's bytes.
        }
        val target = (find(name) ?: old)?.let { docUri(it.id) }?.takeIf { exists(it) } ?: create(name, "application/json")
        writeUri(target, bytes)
        runCatching { DocumentsContract.deleteDocument(resolver, tmp) }
    }

    private fun exists(uri: Uri) = runCatching { resolver.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } == true }.getOrDefault(false)

    override fun delete(name: String) {
        find(name)?.let { DocumentsContract.deleteDocument(resolver, docUri(it.id)) }
    }

    /** The folder's name, for the status line. */
    fun displayName(): String? = runCatching {
        val uri = docUri(DocumentsContract.getTreeDocumentId(tree))
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
}
