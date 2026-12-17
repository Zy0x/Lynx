package com.noir.lynx.tiktokfix;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Lightweight status screen opened from LSPosed Manager settings icon.
 */
public final class ModuleStatusActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B0D10"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(28), pad, pad);

        TextView title = new TextView(this);
        title.setText("Lynx TikTok GC Guard");
        title.setTextColor(Color.parseColor("#00FFAA"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);

        TextView body = new TextView(this);
        body.setPadding(0, dp(14), 0, 0);
        body.setTextColor(Color.parseColor("#E6EAF0"));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setLineSpacing(0f, 1.35f);
        body.setText(
                "Modul LSPosed khusus untuk memperbaiki bug freeze & OutOfMemoryError TikTok "
                        + "pada Android 15 ART.\n\n"
                        + "Target Scope Disarankan:\n"
                        + "• com.zhiliaoapp.musically\n"
                        + "• com.ss.android.ttmd.video\n"
                        + "• com.ss.android.ugc.trill\n\n"
                        + "Patch Aktif di Runtime:\n"
                        + "1. Memaksa JatoXL.sDisableGcBlocker = true & mematikan ART/Dalvik GcBlocker pada JatoXLConfig.\n"
                        + "2. Menetralkan seluruh native & Java hook pada GcBlocker / DvmGcBlocker (libjato.so) agar HeapTaskDaemon tidak diblokir dan tidak memicu overflow ukuran heap negatif.\n"
                        + "3. Menahan manipulasi prioritas thread GC dari GCThreadOpt & trigger GC-block pada HeapLargeObjectExclusion.\n\n"
                        + "Cara Pakai:\n"
                        + "Aktifkan modul ini di LSPosed Manager, centang TikTok pada Scope, lalu Force Stop / buka ulang TikTok."
        );

        root.addView(title);
        root.addView(body);
        scroll.addView(root);
        setContentView(scroll);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
