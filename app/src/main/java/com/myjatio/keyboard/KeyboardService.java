package com.myjatio.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

public class KeyboardService extends InputMethodService {

    private enum Mode { BANGLA, ENGLISH, SYMBOLS }

    private static final int BG = 0xFF1B1B1B;
    private static final int KEY = 0xFF4A4A4A;
    private static final int FUNC = 0xFF2F2F2F;
    private static final int PRESSED = 0xFF7A7A7A;
    private static final int ACCENT = 0xFF3D6FD8;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // ---- Jatio (national) Bangla layout, taken from the Ridmik screenshots ----
    private static final String[] BN_NUM = {"১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০"};
    private static final String[] EN_NUM = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};

    private static final String[][] BN = {
        {"ঙ", "য", "ড", "প", "ট", "চ", "জ", "হ", "গ", "\u09DC"},
        {"\u09C3", "\u09C1", "\u09BF", "ব", "\u09CD", "\u09BE", "ক", "ত", "দ"},
        {"\u0981", "\u09CB", "\u09C7", "র", "ন", "স", "ম"}
    };

    private static final String[][] BN_SHIFT = {
        {"\u0982", "\u09DF", "ঢ", "ফ", "ঠ", "ছ", "ঝ", "ঞ", "ঘ", "\u09DD"},
        {"\u098B", "\u09C2", "\u09C0", "ভ", "\u09B0\u09CD", "অ", "খ", "থ", "ধ"},
        {"\u0983", "\u09CC", "\u09C8", "\u09CD\u09B0", "ণ", "ষ", "শ"}
    };

    private static final String[] EN_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};

    private Mode mode = Mode.BANGLA;
    private Mode lastLang = Mode.BANGLA;
    private boolean shift = false;
    private boolean showClip = false;

    private FrameLayout container;
    private ClipboardManager cm;
    private ClipboardManager.OnPrimaryClipChangedListener clipListener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable repeatDelete = new Runnable() {
        @Override
        public void run() {
            deleteOne();
            handler.postDelayed(this, 60);
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onCreate() {
        super.onCreate();
        cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipListener = () -> {
            try {
                ClipData d = cm.getPrimaryClip();
                if (d != null && d.getItemCount() > 0) {
                    CharSequence t = d.getItemAt(0).coerceToText(KeyboardService.this);
                    if (t != null && t.toString().trim().length() > 0) {
                        ClipStore.addRecent(KeyboardService.this, t.toString());
                        if (showClip && container != null) render();
                    }
                }
            } catch (Exception ignored) {
            }
        };
        cm.addPrimaryClipChangedListener(clipListener);
    }

    @Override
    public void onDestroy() {
        if (cm != null && clipListener != null) cm.removePrimaryClipChangedListener(clipListener);
        super.onDestroy();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        container = new FrameLayout(this);
        container.setBackgroundColor(BG);
        render();
        return container;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        shift = false;
        showClip = false;
        if (container != null) render();
    }

    private void render() {
        container.removeAllViews();
        container.addView(showClip ? buildClipPanel() : buildKeys());
    }

    // ------------------------------------------------------------------ helpers

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable round(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(6));
        return g;
    }

    private StateListDrawable bg(int normal, int pressed) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressed));
        s.addState(new int[]{}, round(normal));
        return s;
    }

    /** Vowel signs need a base circle so they are visible on the key. */
    private String shown(String s) {
        int c = s.codePointAt(0);
        if ((c >= 0x09BC && c <= 0x09CD) || c == 0x0981) return "\u25CC" + s;
        return s;
    }

    private Button baseKey(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(bg(color, PRESSED));
        b.setStateListAnimator(null);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(52)));
        return r;
    }

    private void addKey(LinearLayout row, View v, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, MATCH, weight);
        p.setMargins(dp(2), dp(2), dp(2), dp(2));
        row.addView(v, p);
    }

    private void spacer(LinearLayout row, float weight) {
        addKey(row, new View(this), weight);
    }

    private Button charKey(final String s, String label) {
        Button b = baseKey(label, KEY);
        b.setOnClickListener(v -> typeText(s));
        return b;
    }

    private Button funcKey(String label, final Runnable action) {
        Button b = baseKey(label, FUNC);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    // ------------------------------------------------------------------ typing actions

    private void typeText(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(s, 1);
        if (shift) {
            shift = false;
            render();
        }
    }

    private void deleteOne() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else ic.deleteSurroundingText(1, 0);
    }

    private void pressEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei == null ? 0 : (ei.imeOptions & EditorInfo.IME_MASK_ACTION);
        boolean noEnterAction = ei != null
                && (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE
                && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    private Button backspaceKey() {
        final Button b = baseKey("⌫", FUNC);
        b.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    deleteOne();
                    handler.postDelayed(repeatDelete, 400);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    handler.removeCallbacks(repeatDelete);
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    private Button shiftKey() {
        Button b = baseKey("⇧", shift ? ACCENT : FUNC);
        b.setOnClickListener(v -> {
            shift = !shift;
            render();
        });
        return b;
    }

    private Button enterKey() {
        Button b = baseKey("↵", ACCENT);
        b.setOnClickListener(v -> pressEnter());
        return b;
    }

    private Button clipKey() {
        return funcKey("📋", () -> {
            showClip = true;
            render();
        });
    }

    private Button langKey() {
        return funcKey("🌐", () -> {
            mode = (mode == Mode.BANGLA) ? Mode.ENGLISH : Mode.BANGLA;
            lastLang = mode;
            shift = false;
            render();
        });
    }

    private Button spaceKey(String label) {
        Button b = baseKey(label, KEY);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setOnClickListener(v -> typeText(" "));
        return b;
    }

    // ------------------------------------------------------------------ keyboard screens

    private LinearLayout numberRow(boolean bangla) {
        LinearLayout r = row();
        String[] nums = bangla ? BN_NUM : EN_NUM;
        for (String n : nums) addKey(r, charKey(n, n), 1f);
        return r;
    }

    private View buildKeys() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(3), dp(4), dp(3), dp(4));

        if (mode == Mode.BANGLA) {
            String[][] rows = shift ? BN_SHIFT : BN;
            root.addView(numberRow(true));

            LinearLayout r1 = row();
            for (String s : rows[0]) addKey(r1, charKey(s, shown(s)), 1f);
            root.addView(r1);

            LinearLayout r2 = row();
            spacer(r2, 0.5f);
            for (String s : rows[1]) addKey(r2, charKey(s, shown(s)), 1f);
            spacer(r2, 0.5f);
            root.addView(r2);

            LinearLayout r3 = row();
            addKey(r3, shiftKey(), 1.4f);
            for (String s : rows[2]) addKey(r3, charKey(s, shown(s)), 1f);
            addKey(r3, backspaceKey(), 1.4f);
            root.addView(r3);

            LinearLayout r4 = row();
            addKey(r4, funcKey("?১২৩", () -> {
                lastLang = Mode.BANGLA;
                mode = Mode.SYMBOLS;
                shift = false;
                render();
            }), 1.3f);
            addKey(r4, langKey(), 1f);
            addKey(r4, charKey("/", "/"), 1f);
            addKey(r4, spaceKey("জাতীয়"), 4f);
            addKey(r4, charKey("\u0964", "\u0964"), 1f);
            addKey(r4, clipKey(), 1f);
            addKey(r4, enterKey(), 1.3f);
            root.addView(r4);

        } else if (mode == Mode.ENGLISH) {
            root.addView(numberRow(false));

            LinearLayout r1 = row();
            for (char c : EN_ROWS[0].toCharArray()) addKey(r1, letter(c), 1f);
            root.addView(r1);

            LinearLayout r2 = row();
            spacer(r2, 0.5f);
            for (char c : EN_ROWS[1].toCharArray()) addKey(r2, letter(c), 1f);
            spacer(r2, 0.5f);
            root.addView(r2);

            LinearLayout r3 = row();
            addKey(r3, shiftKey(), 1.4f);
            for (char c : EN_ROWS[2].toCharArray()) addKey(r3, letter(c), 1f);
            addKey(r3, backspaceKey(), 1.4f);
            root.addView(r3);

            LinearLayout r4 = row();
            addKey(r4, funcKey("?123", () -> {
                lastLang = Mode.ENGLISH;
                mode = Mode.SYMBOLS;
                shift = false;
                render();
            }), 1.3f);
            addKey(r4, langKey(), 1f);
            addKey(r4, charKey(",", ","), 1f);
            addKey(r4, spaceKey("English"), 4f);
            addKey(r4, charKey(".", "."), 1f);
            addKey(r4, clipKey(), 1f);
            addKey(r4, enterKey(), 1.3f);
            root.addView(r4);

        } else {
            root.addView(numberRow(lastLang == Mode.BANGLA));

            LinearLayout r1 = row();
            spacer(r1, 0.5f);
            addKey(r1, charKey("\t", "⇥"), 1f);
            for (String s : new String[]{"~", "\\", "<", ">", "_", "=", "[", "]"}) {
                addKey(r1, charKey(s, s), 1f);
            }
            spacer(r1, 0.5f);
            root.addView(r1);

            LinearLayout r2 = row();
            for (String s : new String[]{"@", "#", "\u09F3", "%", "&", "*", "-", "+", "(", ")"}) {
                addKey(r2, charKey(s, s), 1f);
            }
            root.addView(r2);

            LinearLayout r3 = row();
            addKey(r3, charKey("|", "|"), 1f);
            for (String s : new String[]{"!", "\"", "'", ":", ";", "/", "?"}) {
                addKey(r3, charKey(s, s), 1f);
            }
            addKey(r3, backspaceKey(), 1.4f);
            root.addView(r3);

            LinearLayout r4 = row();
            addKey(r4, funcKey(lastLang == Mode.BANGLA ? "অকখ" : "ABC", () -> {
                mode = lastLang;
                render();
            }), 1.5f);
            addKey(r4, charKey(",", ","), 1f);
            addKey(r4, spaceKey(lastLang == Mode.BANGLA ? "জাতীয়" : "English"), 4f);
            addKey(r4, charKey(".", "."), 1f);
            addKey(r4, clipKey(), 1f);
            addKey(r4, enterKey(), 1.5f);
            root.addView(r4);
        }
        return root;
    }

    private Button letter(char c) {
        String s = shift ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
        return charKey(s, s);
    }

    // ------------------------------------------------------------------ clipboard panel

    private View buildClipPanel() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(3), dp(4), dp(3), dp(4));

        LinearLayout header = row();
        addKey(header, funcKey("⌨", () -> {
            showClip = false;
            render();
        }), 1.2f);
        TextView title = new TextView(this);
        title.setText("ক্লিপবোর্ড");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setGravity(Gravity.CENTER);
        addKey(header, title, 4f);
        addKey(header, funcKey("＋", () -> openEditor(-1, "")), 1.2f);
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);

        list.addView(sectionLabel("📌 পিন করা (ক্রম বদলাবে না, এডিট করা যাবে)"));
        List<String> pins = ClipStore.getPins(this);
        if (pins.isEmpty()) list.addView(sectionLabel("এখনো কিছু পিন করা নেই"));
        for (int i = 0; i < pins.size(); i++) {
            final int idx = i;
            final String t = pins.get(i);
            list.addView(itemRow(t, () -> typeText(t),
                    "✎", () -> openEditor(idx, t),
                    "✕", () -> {
                        ClipStore.removePin(this, idx);
                        render();
                    }));
        }

        list.addView(sectionLabel("🕘 সাম্প্রতিক কপি"));
        List<String> recent = ClipStore.getRecent(this);
        if (recent.isEmpty()) list.addView(sectionLabel("কপি করলে এখানে জমা হবে"));
        for (final String t : recent) {
            list.addView(itemRow(t, () -> typeText(t),
                    "📌", () -> {
                        ClipStore.addPin(this, t);
                        render();
                    },
                    "✕", () -> {
                        ClipStore.removeRecent(this, t);
                        render();
                    }));
        }
        if (!recent.isEmpty()) {
            TextView clear = sectionLabel("সাম্প্রতিক সব মুছুন");
            clear.setTextColor(0xFF8AB4FF);
            clear.setOnClickListener(v -> {
                ClipStore.clearRecent(this);
                render();
            });
            list.addView(clear);
        }

        root.addView(sv, new LinearLayout.LayoutParams(MATCH, dp(224)));
        return root;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFBBBBBB);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(dp(8), dp(8), dp(8), dp(4));
        return t;
    }

    private View itemRow(String text, final Runnable onTap,
                         String label1, final Runnable action1,
                         String label2, final Runnable action2) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(round(KEY));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MATCH, WRAP);
        rp.setMargins(dp(2), dp(2), dp(2), dp(2));
        r.setLayoutParams(rp);

        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(10), dp(8), dp(6), dp(8));
        t.setOnClickListener(v -> onTap.run());
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));

        r.addView(smallBtn(label1, action1));
        r.addView(smallBtn(label2, action2));
        return r;
    }

    private TextView smallBtn(String label, final Runnable action) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void openEditor(int index, String text) {
        Intent i = new Intent(this, EditPinActivity.class);
        i.putExtra("index", index);
        i.putExtra("text", text);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }
}
