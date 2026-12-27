package com.fglauncher.app.fabricante;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Uma tela de ajustes como as da TCL: existe, aceita ser chamada pelo nome por qualquer aplicativo e se fecha na hora se a ação do pedido não for a
 * dela. É um painel de lado, por cima do que estava aberto, que continua à vista. No modo teimoso, recusa até a ação certa.
 */
abstract class Tela extends Activity {
    abstract String action();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String asked = getIntent().getAction(), me = getClass().getSimpleName();
        if (getSharedPreferences("fabricante", Context.MODE_PRIVATE).getBoolean("teimoso", false) || !String.valueOf(action()).equals(String.valueOf(asked))) { Log.i("FABRICANTE", me + " recusou " + asked); finish(); return; }
        Log.i("FABRICANTE", me + " abriu " + asked);
        TextView t = new TextView(this); t.setText("Ajustes do fabricante: " + me); t.setTextSize(22); t.setTextColor(Color.WHITE); t.setBackgroundColor(Color.rgb(20, 40, 90)); t.setGravity(Gravity.CENTER); t.setFocusable(true);
        FrameLayout f = new FrameLayout(this); f.addView(t, new FrameLayout.LayoutParams(getResources().getDisplayMetrics().widthPixels / 3, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)); setContentView(f); t.requestFocus();
    }
}
