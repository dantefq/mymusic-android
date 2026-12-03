package com.example.mymusic

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

internal data class MusicFolder(val volume: String, val path: String) {
    val label: String get() = path.trimEnd('/').ifBlank { volume }

    companion object {
        fun from(uri: Uri): MusicFolder? {
            if (uri.authority != "com.android.externalstorage.documents") return null
            val parts = runCatching { DocumentsContract.getTreeDocumentId(uri).split(':', limit = 2) }.getOrNull()
                ?.takeIf { it.size == 2 } ?: return null
            val volume = if (parts[0].equals("primary", true)) MediaStore.VOLUME_EXTERNAL_PRIMARY else parts[0].lowercase(java.util.Locale.ROOT)
            if (volume.isBlank()) return null
            val path = parts[1].trim('/')
            return MusicFolder(volume, if (path.isEmpty()) "" else "$path/")
        }
    }

    fun mediaIds(context: Context): Set<Long> {
        val uri = MediaStore.Audio.Media.getContentUri(volume)
        val column = MediaStore.Audio.Media.RELATIVE_PATH
        return runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media._ID, column),
                if (path.isEmpty()) null else "$column LIKE ?",
                if (path.isEmpty()) null else arrayOf("$path%"), null)?.use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) {
                        if (cursor.getString(1).orEmpty().startsWith(path)) add(cursor.getLong(0))
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptySet())
    }
}

internal data class MusicFolderPreference(val folder: MusicFolder? = null, val enabled: Boolean = false) {
    val active: MusicFolder? get() = folder.takeIf { enabled }
}

internal class MusicFolderSettings(context: Context) {
    private val prefs = context.getSharedPreferences("music_folder", Context.MODE_PRIVATE)

    fun read(): MusicFolderPreference {
        val volume = prefs.getString("volume", null)
        val folder = volume?.let { MusicFolder(it, prefs.getString("path", "").orEmpty()) }
        return MusicFolderPreference(folder, folder != null && prefs.getBoolean("enabled", false))
    }

    fun select(folder: MusicFolder) {
        prefs.edit().putString("volume", folder.volume).putString("path", folder.path).putBoolean("enabled", true).apply()
    }

    fun enable(enabled: Boolean) { prefs.edit().putBoolean("enabled", enabled).apply() }

    val changes get() = callbackFlow {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
