package com.example.audio.scanner

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.core.database.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Real MediaStore scanner and zero-permission Storage Access Framework (SAF) folder/file importer.
 */
object LibraryScanner {

    private val supportedExtensions = setOf(
        "flac", "wav", "wave", "bwf", "rf64", "w64", "aiff", "aif", "aifc", "caf",
        "ape", "wv", "tta", "tak",
        "mp3", "aac", "m4a", "mp4", "ogg", "oga", "opus", "amr", "awb", "wma", "dts", "mpc",
        "dsf", "dff", "mid", "midi", "alac", "ac3", "ec3",
        "mod", "xm", "s3m", "it", "mptm", "mtm", "stm", "669", "med", "okt", "umx"
    )

    suspend fun scanMediaStore(
        context: Context,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> }
    ): List<TrackEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<TrackEntity>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.COMPOSER,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val composerCol = cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER)
                val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

                val totalCount = cursor.count.coerceAtLeast(0)
                onProgress(0, totalCount)
                var processed = 0

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val fileName = cursor.getString(nameCol) ?: "track_$id"
                    val fullPath = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val folder = fullPath.substringBeforeLast('/', "Music")

                    val parsed = AudioMetadataParser.parseUri(context, uri, folder, fileName)
                    val entity = (parsed ?: TrackEntity(
                        uriString = uri.toString(),
                        title = cursor.getString(titleCol).orEmpty().ifBlank { fileName },
                        artist = cursor.getString(artistCol).orEmpty().ifBlank { "Unknown Artist" },
                        album = cursor.getString(albumCol).orEmpty().ifBlank { "Unknown Album" },
                        folderPath = folder,
                        fileName = fileName,
                        mimeType = cursor.getString(mimeCol).orEmpty(),
                        durationMs = cursor.getLong(durCol),
                        fileSizeBytes = cursor.getLong(sizeCol)
                    )).copy(
                        composer = if (composerCol >= 0) cursor.getString(composerCol).orEmpty() else parsed?.composer.orEmpty(),
                        year = if (yearCol >= 0 && cursor.getInt(yearCol) > 0) cursor.getInt(yearCol) else parsed?.year ?: 0,
                        trackNumber = if (trackCol >= 0 && cursor.getInt(trackCol) > 0) cursor.getInt(trackCol) else parsed?.trackNumber ?: 0,
                        dateAddedMs = if (addedCol >= 0) cursor.getLong(addedCol) * 1000L else System.currentTimeMillis()
                    )
                    results.add(entity)
                    processed++
                    if (processed % 8 == 0 || processed == totalCount) {
                        onProgress(processed, totalCount)
                    }
                }
            }
        }
        results
    }

    suspend fun importDocumentTree(context: Context, treeUri: Uri): List<TrackEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val found = mutableListOf<TrackEntity>()
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            walkTree(context, treeUri, rootDocId, rootDocId.substringAfterLast('/'), found, 0)
            found
        }

    suspend fun importSingleFile(context: Context, fileUri: Uri): TrackEntity? =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    fileUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            AudioMetadataParser.parseUri(context, fileUri, "Imported Files")
        }

    private fun walkTree(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        folderName: String,
        out: MutableList<TrackEntity>,
        depth: Int
    ) {
        if (depth > 5 || out.size >= 500) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkTree(context, treeUri, docId, name, out, depth + 1)
                    } else {
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (mime.startsWith("audio/") || ext in supportedExtensions) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            AudioMetadataParser.parseUri(context, fileUri, folderName, name)?.let { out.add(it) }
                        }
                    }
                }
            }
        }
    }
}
