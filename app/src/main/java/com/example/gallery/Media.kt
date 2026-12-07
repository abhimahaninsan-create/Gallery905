package com.example.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val album: String,
    val dateAdded: Long,
)

fun loadMedia(context: Context): List<MediaItem> {
    val out = ArrayList<MediaItem>()
    val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
        MediaStore.Files.FileColumns.DATE_ADDED,
    )
    val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
    val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
    val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
    context.contentResolver.query(
        MediaStore.Files.getContentUri("external"),
        projection,
        selection,
        arrayOf(image.toString(), video.toString()),
        "${MediaStore.Files.FileColumns.DATE_ADDED} DESC",
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
        val typeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val bucketCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
        val dateCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
        while (c.moveToNext()) {
            val id = c.getLong(idCol)
            val isVideo = c.getInt(typeCol) == video
            val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            out += MediaItem(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                isVideo = isVideo,
                album = c.getString(bucketCol) ?: "Other",
                dateAdded = c.getLong(dateCol),
            )
        }
    }
    return out
}
