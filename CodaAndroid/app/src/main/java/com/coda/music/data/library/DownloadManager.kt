package com.coda.music.data.library

import android.content.Context
import com.coda.music.data.model.Song
import com.coda.music.data.playback.AudioResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Streams an audio source into files/downloads with progress, like Coda 的离线下载. */
class DownloadManager(
    private val context: Context,
    private val library: LibraryStore,
    private val resolver: AudioResolver,
    private val scope: CoroutineScope,
) {
    private val client = OkHttpClient.Builder().build()
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress

    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors

    fun isDownloading(song: Song): Boolean = _progress.value.containsKey(song.uid)

    fun download(song: Song) {
        if (isDownloading(song)) return
        _progress.value = _progress.value + (song.uid to 0f)
        _errors.value = _errors.value - song.uid
        scope.launch(Dispatchers.IO) {
            runCatching {
                val audio = resolver.resolve(song)
                val dir = File(context.filesDir, "downloads/${song.sourceId}").apply { mkdirs() }
                val extension = audio.mimeType?.substringAfterLast('/')?.take(5)
                    ?.takeIf { it.matches(Regex("[a-z0-9]{2,5}")) } ?: "mp3"
                val safeName = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60)
                val file = File(dir, "${song.id}-$safeName.$extension")
                val temp = File(dir, "${file.name}.part")
                val request = Request.Builder().url(audio.uri).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
                    val body = response.body ?: error("下载失败：响应为空")
                    val total = body.contentLength()
                    var written = 0L
                    body.byteStream().use { input ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                written += read
                                if (total > 0) {
                                    _progress.value = _progress.value + (song.uid to (written.toFloat() / total))
                                }
                            }
                        }
                    }
                }
                if (file.exists()) file.delete()
                temp.renameTo(file)
                library.addDownload(
                    DownloadEntry(
                        song = song,
                        path = file.absolutePath,
                        quality = audio.quality,
                        size = file.length(),
                        savedAt = System.currentTimeMillis(),
                    ),
                )
                _progress.value = _progress.value - song.uid
            }.onFailure { error ->
                _progress.value = _progress.value - song.uid
                _errors.value = _errors.value + (song.uid to (error.message ?: "下载失败"))
            }
        }
    }

    fun remove(song: Song) {
        library.removeDownload(song)
        _progress.value = _progress.value - song.uid
    }

    fun clearCache() {
        File(context.cacheDir, "audio").deleteRecursively()
        File(context.cacheDir, "audio").mkdirs()
    }

    fun cacheSize(): Long {
        fun size(file: File): Long = if (!file.exists()) 0
        else if (file.isFile) file.length()
        else file.listFiles()?.sumOf { size(it) } ?: 0
        return size(File(context.cacheDir, "audio")) + size(File(context.filesDir, "downloads"))
    }
}
