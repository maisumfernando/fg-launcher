package com.fglauncher.app;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Faz o papel de um aplicativo de vídeos como os das TVs: a interface é desenhada numa superfície própria do tamanho da tela, por cima do vídeo; a
 * lista toca sozinha a amostra do que está em foco; o nome do vídeo chega atrasado; e, no começo, ele diz que está esperando a internet. OK abre o
 * próximo vídeo, Voltar sai dele para a lista, e Voltar na lista fecha o aplicativo. Tudo fica anotado no registro.
 */
public class OutroTube extends Activity {
    private final Handler clock = new Handler(Looper.getMainLooper());
    private MediaSession session; private MediaPlayer player; private SurfaceView screen, page; private boolean ready, watching; private int count, turn;
    private void say(String s) { Log.i("TUBE", s); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); count = getIntent().getIntExtra("comeca", 0);
        session = new MediaSession(this, "tube"); session.setActive(true);
        FrameLayout root = new FrameLayout(this); screen = new SurfaceView(this); page = new SurfaceView(this); page.setZOrderMediaOverlay(true); page.getHolder().setFormat(PixelFormat.RGBA_8888);
        root.addView(screen); root.addView(page); setContentView(root);
        screen.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder h) { ready = true; }
            @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int t) { }
            @Override public void surfaceDestroyed(SurfaceHolder h) { ready = false; stop(); }
        });
        clock.post(painter); say("lista"); list();
    }

    /** A interface se redesenha sem parar, como a do YouTube: na lista, opaca; no vídeo, transparente. */
    private final Runnable painter = new Runnable() { int n; final Paint paint = new Paint(); @Override public void run() {
        Canvas c = page.getHolder().getSurface().isValid() ? page.getHolder().lockHardwareCanvas() : null;
        if (c != null) {
            n++; c.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            if (!watching) { c.drawColor(0xFF181818); for (int i = 0; i < 12; i++) { paint.setColor(Color.HSVToColor(new float[] {i * 30, .5f, .6f})); float x = 60 + i % 4 * 460, y = 90 + i / 4 * 330; c.drawRect(x, y, x + 420, y + 236, paint); } paint.setColor(Color.WHITE); c.drawRect(60 + n % 420, 330, 80 + n % 420, 336, paint); }
            page.getHolder().unlockCanvasAndPost(c);
        }
        clock.postDelayed(this, watching ? 500 : 33);
    } };

    private void tell(int how, String title) {
        if (title != null) session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build());
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE).setState(how, player == null ? 0 : player.getCurrentPosition(), 1f).build());
    }
    private void stop() { if (player != null) { player.release(); player = null; } }
    private boolean open(String file) {
        stop(); if (!ready) return false;
        try { player = new MediaPlayer(); player.setDataSource(getFilesDir() + "/" + file); player.setDisplay(screen.getHolder()); player.setLooping(true); player.prepare(); player.start(); return true; } catch (Exception e) { say("sem vídeo: " + e); stop(); return false; }
    }

    /** Na lista: a amostra do item em foco começa sozinha, um pouco depois, na tela inteira e atrás da interface. */
    private void list() {
        watching = false; stop(); final int now = ++turn;
        clock.postDelayed(() -> { if (now != turn) return; if (!open("tube-b.mp4")) { list(); return; } tell(PlaybackState.STATE_PLAYING, "Amostra " + now); say("amostra " + now); }, 1_500);
    }
    private void watch() {
        watching = true; final int now = ++turn; final String file = count % 2 == 0 ? "tube-a.mp4" : "tube-b.mp4", title = "Vídeo " + ++count; say("abre " + title + " " + file);
        stop(); tell(PlaybackState.STATE_BUFFERING, null);
        clock.postDelayed(() -> { if (now == turn) { open(file); tell(PlaybackState.STATE_PLAYING, null); say("toca"); } }, 500);
        clock.postDelayed(() -> { if (now == turn) tell(PlaybackState.STATE_BUFFERING, null); }, 1_300);
        clock.postDelayed(() -> { if (now == turn) { tell(PlaybackState.STATE_PLAYING, title); say("nome " + title); } }, 1_800);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return true;
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) { if (watching) { say("volta para a lista"); tell(PlaybackState.STATE_PAUSED, null); list(); } else { say("fecha"); finish(); } }
        else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { if (!watching) watch(); else if (player != null) { boolean on = player.isPlaying(); if (on) player.pause(); else player.start(); tell(on ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_PLAYING, null); say(on ? "pausa" : "continua"); } }
        else if (!watching) { say("anda"); list(); }
        return true;
    }
    @Override protected void onDestroy() { super.onDestroy(); clock.removeCallbacksAndMessages(null); turn++; stop(); session.release(); say("acabou"); }
}
