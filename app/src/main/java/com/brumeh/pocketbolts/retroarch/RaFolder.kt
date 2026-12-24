package com.brumeh.pocketbolts.retroarch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.URLDecoder

/**
 * RetroArch's files folder (retroarch.cfg and its keychain) through a folder grant the user gives
 * once in the system picker, for when there is no shell. Stock Android 11+ refuses grants inside
 * Android/data, but these handhelds' pickers allow it when pointed at the folder (Pocket S on
 * Android 13, Pocket Air Mini on Android 11); a picker that refuses leaves the Shizuku route.
 */
class RaFolder(private val context: Context) {
    private val resolver get() = context.contentResolver

    private val _granted = MutableStateFlow(false)
    /** A grant on RetroArch's files folder is held (read and write). */
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    init {
        refresh()
    }

    /** Looks at the held grants again (one can be revoked in Android's settings). */
    fun refresh(): Boolean = (tree() != null).also { _granted.value = it }

    private fun tree(): Uri? = resolver.persistedUriPermissions
        .firstOrNull { it.isReadPermission && it.isWritePermission && isRetroArchFiles(it.uri.toString()) }?.uri

    /** Keeps the grant the picker returned, only when it is RetroArch's files folder. */
    fun take(tree: Uri): Boolean {
        if (!isRetroArchFiles(tree.toString())) return false
        val ok = runCatching {
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        refresh()
        return ok
    }

    private fun doc(tree: Uri, name: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree) + "/" + name)

    /** [name]'s text, or null when the file is not there or the grant is gone. */
    suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        val tree = tree() ?: return@withContext null
        runCatching { resolver.openInputStream(doc(tree, name))?.use { it.readBytes().decodeToString() } }.getOrNull()
    }

    suspend fun exists(name: String): Boolean = read(name) != null

    /** [name]'s text, or null when it is not there; a file there that can't be read, or a grant gone, throws. */
    suspend fun readIfThere(name: String): String? = withContext(Dispatchers.IO) {
        val tree = tree() ?: throw java.io.IOException("no folder grant")
        try {
            resolver.openInputStream(doc(tree, name))?.use { it.readBytes().decodeToString() } ?: throw java.io.IOException("$name could not be read")
        } catch (e: java.io.FileNotFoundException) {
            null
        }
    }

    /**
     * Writes [text] to [name], in place when it exists ("wt" keeps the file and its owner, so
     * RetroArch reads it as before), else as a new file. False when the grant is gone.
     */
    suspend fun write(name: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val tree = tree() ?: return@withContext false
        val target = doc(tree, name).takeIf { runCatching { resolver.openInputStream(it)?.close() }.isSuccess }
            ?: runCatching {
                DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), "application/octet-stream", name)
            }.getOrNull()
            ?: return@withContext false
        runCatching { resolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) } != null }.getOrDefault(false)
    }

    suspend fun delete(name: String): Boolean = withContext(Dispatchers.IO) {
        val tree = tree() ?: return@withContext false
        runCatching { DocumentsContract.deleteDocument(resolver, doc(tree, name)) }.getOrDefault(false)
    }

    companion object {
        private const val AUTHORITY = "com.android.externalstorage.documents"
        const val FOLDER = "primary:Android/data/${RetroArch.PKG}/files"

        /** Where the picker opens: inside the folder, which is what lets these pickers allow it. */
        fun initialUri(): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, FOLDER)

        /** [treeUri] is a grant on RetroArch's files folder itself, not a parent, child or other app's. */
        fun isRetroArchFiles(treeUri: String): Boolean {
            val prefix = "content://$AUTHORITY/tree/"
            if (!treeUri.startsWith(prefix)) return false
            val id = treeUri.removePrefix(prefix).substringBefore('/')
            return runCatching { URLDecoder.decode(id, "UTF-8") }.getOrNull() == FOLDER
        }
    }
}
