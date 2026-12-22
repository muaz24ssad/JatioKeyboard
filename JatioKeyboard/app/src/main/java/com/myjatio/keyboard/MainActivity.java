package com.myjatio.keyboard;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Setup screen: enable the keyboard, pick it, and test typing. */
public class MainActivity extends Activity {

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView settingsRow(String label, final String screen) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(17);
        t.setPadding(dp(4), dp(14), dp(4), dp(14));
        t.setOnClickListener(v -> startActivity(
                new Intent(this, SettingsActivity.class).putExtra("screen", screen)));
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView info = new TextView(this);
        info.setTextSize(16);
        info.setText("জাতীয় কীবোর্ড চালু করতে:\n\n"
                + "১. নিচের প্রথম বাটন চেপে তালিকায় \"জাতীয় কীবোর্ড\" চালু করুন।\n"
                + "২. দ্বিতীয় বাটন চেপে এই কীবোর্ড বেছে নিন।\n"
                + "৩. নিচের ঘরে ট্যাপ করে টাইপ করে দেখুন।");
        root.addView(info);

        Button enable = new Button(this);
        enable.setText("১. কীবোর্ড চালু করুন");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        root.addView(enable);

        Button pick = new Button(this);
        pick.setText("২. কীবোর্ড বেছে নিন");
        pick.setOnClickListener(v -> {
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        root.addView(pick);

        EditText test = new EditText(this);
        test.setHint("এখানে টাইপ করে পরীক্ষা করুন");
        root.addView(test, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("Jatio Keyboard Settings");
        title.setTextSize(20);
        title.setPadding(0, dp(24), 0, dp(8));
        root.addView(title);
        root.addView(settingsRow("Preferences", "preferences"));
        root.addView(settingsRow("Appearance & Layouts", "appearance"));
        root.addView(settingsRow("Advanced", "advanced"));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }
}
