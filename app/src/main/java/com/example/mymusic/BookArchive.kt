package com.example.mymusic

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.util.AtomicFile
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.MediaItem
import coil.Coil
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class ArchivedBook(val key: String, val title: String, val author: String, val finishedAt: Long, val cover: String?)

/** The library can discard missing audio without touching a finished book's record or cover. */
class BookArchive(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("finished_books", Context.MODE_PRIVATE)
    private val folder = File(app.filesDir, "finished-book-covers")

    val changes get() = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map {
        prefs.all.mapNotNull { (key, value) ->
            runCatching { decode(key, value as String) }.getOrNull()
        }.sortedByDescending { it.finishedAt }
    }.flowOn(Dispatchers.IO)

    suspend fun record(item: MediaItem) {
        val metadata = item.mediaMetadata
        val bookKey = metadata.extras?.getString(BOOK_KEY) ?: return
        val title = metadata.albumTitle?.toString()?.takeIf(String::isNotBlank) ?: return
        record(bookKey, title, metadata.artist?.toString().orEmpty(), metadata.artworkUri?.toString())
    }

    suspend fun record(key: String, title: String, author: String, artwork: String?, finishedAt: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            val needsCover = writeLock.withLock {
                val old = prefs.getString(key, null)?.let { decode(key, it) }
                if (old == null) save(ArchivedBook(key, title, author, finishedAt, null))
                old?.cover == null && !artwork.isNullOrBlank()
            }
            if (!needsCover) return@withContext
            val cover = copyCover(key, requireNotNull(artwork)) ?: return@withContext
            writeLock.withLock {
                val book = prefs.getString(key, null)?.let { decode(key, it) } ?: return@withLock
                if (book.cover == null) save(book.copy(cover = cover))
            }
        }

    private fun decode(key: String, value: String): ArchivedBook = JSONObject(value).let { json ->
        ArchivedBook(key, json.getString("title"), json.optString("author"), json.getLong("finished"),
            json.optString("cover").takeIf(String::isNotBlank))
    }

    private fun save(book: ArchivedBook) {
        prefs.edit().putString(book.key, JSONObject().put("title", book.title).put("author", book.author)
            .put("finished", book.finishedAt).put("cover", book.cover.orEmpty()).toString()).apply()
    }

    private suspend fun copyCover(key: String, artwork: String): String? {
        try {
            val drawable = Coil.imageLoader(app).execute(ImageRequest.Builder(app).data(artwork)
                .size(280, 400).allowHardware(false).build()).drawable ?: return null
            folder.mkdirs()
            val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
            val file = File(folder, "$name.jpg")
            return writeLock.withLock {
                val atomic = AtomicFile(file)
                val stream = atomic.startWrite()
                try {
                    check(drawable.toBitmap().compress(Bitmap.CompressFormat.JPEG, 86, stream))
                    atomic.finishWrite(stream)
                } catch (failure: Exception) {
                    atomic.failWrite(stream)
                    throw failure
                }
                Uri.fromFile(file).toString()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
    }

    private companion object {
        val writeLock = Mutex()
    }
}
