package com.fglauncher.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Um aplicativo qualquer com um campo de texto: o comum do Android ou, com "pagina", o de uma página da internet. */
public class OutroCampo extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(80, 80, 80, 80);
        page.setBackgroundColor(0xFF10202B);
        if (getIntent().getBooleanExtra("pagina", false)) {
            WebView web = new WebView(this);
            web.getSettings().setJavaScriptEnabled(true);
            page.addView(web, new LinearLayout.LayoutParams(-1, -1));
            web.loadData("<body style='background:%2310202B;color:white;font:40px sans-serif'><input id=q placeholder='Buscar filmes' style='font-size:40px;width:90%25' oninput='r.textContent=\"digitado:\"+this.value'><p id=r>-</p><script>setTimeout(()=>q.focus(),600)</script>", "text/html", "utf-8");
            web.requestFocus();
        } else {
            EditText field = new EditText(this);
            field.setHint("Buscar filmes");
            field.setTextColor(Color.WHITE);
            field.setHintTextColor(Color.GRAY);
            field.setTextSize(30);
            field.setSingleLine(true);
            page.addView(field);
            field.requestFocus();
            String text = getIntent().getStringExtra("copiar");
            if (text != null) {
                // Como o botão "Copiar" de qualquer aplicativo de celular.
                Button copy = new Button(this);
                copy.setText("Copiar");
                copy.setOnClickListener(v -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("texto", text)));
                page.addView(copy);
            }
        }
        setContentView(page);
    }
}
