package com.fglauncher.app;

import android.app.Activity;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;

/**
 * Faz o papel de um console na entrada HDMI: só imagem, sem nada que o assistente possa ler, e o Voltar sai dela. Anota no registro tudo o que
 * acontece com ele, para o teste saber se alguém o interrompeu.
 */
public class OutroJogo extends Activity {
    private final Handler clock = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private void say(String s) { Log.i("JOGO", s); }

    /** Liga ou desliga as telas de ajustes de mentira: 0 sem elas, 1 com elas, 2 com elas e nenhuma abrindo. */
    private void factory(int how) {
        getSharedPreferences("fabricante", MODE_PRIVATE).edit().putBoolean("teimoso", how == 2).commit();
        for (String n : new String[] {"PictureActivity", "SoundActivity", "SoundEffectActivity"}) getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(this, "com.fglauncher.app.fabricante." + n), how > 0 ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
        say("fabricante " + how);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent().hasExtra("fabricante")) { factory(getIntent().getIntExtra("fabricante", 0)); finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SurfaceView view = new SurfaceView(this);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setContentView(view);
        view.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder h) {
                say("imagem");
                try { player = new MediaPlayer(); player.setDataSource(getFilesDir() + "/jogo.mp4"); player.setDisplay(h); player.setLooping(true); player.prepare(); player.start(); } catch (Exception e) { say("sem vídeo: " + e); }
            }
            @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int t) { }
            @Override public void surfaceDestroyed(SurfaceHolder h) { say("sem imagem"); if (player != null) { player.release(); player = null; } }
        });
        say("abriu");
        clock.postDelayed(new Runnable() { @Override public void run() { try { say("em " + (player == null ? -1 : player.getCurrentPosition()) + (player != null && player.isPlaying() ? " tocando" : " parado")); } catch (Exception e) { say("em -1 parado"); } clock.postDelayed(this, 500); } }, 500);
    }
    @Override public void onWindowFocusChanged(boolean on) { say(on ? "foco" : "sem foco"); }
    @Override protected void onResume() { super.onResume(); say("frente"); }
    @Override protected void onPause() { super.onPause(); say("pausou"); }
    @Override protected void onStop() { super.onStop(); say("parou"); }
    @Override protected void onDestroy() { super.onDestroy(); clock.removeCallbacksAndMessages(null); say("acabou"); }
    @Override public void onBackPressed() { say("saiu"); finish(); }
}
