package com.fglauncher.app.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.fglauncher.app.Hub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

/** Um aviso, da própria TV ou vindo do celular. */
data class Notice(val key: String, val app: String, val title: String, val text: String, val at: Long, val fromPhone: Boolean, val icon: Bitmap? = null, val source: String = "")

/** O que está tocando, seja qual for o aplicativo: Spotify, Deezer, YouTube Music ou o reprodutor do launcher. */
data class NowPlaying(val pkg: String, val title: String, val artist: String, val album: String, val art: Bitmap?, val playing: Boolean, val duration: Long, val position: Long, val positionAt: Long, val rate: Float, val canSeek: Boolean, val controller: MediaController) {
    fun positionNow(): Long = if (!playing) position else (position + ((SystemClock.elapsedRealtime() - positionAt) * rate).toLong()).coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
}

object Notices {
    private val state = MutableStateFlow<List<Notice>>(emptyList())
    val all: StateFlow<List<Notice>> = state
    private val music = MutableStateFlow<NowPlaying?>(null)
    val playing: StateFlow<NowPlaying?> = music

    internal fun setPlaying(n: NowPlaying?) { music.value = n }

    fun add(hub: Hub, n: Notice, popup: Boolean) {
        state.value = (listOf(n) + state.value.filter { it.key != n.key }).take(60)
        if (popup && !quiet(hub)) HelperService.instance?.showNotice(n)
    }

    fun remove(key: String) {
        state.value = state.value.filter { it.key != key }
        NoticeService.instance?.let { runCatching { it.cancelNotification(key) } }
    }

    /** A pessoa mudou quem pode avisar: a lista é refeita com o que ainda está valendo. */
    fun review(hub: Hub) {
        state.value = state.value.filter { it.fromPhone || it.source.isEmpty() || Quiet.speaks(it.source, hub.store.now.noticeApps, Quiet.sort(hub.app, it.source, it.app)) }
        NoticeService.instance?.again()
    }

    fun clear() {
        state.value = emptyList()
        NoticeService.instance?.let { runCatching { it.cancelAllNotifications() } }
    }

    internal fun gone(key: String) { state.value = state.value.filter { it.key != key || it.fromPhone } }

    internal fun quiet(hub: Hub): Boolean {
        val c = hub.store.now
        if (c.quietFrom < 0 || c.quietTo < 0 || c.quietFrom == c.quietTo) return false
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (c.quietFrom < c.quietTo) h in c.quietFrom until c.quietTo else h >= c.quietFrom || h < c.quietTo
    }
}

class NoticeService : NotificationListenerService() {
    private val hub by lazy { Hub.get(this) }
    private var sessions: MediaSessionManager? = null
    private val callbacks = HashMap<MediaController, MediaController.Callback>()
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    override fun onListenerConnected() {
        instance = this
        runCatching { activeNotifications.orEmpty().forEach { take(it, popup = false) } }
        runCatching {
            val me = ComponentName(this, NoticeService::class.java)
            sessions = getSystemService(MediaSessionManager::class.java).also { it.addOnActiveSessionsChangedListener(listener, me); watch(it.getActiveSessions(me)) }
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        runCatching { sessions?.removeOnActiveSessionsChangedListener(listener) }
        watch(emptyList())
    }

    fun again() { runCatching { activeNotifications.orEmpty().forEach { take(it, popup = false) } } }

    override fun onNotificationPosted(sbn: StatusBarNotification) = take(sbn, popup = true)
    override fun onNotificationRemoved(sbn: StatusBarNotification) = Notices.gone(sbn.key)

    private fun take(sbn: StatusBarNotification, popup: Boolean) {
        val n = sbn.notification
        if (sbn.isOngoing || sbn.packageName == packageName || n.category == Notification.CATEGORY_TRANSPORT || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val pkg = sbn.packageName; val label = hub.apps.labelOf(pkg); val conf = hub.store.now
        if (pkg !in conf.noticeSeen) hub.store.edit { c -> c.copy(noticeSeen = (listOf(pkg) + (c.noticeSeen - pkg)).take(40)) }
        if (!Quiet.speaks(pkg, conf.noticeApps, Quiet.sort(hub.app, pkg, label))) { Notices.gone(sbn.key); return }
        // O que o próprio Android considera sem pressa entra na lista, mas não surge na tela.
        val loud = runCatching { Ranking().let { r -> !currentRanking.getRanking(sbn.key, r) || r.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT } }.getOrDefault(true)
        Notices.add(hub, Notice(sbn.key, label, title, text, sbn.postTime, fromPhone = false, source = pkg), popup && loud)
    }

    private fun watch(controllers: List<MediaController>) {
        callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        callbacks.clear()
        controllers.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = publish(controllers)
                override fun onMetadataChanged(metadata: MediaMetadata?) = publish(controllers)
                override fun onSessionDestroyed() = publish(controllers - c)
            }
            runCatching { c.registerCallback(cb) }
            callbacks[c] = cb
        }
        publish(controllers)
    }

    private fun publish(controllers: List<MediaController>) {
        val best = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED && it.metadata != null }
        Notices.setPlaying(best?.let(::describe))
        runCatching { hub.watch.heard(controllers) }
    }

    private fun describe(c: MediaController): NowPlaying? {
        val m = c.metadata ?: return null
        val s = c.playbackState
        val title = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        return NowPlaying(
            pkg = c.packageName, title = title,
            artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty(),
            album = m.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            playing = s?.state == PlaybackState.STATE_PLAYING, duration = m.getLong(MediaMetadata.METADATA_KEY_DURATION),
            position = s?.position ?: 0, positionAt = s?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(), rate = s?.playbackSpeed ?: 1f,
            canSeek = (s?.actions ?: 0) and PlaybackState.ACTION_SEEK_TO != 0L, controller = c,
        )
    }

    companion object {
        @Volatile var instance: NoticeService? = null
            private set
        fun reconnect(context: Context) = runCatching { requestRebind(ComponentName(context, NoticeService::class.java)) }
    }
}
