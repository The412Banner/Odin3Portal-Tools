package com.the412banner.odin3tools.core.backup

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/** Storage Access Framework helpers for a folder (tree) the user picked. */
object Saf {
    data class Doc(val uri: Uri, val name: String, val mime: String, val size: Long, val modified: Long) {
        val isDir get() = mime == Document.MIME_TYPE_DIR
    }

    const val BIN = "application/octet-stream"

    fun rootDoc(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    fun children(cr: ContentResolver, tree: Uri, parent: Uri): List<Doc> {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val cols = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
        val out = mutableListOf<Doc>()
        cr.query(kids, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                out += Doc(
                    DocumentsContract.buildDocumentUriUsingTree(tree, id),
                    c.getString(1) ?: "", c.getString(2) ?: "",
                    if (c.isNull(3)) -1 else c.getLong(3),
                    if (c.isNull(4)) 0 else c.getLong(4),
                )
            }
        }
        return out
    }

    fun find(cr: ContentResolver, tree: Uri, parent: Uri, name: String): Doc? = children(cr, tree, parent).firstOrNull { it.name == name }

    fun createDir(cr: ContentResolver, parent: Uri, name: String): Uri =
        DocumentsContract.createDocument(cr, parent, Document.MIME_TYPE_DIR, name) ?: error("could not create folder $name")

    /** Binary MIME type keeps the name as given (no extension added). */
    fun createFile(cr: ContentResolver, parent: Uri, name: String): Uri =
        DocumentsContract.createDocument(cr, parent, BIN, name) ?: error("could not create $name")

    fun name(cr: ContentResolver, uri: Uri): String? = runCatching {
        cr.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun readText(cr: ContentResolver, uri: Uri): String? = runCatching {
        cr.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()

    fun writeText(cr: ContentResolver, uri: Uri, text: String) {
        (cr.openOutputStream(uri, "wt") ?: error("could not open $uri")).use { it.write(text.toByteArray()) }
    }

    fun persist(cr: ContentResolver, tree: Uri, write: Boolean) {
        val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { cr.takePersistableUriPermission(tree, if (write) rw else Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .recoverCatching { cr.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun hasPermission(cr: ContentResolver, tree: Uri, write: Boolean): Boolean =
        cr.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && (!write || it.isWritePermission) }

    /** "primary:Download/Backups" -> "Internal storage/Download/Backups". */
    fun displayPath(tree: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
        val vol = id.substringBefore(':')
        val rest = id.substringAfter(':', "")
        val head = if (vol == "primary") "Internal storage" else "Card $vol"
        return if (rest.isEmpty()) head else "$head/$rest"
    }

    fun isPrimary(tree: Uri): Boolean = runCatching { DocumentsContract.getTreeDocumentId(tree).startsWith("primary:") }.getOrDefault(false)
}
