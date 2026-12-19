package com.xianqi.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.graphics.scale
import java.io.File
import androidx.core.graphics.scale
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

internal data class Document(
    val uri: String,
    val filename: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val album: String = "",
    val lyrics: String = "",
    val coverBytes: ByteArray? = null,
)

private val AudioExtensions = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus")
private const val MaxLyricsBytes = 512 * 1024

/** Run off the main thread. A provider may allow streaming but not metadata extraction. */
internal fun Context.readDocument(uri: Uri, persistPermission: Boolean = true): Document? {
    if (uri.scheme != "content") return null
    val name = try {
        val filename = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        if (persistPermission) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        filename?.takeIf { it.isNotBlank() } ?: "本地音频"
    } catch (_: RuntimeException) {
        return null
    }
    val fallback = Document(uri.toString(), name, name, "", 0)
    return try {
        MediaMetadataRetriever().use { tags ->
            tags.setDataSource(this, uri)
            fun tag(key: Int) = tags.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            fallback.copy(
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name,
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
                coverBytes = tags.embeddedPicture,
            )
        }
    } catch (_: IOException) {
        fallback
    } catch (_: RuntimeException) {
        fallback
    }
}

/** Recursively scans a SAF folder tree, pairing audio files with sibling .lrc lyrics. */
internal fun Context.scanAudioTree(treeUri: Uri): List<Document> {
    if (treeUri.scheme != "content") return emptyList()
    try {
        contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (_: RuntimeException) {
        return emptyList()
    }
    val rootId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (_: RuntimeException) {
        return emptyList()
    }
    val audioFiles = mutableListOf<Pair<String, Uri>>()
    val lrcFiles = mutableMapOf<String, Uri>()

    fun walk(parentDocId: String, dirKey: String, depth: Int) {
        if (depth > 4) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        try {
            contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val displayName = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(docId, "$dirKey/$displayName", depth + 1)
                    } else {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val ext = displayName.substringAfterLast('.', "").lowercase()
                        val baseKey = "$dirKey/${displayName.substringBeforeLast('.').lowercase()}"
                        when {
                            ext == "lrc" -> lrcFiles[baseKey] = docUri
                            ext in AudioExtensions || mime.startsWith("audio/") -> audioFiles += baseKey to docUri
                        }
                    }
                }
            }
        } catch (_: RuntimeException) {
            return
        }
    }

    walk(rootId, "", 0)
    return audioFiles.mapNotNull { (baseKey, audioUri) ->
        val doc = readDocument(audioUri, persistPermission = false) ?: return@mapNotNull null
        val lyrics = lrcFiles[baseKey]?.let { readTextDocument(it) }.orEmpty()
        if (lyrics.isNotEmpty()) doc.copy(lyrics = lyrics) else doc
    }
}

internal fun Context.readTextDocument(uri: Uri): String? {
    if (uri.scheme != "content") return null
    return try {
        contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArray(MaxLyricsBytes + 1)
            var total = 0
            while (total < buf.size) {
                val read = stream.read(buf, total, buf.size - total)
                if (read <= 0) break
                total += read
            }
            if (total > MaxLyricsBytes) return null
            buf.copyOf(total).toString(Charsets.UTF_8).replace("\uFEFF", "").trim()
        }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}

internal fun Context.coverCacheFile(uriString: String): File {
    val digest = MessageDigest.getInstance("SHA-256").digest(uriString.toByteArray(Charsets.UTF_8))
    val key = digest.joinToString("") { "%02x".format(it) }.take(32)
    return File(File(filesDir, "covers"), "$key.jpg")
}

internal fun Context.cacheCoverArt(uriString: String, bytes: ByteArray?): String? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val maxEdge = 512
        val longest = maxOf(decoded.width, decoded.height)
        val scaled = if (longest > maxEdge) {
            val ratio = maxEdge.toFloat() / longest.toFloat()
            decoded.scale(
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
            )
        } else {
            decoded
        }
        val outFile = coverCacheFile(uriString)
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, fos)
        }
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        outFile.absolutePath
    } catch (_: RuntimeException) {
        null
    } catch (_: IOException) {
        null
    }
}

/** Run off the main thread to verify persisted SAF read grants still resolve. */
internal fun Context.isDocumentReadable(uri: Uri): Boolean {
    if (uri.scheme != "content") return false
    return try {
        contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }
}
