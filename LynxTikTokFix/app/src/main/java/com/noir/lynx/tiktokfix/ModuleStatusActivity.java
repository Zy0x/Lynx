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
        title.setText(R.string.status_title);
        title.setTextColor(Color.parseColor("#00FFAA"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);

        TextView body = new TextView(this);
        body.setPadding(0, dp(14), 0, 0);
        body.setTextColor(Color.parseColor("#E6EAF0"));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setLineSpacing(0f, 1.35f);
        body.setText(R.string.status_body);

        root.addView(title);
        root.addView(body);
        scroll.addView(root);
        setContentView(scroll);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
