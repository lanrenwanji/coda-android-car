package com.coda.music.data.library

import android.content.Context
import android.provider.MediaStore
import com.coda.music.data.model.AlbumRef
import com.coda.music.data.model.ArtistRef
import com.coda.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the device's audio library so Coda has something to play without plugins. */
class LocalMusicScanner(private val context: Context) {

    suspend fun scan(): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val albumId = cursor.getLong(albumIdColumn)
                    songs += Song(
                        id = id.toString(),
                        sourceId = "local",
                        title = clean(cursor.getString(titleColumn)) ?: "未知歌曲",
                        artists = listOf(ArtistRef("", clean(cursor.getString(artistColumn)) ?: "未知歌手")),
                        album = AlbumRef(albumId.toString(), clean(cursor.getString(albumColumn)) ?: "未知专辑"),
                        durationMs = cursor.getLong(durationColumn),
                        coverUrl = "content://media/external/audio/albumart/$albumId",
                        data = mapOf(
                            "uri" to android.content.ContentUris.withAppendedId(
                                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                                id,
                            ).toString(),
                            "path" to (cursor.getString(dataColumn) ?: ""),
                        ),
                    )
                }
            }
        }
        songs
    }

    private fun clean(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        return trimmed.takeIf { it.isNotEmpty() && it != "<unknown>" && it != "Unknown" }
    }
}
