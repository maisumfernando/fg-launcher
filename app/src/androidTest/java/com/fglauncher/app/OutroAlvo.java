package com.fglauncher.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Um aplicativo com alvos feitos de vários jeitos, como os das TVs: alguns só respondem ao controle, outros só ao dedo. */
public class OutroAlvo extends Activity {
    private TextView says;

    private void open(String what) { says.setText("abriu:" + what); }

    private View card(String name, int tone) {
        TextView v = new TextView(this);
        v.setText(name);
        v.setContentDescription(name);
        v.setTextColor(Color.WHITE);
        v.setTextSize(22);
        v.setPadding(24, 24, 24, 24);
        v.setBackgroundColor(tone);
        v.setOnFocusChangeListener((w, on) -> w.setAlpha(on ? 1f : 0.7f));
        return v;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(90, 90, 90, 90);
        page.setBackgroundColor(0xFF10202B);
        says = new TextView(this);
        says.setText("nada ainda");
        says.setTextColor(Color.WHITE);
        says.setTextSize(28);
        page.addView(says);
        if (getIntent().getBooleanExtra("pagina", false)) {
            WebView web = new WebView(this);
            web.getSettings().setJavaScriptEnabled(true);
            page.addView(web, new LinearLayout.LayoutParams(-1, -1));
            web.loadData("<body style='background:%2310202B;color:white;font:40px sans-serif'><p id=r>-</p><a href='javascript:void(0)' style='color:orange' onclick='r.textContent=\"clicou na página\"'>Link da página</a>", "text/html; charset=utf-8", "utf-8");
        } else {
            LinearLayout row = new LinearLayout(this);
            // O botão comum, que responde ao dedo e ao controle.
            Button plain = new Button(this);
            plain.setText("botao");
            plain.setContentDescription("botao");
            plain.setOnClickListener(v -> open("botao"));
            plain.setOnLongClickListener(v -> { open("segurou"); return true; });
            // O cartão das telas de TV: o primeiro toque só leva o foco até ele.
            View card = card("cartao", 0xFF7A4B3A);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setOnClickListener(v -> open("cartao"));
            // O que só entende a tecla OK do controle.
            View key = card("tecla", 0xFF4A5B8C);
            key.setFocusable(true);
            key.setOnKeyListener((v, code, e) -> { if (code != KeyEvent.KEYCODE_DPAD_CENTER) return false; if (e.getAction() == KeyEvent.ACTION_UP) open("tecla"); return true; });
            // O que diz aceitar clique e só entende a tecla.
            View liar = card("falso", 0xFF6B6A3A);
            liar.setFocusable(true);
            liar.setClickable(true);
            liar.setOnKeyListener((v, code, e) -> { if (code != KeyEvent.KEYCODE_DPAD_CENTER) return false; if (e.getAction() == KeyEvent.ACTION_UP) open("falso"); return true; });
            // O que só entende o dedo, como um jogo.
            View drawn = card("desenho", 0xFF7A3A58);
            drawn.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_UP) open("desenho"); return true; });
            for (View v : new View[]{plain, card, key, liar, drawn}) {
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, 260, 1);
                at.setMargins(0, 60, 40, 0);
                row.addView(v, at);
            }
            page.addView(row);
        }
        setContentView(page);
    }
}
