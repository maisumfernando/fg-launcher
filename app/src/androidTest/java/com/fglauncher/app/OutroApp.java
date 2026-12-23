package com.fglauncher.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Um aplicativo de vídeo de mentira, para conferir o que o launcher mostra por cima dos outros. Em Java porque roda sem as bibliotecas do launcher. */
public class OutroApp extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.BOTTOM);
        page.setPadding((int) (48 * d), 0, (int) (48 * d), (int) (40 * d));
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, getIntent().getBooleanExtra("claro", false) ? new int[]{0xFFF4F1EA, 0xFFE9E4DA, 0xFFFFFFFF} : new int[]{0xFF1D3A4C, 0xFF10202B, 0xFF0A1219}));
        TextView title = new TextView(this);
        title.setText("Outro aplicativo");
        title.setTextSize(34);
        title.setTextColor(Color.WHITE);
        page.addView(title);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, (int) (20 * d), 0, 0);
        int[] tones = {0xFF2F6F73, 0xFF7A4B3A, 0xFF4A5B8C, 0xFF6B6A3A, 0xFF7A3A58};
        for (int i = 0; i < tones.length; i++) {
            View card = new View(this);
            final GradientDrawable face = new GradientDrawable();
            face.setColor(tones[i]);
            face.setCornerRadius(10 * d);
            card.setBackground(face);
            card.setFocusable(true);
            final int edge = (int) (3 * d);
            card.setOnFocusChangeListener((v, on) -> face.setStroke(on ? edge : 0, Color.WHITE));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, (int) (96 * d), 1);
            at.setMarginEnd((int) (14 * d));
            row.addView(card, at);
            if (i == 0) card.requestFocus();
        }
        page.addView(row);
        setContentView(page);
        // O papel do navegador: abre o arquivo que "baixou".
        String apk = getIntent().getStringExtra("instalar");
        if (apk != null && state == null) startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(apk), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }
}
