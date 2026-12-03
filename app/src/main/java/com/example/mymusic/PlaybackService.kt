package com.example.mymusic

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import android.os.SystemClock
import android.content.Intent
import android.app.PendingIntent
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.withContext
import androidx.media3.session.DefaultMediaNotificationProvider

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class PlaybackService : MediaSessionService() {
    companion object { const val ACTION_ROUTE = "com.example.mymusic.ROUTE" }
    private lateinit var player: ExoPlayer
    private lateinit var overlapPlayer: ExoPlayer
    private var session: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var crossfadeJob: Job? = null
    private val smartMix by lazy { SmartMixStore(this) }
    private val musicFolderSettings by lazy { MusicFolderSettings(this) }
    private val snapshot by lazy { PlaybackSnapshot(this) }
    private val bookmarks by lazy { BookBookmarks(this) }
    private val bookArchive by lazy { BookArchive(this) }
    private var restoring = true
    private val metadata by lazy { Metadata(this, MusicDb.get(this).tracks()) }

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
        var recordedCurrentItem = false
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
            addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) recordedCurrentItem = false
                    val item = player.currentMediaItem
                    if (!restoring && player.isPlaying && !recordedCurrentItem) {
                        item?.mediaId?.toLongOrNull()?.let { id ->
                            recordedCurrentItem = true
                            val inSmartMix = prefs.getString("queue_mode", "off") == "smart" &&
                                item.mediaMetadata.extras?.getString(BOOK_KEY) == null
                            val startedAt = System.currentTimeMillis()
                            scope.launch(Dispatchers.IO) {
                                if (inSmartMix) smartMix.recordPlayback(id)
                                MusicDb.get(this@PlaybackService).plays().put(PlayEvent(trackId = id, playedAt = startedAt))
                            }
                        }
                    }
                    if (!player.isPlaying || events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                        events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                        events.contains(Player.EVENT_TIMELINE_CHANGED)) crossfadeJob?.cancel()
                    if (!restoring) {
                        bookmarks.save(player)
                        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_ENDED) {
                            archiveFinishedBook(player.currentMediaItem)
                        }
                        if (player.playbackState == Player.STATE_ENDED) finishChapterTimer(player.currentMediaItem)
                        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) snapshot.saveQueue(player)
                        else if (events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                            events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
                            events.contains(Player.EVENT_REPEAT_MODE_CHANGED) ||
                            events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) snapshot.savePosition(player)
                    }
                    if (!restoring && (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                        events.contains(Player.EVENT_IS_PLAYING_CHANGED) || events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
                        events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) || events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                        events.contains(Player.EVENT_POSITION_DISCONTINUITY) || events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) ||
                        events.contains(Player.EVENT_AVAILABLE_COMMANDS_CHANGED) || events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED) ||
                        events.contains(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED))) {
                        PlayerWidget.update(this@PlaybackService, player)
                    }
                }
                override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                    if (restoring) return
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                        bookmarks.markCompleted(oldPosition.mediaItem)
                        archiveFinishedBook(oldPosition.mediaItem)
                        finishChapterTimer(oldPosition.mediaItem)
                    } else if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) {
                        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
                        prefs.edit().remove("sleep_chapter").remove("sleep_book").apply()
                    }
                    // Media3 supplies the old item even when a controller replaces the whole queue.
                    bookmarks.save(oldPosition.mediaItem, oldPosition.positionMs)
                    bookmarks.save(newPosition.mediaItem, newPosition.positionMs)
                }
                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    if (restoring) return
                    val id = mediaItem?.mediaId?.toLongOrNull() ?: return
                    scope.launch(Dispatchers.IO) {
                        runCatching { metadata.fetchLyrics(id) }
                    }
                }
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != sessionId) {
                        sessionId = audioSessionId
                        attachEffects(audioSessionId)
                    }
                }
            })
        }
        overlapPlayer = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
            volume = 0f
        }
        val activityIntent = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        snapshot.restore(player)
        restoring = false
        session = MediaSession.Builder(this, player).setSessionActivity(activityIntent).build()
        PlayerWidget.update(this, player)
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build()
        notificationProvider.setSmallIcon(R.drawable.notification_icon)
        setMediaNotificationProvider(notificationProvider)
        scope.launch {
            var emptySmartQueue = emptyList<String>()
            var emptyRetryAt = 0L
            var widgetTick = 0L
            var checkpointTick = 0L
            while (true) {
                if (player.isPlaying) {
                    if (SystemClock.elapsedRealtime() - checkpointTick >= 5000L) {
                        snapshot.savePosition(player)
                        bookmarks.save(player)
                        checkpointTick = SystemClock.elapsedRealtime()
                    }
                    if (SystemClock.elapsedRealtime() - widgetTick >= 15000L) {
                        PlayerWidget.update(this@PlaybackService, player)
                        widgetTick = SystemClock.elapsedRealtime()
                    }
                }
                val queueMode = prefs.getString("queue_mode", "off")
                if (queueMode in listOf("random", "smart") && player.playWhenReady && player.mediaItemCount > 0 &&
                    player.mediaItemCount - player.currentMediaItemIndex <= 3) {
                    val currentId = player.currentMediaItem?.mediaId
                    val queueIds = (player.currentMediaItemIndex until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
                    val queueCount = player.mediaItemCount
                    val folder = musicFolderSettings.read().active
                    val skipRefill = queueMode == "smart" && player.playbackState != Player.STATE_ENDED &&
                        queueIds == emptySmartQueue && SystemClock.elapsedRealtime() < emptyRetryAt
                    val next = if (skipRefill) emptyList() else withContext(Dispatchers.IO) {
                        val db = MusicDb.get(this@PlaybackService)
                        val allowed = folder?.mediaIds(this@PlaybackService)
                        val tracks = db.tracks().all().filter { !it.isAudiobook && (allowed == null || it.id in allowed) }
                        if (queueMode == "smart") {
                            val history = db.plays().since(System.currentTimeMillis() - 90L * 86400000)
                            smartMix.next(tracks, history, favoriteTrackIds(this@PlaybackService),
                                blocked = queueIds.mapNotNull(String::toLongOrNull).toSet())
                        } else randomContinuation(tracks, currentId?.toLongOrNull())
                    }
                    if (!skipRefill && queueMode == "smart") {
                        emptySmartQueue = if (next.isEmpty()) queueIds else emptyList()
                        emptyRetryAt = SystemClock.elapsedRealtime() + 30000L
                    }
                    if (next.isNotEmpty() && musicFolderSettings.read().active == folder &&
                        prefs.getString("queue_mode", "off") == queueMode && player.currentMediaItem?.mediaId == currentId &&
                        player.mediaItemCount == queueCount && queueIds == (player.currentMediaItemIndex until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }) {
                        val resumeIndex = player.mediaItemCount.takeIf {
                            player.playbackState == Player.STATE_ENDED && player.playWhenReady
                        }
                        player.addMediaItems(next.map { track ->
                            MediaItem.Builder().setMediaId(track.id.toString()).setUri(track.uri)
                                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                                    .setAlbumTitle(track.album).setArtworkUri(track.artUri?.let(Uri::parse)).build()).build()
                        })
                        resumeIndex?.let { player.seekToDefaultPosition(it) }
                        if (player.currentMediaItemIndex > 30) {
                            player.removeMediaItems(0, player.currentMediaItemIndex - 10)
                        }
                    }
                }
                val deadline = prefs.getLong("sleep_until", 0)
                if (deadline > 0 && System.currentTimeMillis() >= deadline) {
                    player.pause()
                    overlapPlayer.pause()
                    prefs.edit().putLong("sleep_until", 0).apply()
                }
                val seconds = prefs.getInt("crossfade", 0)
                if (seconds > 0 && player.currentMediaItem?.mediaMetadata?.extras?.getString(BOOK_KEY) == null &&
                    crossfadeJob?.isActive != true && player.isPlaying &&
                    player.hasNextMediaItem() && player.duration > 0 &&
                    player.duration - player.currentPosition in 1..(seconds * 1000L)) {
                    crossfadeJob = scope.launch { crossfade(seconds * 1000L) }
                }
                delay(1000)
            }
        }
    }

    private fun archiveFinishedBook(item: MediaItem?) {
        if (item?.mediaMetadata?.extras?.getBoolean(BOOK_LAST_CHAPTER) == true) {
            scope.launch { bookArchive.record(item) }
        }
    }

    private suspend fun crossfade(duration: Long) {
        val index = player.nextMediaItemIndex
        if (index == C.INDEX_UNSET) return
        val next = player.getMediaItemAt(index)
        val fadeDuration = (player.duration - player.currentPosition).coerceIn(1L, duration)
        overlapPlayer.setMediaItem(next)
        overlapPlayer.volume = 0f
        overlapPlayer.prepare()
        overlapPlayer.play()
        try {
            while (player.isPlaying) {
                if (overlapPlayer.playerError != null) return
                if (overlapPlayer.isPlaying) {
                    val position = overlapPlayer.currentPosition
                    val remaining = player.duration - player.currentPosition
                    val ratio = (position.toFloat() / fadeDuration).coerceIn(0f, 1f)
                    player.volume = 1f - ratio
                    overlapPlayer.volume = ratio
                    if (remaining <= 80L || ratio >= 1f) {
                        player.seekTo(index, position)
                        return
                    }
                }
                delay(40)
            }
        } finally {
            if (!restoring) {
                player.volume = 1f
                overlapPlayer.stop()
            }
        }
    }

    private fun finishChapterTimer(item: MediaItem?) {
        if (item == null) return
        val prefs = getSharedPreferences("playback", MODE_PRIVATE)
        if (prefs.getLong("sleep_chapter", 0) > 0 && prefs.getLong("sleep_chapter", 0).toString() == item.mediaId &&
            prefs.getString("sleep_book", "") == item.mediaMetadata.extras?.getString(BOOK_KEY)) {
            player.pause()
            prefs.edit().remove("sleep_chapter").remove("sleep_book").apply()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ROUTE) {
            val id = intent.getIntExtra("device_id", -1)
            val manager = getSystemService(AUDIO_SERVICE) as AudioManager
            val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }
            if (device != null) {
                player.setPreferredAudioDevice(device)
                overlapPlayer.setPreferredAudioDevice(device)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun attachEffects(id: Int) {
        equalizer?.release(); bassBoost?.release(); loudnessEnhancer?.release()
        equalizer = runCatching { Equalizer(0, id).apply { enabled = true } }.getOrNull()
        bassBoost = runCatching { BassBoost(0, id).apply { enabled = true } }.getOrNull()
        loudnessEnhancer = runCatching { LoudnessEnhancer(id).apply { setTargetGain(500) } }.getOrNull()
        AudioEffects.equalizer = equalizer
        AudioEffects.bassBoost = bassBoost
        AudioEffects.loudnessEnhancer = loudnessEnhancer
        AudioEffects.restore(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        bookmarks.save(player)
        snapshot.saveQueue(player, immediate = true)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        bookmarks.save(player)
        snapshot.saveQueue(player, immediate = true)
        PlayerWidget.stopped(this)
        restoring = true
        AudioEffects.equalizer = null; AudioEffects.bassBoost = null; AudioEffects.loudnessEnhancer = null
        equalizer?.release(); bassBoost?.release(); loudnessEnhancer?.release()
        crossfadeJob?.cancel()
        session?.release(); player.release(); overlapPlayer.release()
        scope.cancel()
        super.onDestroy()
    }
}
