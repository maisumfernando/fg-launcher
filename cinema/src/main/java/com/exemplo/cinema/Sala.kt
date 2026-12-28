package com.exemplo.cinema

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.media.tv.TvContract
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/** Um aplicativo de vídeo de mentira, comandado pelo teste: escreve na lista da TV e diz o que está tocando, do jeito bom e dos jeitos ruins. */
class Sala : Activity() {
    private val placa by lazy { TextView(this).apply { textSize = 34f; gravity = Gravity.CENTER } }
    private var sessao: MediaSession? = null
    private val cenas = intArrayOf(R.drawable.cena1, R.drawable.cena2, R.drawable.cena3)

    override fun onCreate(b: Bundle?) { super.onCreate(b); setContentView(placa); faz(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); faz(i) }
    override fun onDestroy() { sessao?.release(); super.onDestroy() }

    private fun faz(i: Intent) {
        placa.text = i.data?.let { "Abriu $it" } ?: "Começo"
        when (i.getStringExtra("faz")) {
            "limpa" -> contentResolver.delete(TvContract.WatchNextPrograms.CONTENT_URI, null, null)
            "escreve" -> escreve(i)
            "toca", "pausa" -> toca(i, i.getStringExtra("faz") == "toca")
            "para" -> { sessao?.release(); sessao = null }
            "sai" -> finish()
        }
    }

    private fun escreve(i: Intent) {
        val n = i.getIntExtra("n", 0); val agora = System.currentTimeMillis()
        val v = ContentValues().apply {
            put(TvContract.WatchNextPrograms.COLUMN_TYPE, TvContract.WatchNextPrograms.TYPE_MOVIE)
            put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, i.getIntExtra("tipo", 0))
            put(TvContract.WatchNextPrograms.COLUMN_TITLE, i.getStringExtra("titulo"))
            i.getStringExtra("episodio")?.let { put(TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE, it); put(TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, "2"); put(TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER, "5") }
            put(TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI, "android.resource://$packageName/${cenas[n % 3]}")
            put(TvContract.WatchNextPrograms.COLUMN_INTENT_URI, Intent(Intent.ACTION_VIEW, Uri.parse("cinema://ver/$n")).setClass(this@Sala, Sala::class.java).toUri(Intent.URI_INTENT_SCHEME))
            put(TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS, i.getIntExtra("minutos", 0) * 60_000)
            put(TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, i.getIntExtra("visto", 0) * 60_000)
            put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, agora - i.getIntExtra("atras", 0) * 60_000L)
        }
        placa.text = "Escreveu ${contentResolver.insert(TvContract.WatchNextPrograms.CONTENT_URI, v)}"
    }

    private fun toca(i: Intent, tocando: Boolean) {
        val s = sessao ?: MediaSession(this, "sala").also { sessao = it }
        val titulo = i.getStringExtra("titulo")
        s.setMetadata(if (titulo == null) null else MediaMetadata.Builder().apply {
            putString(MediaMetadata.METADATA_KEY_TITLE, titulo); i.getStringExtra("por")?.let { putString(MediaMetadata.METADATA_KEY_ARTIST, it) }
            i.getIntExtra("minutos", 0).takeIf { it > 0 }?.let { putLong(MediaMetadata.METADATA_KEY_DURATION, it * 60_000L) }
            putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, BitmapFactory.decodeResource(resources, cenas[i.getIntExtra("n", 0) % 3]))
        }.build())
        s.setPlaybackState(PlaybackState.Builder().setState(if (tocando) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, i.getIntExtra("visto", 0) * 60_000L, 1f).setActions(PlaybackState.ACTION_PLAY_PAUSE).build())
        s.isActive = true
        placa.text = if (tocando) "Tocando $titulo" else "Pausado $titulo"
    }
}
