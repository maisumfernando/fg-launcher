package com.fglauncher.app.remote

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import androidx.annotation.RequiresApi
import com.fglauncher.app.Hub
import com.fglauncher.app.R
import com.fglauncher.app.core.t
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Ouvir pelo celular: a TV captura o som que está tocando e manda, pela rede da casa, para cada celular conectado. Cada
 * pessoa usa o próprio fone, Bluetooth ou com fio, e a TV fica muda. O Android deixa cada aplicativo decidir se o som dele
 * pode ser capturado, e o launcher respeita essa escolha: os que proíbem ficam em silêncio no celular.
 */
object SoundShare {
    const val RATE = 48_000
    private val clients = CopyOnWriteArrayList<ArrayBlockingQueue<ByteArray>>()
    private val on = MutableStateFlow(false)
    val active: StateFlow<Boolean> = on
    private val count = MutableStateFlow(0)
    val listeners: StateFlow<Int> = count

    internal fun setActive(v: Boolean) { on.value = v }

    internal fun push(data: ByteArray) {
        for (q in clients) if (!q.offer(data)) { q.poll(); q.offer(data) }
    }

    /** Um celular por conexão. Fila curta: se a rede engasgar, o som velho é descartado em vez de atrasar. */
    fun stream(socket: Socket) {
        socket.tcpNoDelay = true
        socket.sendBufferSize = 24 * 1024
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nCache-Control: no-store\r\nX-Rate: $RATE\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
        val q = ArrayBlockingQueue<ByteArray>(12)
        clients += q
        count.value = clients.size
        val silence = ByteArray(RATE / 50 * 4)
        try {
            while (true) { out.write(q.poll(400, TimeUnit.MILLISECONDS) ?: if (on.value) continue else silence); out.flush() }
        } catch (_: Exception) {
            // O celular saiu.
        } finally {
            clients -= q
            count.value = clients.size
        }
    }
}

/** Pede ao Android a licença para capturar o som. A pergunta aparece na tela a cada vez: é uma proteção do sistema. */
class ListenActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Build.VERSION.SDK_INT < 29) { Hub.get(this).toast(t("Ouvir pelo celular precisa de Android 10 ou mais novo na TV")); finish(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) else ask()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) ask() else finish()
    }

    @Suppress("DEPRECATION")
    private fun ask() = runCatching { startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 2) }.onFailure { Hub.get(this).toast(t("Esta TV não oferece a captura de som")); finish() }.let {}

    @Deprecated("API antiga, suficiente aqui")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result == RESULT_OK && data != null) startForegroundService(Intent(this, ListenService::class.java).putExtra("permissao", data))
        finish()
    }

    companion object {
        fun toggle(context: Context) {
            if (SoundShare.active.value) context.stopService(Intent(context, ListenService::class.java))
            else context.startActivity(Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

class ListenService : Service() {
    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    private var muted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("som", t("Ouvir pelo celular"), NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "som").setSmallIcon(R.drawable.ic_mark).setContentTitle(t("Som da TV no celular")).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(7, n)
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("permissao")
        if (data == null || Build.VERSION.SDK_INT < 29 || !begin(data)) stopSelf()
        return START_NOT_STICKY
    }

    @RequiresApi(29)
    private fun begin(data: Intent): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, data) ?: return false
        projection = p
        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() = stopSelf() }, null)
        val config = AudioPlaybackCaptureConfiguration.Builder(p).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SoundShare.RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val r = runCatching { AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(SoundShare.RATE / 50 * 4 * 6).setAudioPlaybackCaptureConfig(config).build() }.getOrNull() ?: return false
        record = r
        r.startRecording()
        SoundShare.setActive(true)
        Hub.get(this).phone.start()
        mute(true)
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val size = SoundShare.RATE / 50 * 4
            while (record === r) {
                val b = ByteArray(size)
                var at = 0
                while (at < size) { val got = r.read(b, at, size - at); if (got <= 0) return@Thread; at += got }
                SoundShare.push(b)
            }
        }.start()
        return true
    }

    private fun mute(on: Boolean) {
        if (muted == on) return
        muted = on
        runCatching { getSystemService(AudioManager::class.java).adjustStreamVolume(AudioManager.STREAM_MUSIC, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0) }
    }

    override fun onDestroy() {
        val r = record
        record = null
        runCatching { r?.stop(); r?.release() }
        runCatching { projection?.stop() }
        mute(false)
        SoundShare.setActive(false)
        super.onDestroy()
    }
}
