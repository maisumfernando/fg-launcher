package com.fglauncher.app.cine

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Mostra o vídeo do celular com o menor atraso possível: cada quadro vai para a tela assim que sai do decodificador, e o que
 * se atrasa é jogado fora. Não há relógio nem folga, como haveria num filme.
 * @param needKey é preciso um quadro inteiro para continuar.
 * @param onPicture o primeiro quadro apareceu.
 * @param onStuck o decodificador desta TV desistiu.
 */
class CineVideo(private val needKey: () -> Unit, private val onPicture: () -> Unit, private val onStuck: () -> Unit) {
    private class Frame(val key: Boolean, val timeUs: Long, val data: ByteBuffer)
    private class Setup(val width: Int, val height: Int, val headers: ByteBuffer)

    private val thread = HandlerThread("fg-cine").apply { start() }
    private val handler = Handler(thread.looper)
    private var codec: MediaCodec? = null
    private var setup: Setup? = null
    private var surface: Surface? = null
    private val inputs = ArrayDeque<Int>()
    private val frames = ArrayDeque<Frame>()
    private var hungry = true
    private var shown = false
    private var failures = 0

    /** Troca o lugar onde a imagem aparece. Entre a tela cheia e a janela, o vídeo nem para. */
    fun show(to: Surface?) = handler.post {
        if (to === surface) return@post
        surface = to
        shown = false
        val c = codec
        if (to == null) close()
        else if (c != null && runCatching { c.setOutputSurface(to) }.isSuccess) needKey()
        else { close(); open(); needKey() }
    }.let { }

    /** Espera o que foi pedido até aqui: depois de sumir, um lugar da tela não pode mais receber quadros. */
    fun settle() { val done = CountDownLatch(1); handler.post { done.countDown() }; done.await(400, TimeUnit.MILLISECONDS) }

    fun setup(width: Int, height: Int, headers: ByteBuffer) {
        // Uma cópia inteira: o MediaFormat lê a memória desde o começo e ignora o deslocamento de um pedaço recortado.
        val own = ByteBuffer.allocateDirect(headers.remaining()).apply { put(headers); flip() }
        handler.post { setup = Setup(width, height, own); close(); open() }
    }

    fun frame(key: Boolean, timeUs: Long, data: ByteBuffer) = handler.post {
        if (codec == null || (hungry && !key)) return@post
        if (key) { hungry = false; frames.clear() }
        else if (frames.size >= MAX_WAITING) { frames.clear(); hungry = true; needKey(); return@post }
        frames.addLast(Frame(key, timeUs, data))
        feed()
    }.let { }

    fun stop() = handler.post { setup = null; close() }.let { }

    private fun feed() {
        val c = codec ?: return
        while (inputs.isNotEmpty() && frames.isNotEmpty()) {
            val index = inputs.removeFirst(); val f = frames.removeFirst()
            runCatching {
                val into = c.getInputBuffer(index) ?: return
                val size = f.data.remaining()
                into.clear(); into.put(f.data)
                c.queueInputBuffer(index, 0, size, f.timeUs, if (f.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            }.onFailure { trouble(it) }
        }
    }

    private fun open() {
        val s = setup ?: return
        val to = surface?.takeIf { it.isValid } ?: return
        hungry = true
        for (fast in listOf(true, false)) {
            val c = runCatching { MediaCodec.createDecoderByType(MIME) }.getOrNull() ?: break
            try {
                c.setCallback(callback, handler)
                c.configure(MediaFormat.createVideoFormat(MIME, s.width, s.height).apply {
                    setByteBuffer("csd-0", s.headers.duplicate())
                    if (fast) {
                        setInteger(MediaFormat.KEY_PRIORITY, 0)
                        setInteger(MediaFormat.KEY_OPERATING_RATE, 60)
                        if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                    }
                }, to, null, 0)
                c.start()
                codec = c
                Log.i(TAG, "FG Cine: ${c.name}${if (fast) ", sem espera" else ""}")
                return
            } catch (e: Exception) {
                Log.w(TAG, "decodificador ${c.name} (rápido: $fast)", e)
                runCatching { c.release() }
            }
        }
        onStuck()
    }

    private fun close() {
        inputs.clear(); frames.clear(); shown = false; hungry = true
        codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
        codec = null
    }

    private fun trouble(e: Throwable) {
        Log.w(TAG, "decodificador", e)
        close()
        if (++failures > 4) return onStuck()
        handler.postDelayed({ if (codec == null) { open(); needKey() } }, 250)
    }

    private val callback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, index: Int) { if (c === codec || codec == null) { inputs.addLast(index); feed() } }
        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            runCatching { c.releaseOutputBuffer(index, true) }
            if (!shown) { shown = true; failures = 0; Log.i(TAG, "FG Cine: imagem na tela"); onPicture() }
        }
        override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) = Unit
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { if (c === codec) trouble(e) }
    }

    companion object {
        private const val TAG = "FG"
        private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val MAX_WAITING = 5

        /** Esta TV decodifica um vídeo em pé de 1080 por 1920? As que não, recebem a imagem com 1080 linhas. */
        val takesTall: Boolean by lazy {
            runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder && MIME in it.supportedTypes }.any { it.getCapabilitiesForType(MIME).videoCapabilities?.areSizeAndRateSupported(1_080, 1_920, 30.0) == true } }.getOrDefault(false)
        }
    }
}

/**
 * O som do microfone do celular, para quem está de fone na TV. Pela caixa da TV ele voltaria ao microfone e viraria apito, por
 * isso só sai num fone. Se mesmo assim um apito começar, o som para sozinho.
 * @param onStop parou por conta própria: verdadeiro se foi por microfonia, falso se o fone saiu.
 */
class CineSound(private val app: Context, private val onStop: (howl: Boolean) -> Unit) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val howl = Howl()
    private var track: AudioTrack? = null
    private var written = 0L
    private var forced = false

    /** O fone ligado na TV, se o sistema enxerga algum. */
    fun ears(): AudioDeviceInfo? = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in EARS && !isSpeaker(it) } }.getOrNull()

    /** Uma caixa Bluetooth chega ao sistema com o mesmo tipo de um fone. A classe do aparelho separa os dois. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun isSpeaker(d: AudioDeviceInfo): Boolean {
        if (d.type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || Build.VERSION.SDK_INT < 28) return false
        val kind = runCatching { app.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.firstOrNull { it.address == d.address || it.name == d.productName }?.bluetoothClass?.deviceClass }.getOrNull()
        return kind == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER || kind == BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO || kind == BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO
    }

    /** @param sure a pessoa garantiu que está de fone: há TVs que não contam ao sistema o que está na saída de fone. */
    @Synchronized
    fun start(sure: Boolean): Boolean {
        val out = ears()
        if (out == null && !sure) return false
        stop()
        forced = out == null
        val format = AudioFormat.Builder().setSampleRate(Parcel.SOUND_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val size = AudioTrack.getMinBufferSize(Parcel.SOUND_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(8_192)
        val t = runCatching {
            AudioTrack.Builder().setAudioFormat(format).setBufferSizeInBytes(size * 2).setTransferMode(AudioTrack.MODE_STREAM)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .apply { if (Build.VERSION.SDK_INT >= 26) setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY) }.build()
        }.getOrNull() ?: return false
        if (out != null) t.preferredDevice = out
        written = 0; howl.forget()
        t.play()
        track = t
        audio.registerAudioDeviceCallback(watch, null)
        return true
    }

    @Synchronized
    fun stop() {
        track?.let { runCatching { it.pause() }; runCatching { it.release() } }
        track = null
        runCatching { audio.unregisterAudioDeviceCallback(watch) }
    }

    @Synchronized
    fun play(pcm: ByteBuffer) {
        val t = track ?: return
        val bytes = pcm.remaining()
        val samples = ShortArray(bytes / 2).also { pcm.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        if (howl.hears(samples)) { stop(); onStop(true); return }
        // Os relógios do celular e da TV nunca andam iguais: quando a diferença passa de um quarto de segundo, recomeça em dia.
        val ahead = written / 4 - (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL)
        if (ahead > Parcel.SOUND_RATE / 4) { t.pause(); t.flush(); t.play(); written = 0 }
        written += t.write(samples, 0, samples.size, AudioTrack.WRITE_NON_BLOCKING).coerceAtLeast(0) * 2L
    }

    private val watch = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { if (!forced && track != null && ears() == null) { stop(); onStop(false) } }
    }

    private companion object {
        val EARS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)
    }
}
