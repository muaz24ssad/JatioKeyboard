package com.myjatio.keyboard;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small window to add or edit a pinned text. Saving keeps the pin in its own position. */
public class EditPinActivity extends Activity {

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final int index = getIntent().getIntExtra("index", -1);
        String text = getIntent().getStringExtra("text");
        if (text == null) text = "";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText(index < 0 ? "নতুন পিন যোগ করুন" : "পিন করা লেখা এডিট করুন");
        title.setTextSize(18);
        root.addView(title);

        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(4);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setText(text);
        et.setSelection(et.getText().length());
        root.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);

        Button cancel = new Button(this);
        cancel.setText("বাতিল");
        cancel.setOnClickListener(v -> finish());
        btns.addView(cancel);

        Button save = new Button(this);
        save.setText("সেভ");
        save.setOnClickListener(v -> {
            String t = et.getText().toString();
            if (t.trim().length() > 0) {
                if (index < 0) ClipStore.addPin(this, t);
                else ClipStore.setPin(this, index, t);
            }
            finish();
        });
        btns.addView(save);

        root.addView(btns);
        setContentView(root);
    }
}
