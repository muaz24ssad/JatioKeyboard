package com.myjatio.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.SystemClock;
import android.os.Vibrator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.PopupWindow;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class KeyboardService extends InputMethodService {

    private enum Mode { BANGLA, ENGLISH, SYMBOLS }

    private static final int BG = 0xFF000000;
    private static final int KEY = 0xFF555555;
    private static final int FUNC = 0xFF222222;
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
    private boolean showEmoji = false;
    private int emojiTab = 0;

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
                        if (flag("clip_recent", true)) ClipStore.addRecent(KeyboardService.this, t.toString());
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
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isInputViewShown()) {
            if (flag("volume_cursor", true) && (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                    || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
                moveCursor(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? -1 : 1);
                return true;
            }
            if (flag("emoji_alt", false) && container != null && (keyCode == KeyEvent.KEYCODE_ALT_LEFT
                    || keyCode == KeyEvent.KEYCODE_ALT_RIGHT)) {
                showClip = false;
                showEmoji = !showEmoji;
                render();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isInputViewShown() && flag("volume_cursor", true) && (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        hidePreviewNow();
        super.onFinishInputView(finishingInput);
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
        showEmoji = false;
        InputConnection startIc = getCurrentInputConnection();
        if (startIc != null) shift = wantAutoShift(startIc);
        if (container != null) render();
    }

    private void render() {
        hidePreviewNow();
        container.removeAllViews();
        container.addView(showClip ? buildClipPanel() : showEmoji ? buildEmojiPanel() : buildKeys());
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
        return s;
    }

    private PopupWindow preview;
    private TextView previewText;
    private final Runnable hidePreview = () -> {
        if (preview != null && preview.isShowing()) preview.dismiss();
    };

    /** Bubble above the pressed key, like Ridmik. Off when "Popup on keypress" is off. */
    private void showPreview(View key, String text) {
        if (!flag("popup", true) || text == null || text.trim().isEmpty()) return;
        handler.removeCallbacks(hidePreview);
        if (preview == null) {
            previewText = new TextView(this);
            previewText.setGravity(Gravity.CENTER);
            previewText.setTextColor(0xFFFFFFFF);
            previewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
            previewText.setBackground(round(0xFF3A3A3A));
            preview = new PopupWindow(previewText, dp(56), dp(66));
            preview.setTouchable(false);
            preview.setFocusable(false);
            preview.setClippingEnabled(false);
        }
        previewText.setText(text);
        int w = Math.max(key.getWidth() + dp(10), dp(52));
        int h = dp(66);
        int xoff = (key.getWidth() - w) / 2;
        int yoff = -(key.getHeight() + h + dp(2));
        preview.setWidth(w);
        preview.setHeight(h);
        if (preview.isShowing()) preview.update(key, xoff, yoff, w, h);
        else preview.showAsDropDown(key, xoff, yoff);
    }

    private void hidePreviewSoon() {
        handler.removeCallbacks(hidePreview);
        handler.postDelayed(hidePreview, 60);
    }

    private void hidePreviewNow() {
        handler.removeCallbacks(hidePreview);
        hidePreview.run();
    }

    private static boolean inside(View v, MotionEvent e) {
        return e.getX() >= 0 && e.getX() <= v.getWidth() && e.getY() >= 0 && e.getY() <= v.getHeight();
    }

    private SharedPreferences sp() {
        return getSharedPreferences("jatio_kb", MODE_PRIVATE);
    }

    private boolean flag(String key, boolean def) {
        return sp().getBoolean(key, def);
    }

    /** List preferences are stored as strings. */
    private int num(String key, int def) {
        try {
            return Integer.parseInt(sp().getString(key, String.valueOf(def)));
        } catch (RuntimeException e) {
            return def;
        }
    }

    private int keyHeight() {
        boolean land = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int pct = flag("resize", false) ? num(land ? "height_landscape" : "height_portrait", 100) : 100;
        return 58 * pct / 100;
    }

    private void buzz(View v) {
        if (flag("vibrate", false)) {
            int ms = num("vibe_ms", 0);
            if (ms <= 0) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            } else {
                Vibrator vb = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (vb != null) {
                    vb.vibrate(ms);
                }
            }
        }
        if (flag("sound", false)) {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD);
        }
    }

    /** A key with a small symbol in the top right corner. */
    private final class HintButton extends Button {
        String hint;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        HintButton() {
            super(KeyboardService.this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (hint == null || flag("hide_hints", false)) return;
            paint.setColor(0xFFDDDDDD);
            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setTextSize(dp(10));
            canvas.drawText(hint, getWidth() - dp(3), dp(13), paint);
        }
    }

    /** Tap types the key, long press (delay from settings) types the corner symbol. */
    private Button hintKey(final String s, final String hint) {
        HintButton b = (HintButton) baseKey(s, KEY);
        b.hint = hint;
        final boolean[] fired = new boolean[1];
        final Runnable longPress = () -> {
            fired[0] = true;
            typeText(hint);
            hidePreviewNow();
        };
        b.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    fired[0] = false;
                    buzz(v);
                    showPreview(v, s);
                    handler.postDelayed(longPress, num("long_press_ms", 300));
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(longPress);
                    v.setPressed(false);
                    hidePreviewSoon();
                    if (!fired[0] && inside(v, e)) typeText(s);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPress);
                    v.setPressed(false);
                    hidePreviewSoon();
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    private Button baseKey(String label, int color) {
        Button b = new HintButton();
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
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
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(keyHeight())));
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

    private Button charKey(final String s, final String label) {
        Button b = baseKey(label, KEY);
        b.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    buzz(v);
                    showPreview(v, label);
                    return true;
                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    hidePreviewSoon();
                    if (inside(v, e)) typeText(s);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    hidePreviewSoon();
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    private Button funcKey(String label, final Runnable action) {
        Button b = baseKey(label, FUNC);
        b.setOnClickListener(v -> {
            buzz(v);
            action.run();
        });
        return b;
    }

    // ------------------------------------------------------------------ typing actions

    private void typeText(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(s, 1);
        refreshShift(ic);
    }

    private boolean wantAutoShift(InputConnection ic) {
        if (mode != Mode.ENGLISH || !flag("auto_cap", true)) return false;
        EditorInfo ei = getCurrentInputEditorInfo();
        return ei != null && ei.inputType != 0 && ic.getCursorCapsMode(ei.inputType) != 0;
    }

    /** One-shot shift: off after a key, on again when auto-capitalization asks for it. */
    private void refreshShift(InputConnection ic) {
        boolean want = wantAutoShift(ic);
        if (want != shift) {
            shift = want;
            render();
        }
    }

    private long lastSpace = 0;

    private void typeSpace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long now = SystemClock.uptimeMillis();
        boolean twice = now - lastSpace < 400;
        lastSpace = now;
        if (twice) {
            CharSequence b = ic.getTextBeforeCursor(2, 0);
            if (b != null && b.length() == 2 && b.charAt(1) == ' '
                    && !Character.isWhitespace(b.charAt(0)) && ".!?\u0964".indexOf(b.charAt(0)) < 0) {
                if (flag("double_space_tab", false)) {
                    ic.deleteSurroundingText(1, 0);
                    lastSpace = 0;
                    typeText("\t");
                    return;
                }
                if (flag("double_space_period", true)) {
                    ic.deleteSurroundingText(1, 0);
                    lastSpace = 0;
                    typeText(". ");
                    return;
                }
            }
        }
        typeText(" ");
    }

    private void moveCursor(int dir) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int code = dir < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private void deleteOne() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else {
            CharSequence before = ic.getTextBeforeCursor(2, 0);
            boolean pair = before != null && before.length() == 2
                    && Character.isSurrogatePair(before.charAt(0), before.charAt(1));
            ic.deleteSurroundingText(pair ? 2 : 1, 0);
        }
        refreshShift(ic);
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
                    buzz(v);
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
            if (mode == Mode.BANGLA) {
                mode = Mode.ENGLISH;
            } else {
                mode = Mode.BANGLA;
                if (flag("allow_other_kb", false)) {
                    lastLang = mode;
                    render();
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.switchToNextInputMethod(getWindow().getWindow().getAttributes().token, false);
                    return;
                }
            }
            lastLang = mode;
            shift = false;
            render();
        });
    }

    private Button spaceKey(String label) {
        final Button b = baseKey(label, KEY);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        final float[] st = new float[3]; // 0 = down x, 1 = last step x, 2 = cursor mode on
        final Runnable cursorOn = () -> st[2] = 1;
        b.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    st[0] = e.getX();
                    st[1] = e.getX();
                    st[2] = 0;
                    handler.postDelayed(cursorOn, num("space_delay", 1000));
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (st[2] == 1) {
                        float step = 2000f * getResources().getDisplayMetrics().density
                                / Math.max(50, num("space_speed", 150));
                        while (e.getX() - st[1] >= step) {
                            moveCursor(1);
                            st[1] += step;
                        }
                        while (st[1] - e.getX() >= step) {
                            moveCursor(-1);
                            st[1] -= step;
                        }
                    } else if (Math.abs(e.getX() - st[0]) > dp(20)) {
                        handler.removeCallbacks(cursorOn);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(cursorOn);
                    v.setPressed(false);
                    if (st[2] == 0) {
                        buzz(v);
                        typeSpace();
                    }
                    st[2] = 0;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(cursorOn);
                    v.setPressed(false);
                    st[2] = 0;
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    // ------------------------------------------------------------------ keyboard screens

    private void addNumberRow(LinearLayout root, boolean bangla) {
        if (flag("number_row", true)) root.addView(numberRow(bangla));
    }

    private LinearLayout numberRow(boolean bangla) {
        LinearLayout r = row();
        int h = flag("large_number_row", false) ? keyHeight() : keyHeight() * 4 / 5;
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(h)));
        String[] nums = bangla ? BN_NUM : EN_NUM;
        for (int i = 0; i < nums.length; i++) {
            addKey(r, bangla ? charKey(nums[i], nums[i]) : hintKey(nums[i], BN_NUM[i]), 1f);
        }
        return r;
    }

    /** Normal layer shows the shift-layer letter in the corner; long press types it. */
    private Button bnKey(String[] row, int i, int r) {
        String k = row[i];
        if (shift) return charKey(k, k);
        String[] alt = BN_SHIFT[r];
        String h = i < alt.length ? alt[i] : null;
        return (h == null || h.isEmpty() || h.equals(k)) ? charKey(k, k) : hintKey(k, h);
    }

    private View buildKeys() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(3), dp(4), dp(3), dp(4));

        root.addView(toolbar());

        if (mode == Mode.BANGLA) {
            String[][] rows = shift ? BN_SHIFT : BN;
            addNumberRow(root, true);

            LinearLayout r1 = row();
            for (int i = 0; i < rows[0].length; i++) addKey(r1, bnKey(rows[0], i, 0), 1f);
            root.addView(r1);

            LinearLayout r2 = row();
            spacer(r2, 0.5f);
            for (int i = 0; i < rows[1].length; i++) addKey(r2, bnKey(rows[1], i, 1), 1f);
            spacer(r2, 0.5f);
            root.addView(r2);

            LinearLayout r3 = row();
            addKey(r3, shiftKey(), 1.4f);
            for (int i = 0; i < rows[2].length; i++) addKey(r3, bnKey(rows[2], i, 2), 1f);
            addKey(r3, backspaceKey(), 1.4f);
            root.addView(r3);

            LinearLayout r4 = row();
            addKey(r4, funcKey("?১২৩", () -> {
                lastLang = Mode.BANGLA;
                mode = Mode.SYMBOLS;
                shift = false;
                render();
            }), 1.3f);
            if (flag("show_globe_key", true)) addKey(r4, langKey(), 1f);
            addKey(r4, charKey(",", ","), 1f);
            addKey(r4, spaceKey("জাতীয়"), 4f);
            addKey(r4, charKey("\u0964", "\u0964"), 1f);
            if (flag("show_emoji_key", true)) addKey(r4, emojiKey(), 1f);
            addKey(r4, enterKey(), 1.3f);
            root.addView(r4);

        } else if (mode == Mode.ENGLISH) {
            addNumberRow(root, false);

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
            if (flag("show_globe_key", true)) addKey(r4, langKey(), 1f);
            addKey(r4, charKey("/", "/"), 1f);
            addKey(r4, spaceKey("◂ English ▸"), 4f);
            addKey(r4, charKey(".", "."), 1f);
            if (flag("show_emoji_key", true)) addKey(r4, emojiKey(), 1f);
            addKey(r4, enterKey(), 1.3f);
            root.addView(r4);

        } else {
            addNumberRow(root, lastLang == Mode.BANGLA);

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
                String h = s.equals("\u09F3") ? "$" : s.equals("*") ? "★" : s.equals("-") ? "_"
                        : s.equals("(") ? "<" : s.equals(")") ? ">" : null;
                addKey(r2, h == null ? charKey(s, s) : hintKey(s, h), 1f);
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
            addKey(r4, enterKey(), 1.5f);
            root.addView(r4);
        }
        return root;
    }

    private Button letter(char c) {
        String s = shift ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
        String keys = "qwertyuiopasdfghjklzxcvbnm";
        String[] hints = {"৳", "%", "_", ";", "<", ">", "+", "=", "[", "]",
            "@", "#", "&", "*", "-", "!", "?", "(", ")",
            "\"", null, null, null, "'", ":", "/"};
        String hint = hints[keys.indexOf(c)];
        return hint == null ? charKey(s, s) : hintKey(s, hint);
    }

    // ------------------------------------------------------------------ toolbar and emoji

    private Button emojiKey() {
        return funcKey("☺", () -> {
            showEmoji = true;
            render();
        });
    }

    private static final int LIGHT = 0xFFD5D5D5;
    private static final int GREEN = 0xFF0B7A3E;

    /** A toolbar icon; action == null means it is only drawn, like the Ridmik one. */
    private Button toolKey(String glyph, int fill, int ink, final Runnable action) {
        Button b = baseKey(glyph, fill);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTextColor(ink);
        b.setOnClickListener(v -> {
            if (action == null) return;
            buzz(v);
            action.run();
        });
        return b;
    }

    private LinearLayout toolbar() {
        LinearLayout r = row();
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(44)));
        int white = 0xFFFFFFFF;
        int dark = 0xFF222222;
        addKey(r, toolKey("Ⓣ", BG, white, null), 1f);
        if (flag("show_emoji_key", true)) {
            addKey(r, toolKey("☺", LIGHT, dark, () -> {
                showEmoji = true;
                render();
            }), 1f);
        }
        addKey(r, toolKey("🏬", BG, white, null), 1f);
        addKey(r, toolKey("📋", LIGHT, dark, () -> {
            showClip = true;
            render();
        }), 1f);
        addKey(r, toolKey("</>", LIGHT, dark, null), 1f);
        addKey(r, toolKey("123", LIGHT, dark, () -> {
            if (mode != Mode.SYMBOLS) lastLang = mode;
            mode = Mode.SYMBOLS;
            shift = false;
            render();
        }), 1f);
        addKey(r, toolKey("✨", GREEN, white, null), 1f);
        addKey(r, toolKey("🎞", GREEN, white, null), 1f);
        addKey(r, toolKey("⋯", BG, white, () -> startActivity(
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))), 1f);
        addKey(r, toolKey("🎤", BG, white, null), 1f);
        return r;
    }

    private static final String[] EMOJI_TABS = {"🕘", "😀", "🌸", "🎂", "🏀", "🚗", "👑", "🔺"};
    private static final String[] EMOJI = {
        "",
        "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 🫠 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🫢 🫣 🤫 🤔 🫡 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😲 😳 🥺 🥹 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 💀 👍 👎 👌 ✌️ 🤞 👏 🙌 🤝 🙏 💪 ❤️ 🧡 💛 💚 💙 💜 🖤 💔 💖 💕 💋",
        "🌸 🌺 🌹 🌷 🌻 🌼 🌱 🌿 🍀 🌳 🌴 🍁 🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🦋 🐝 🐟 🐬 🌞 🌙 ⭐ 🌈 ☁️ ⚡ ❄️ 🔥 💧",
        "🎂 🍰 🍫 🍬 🍭 🍩 🍪 🍦 🍎 🍌 🍉 🍇 🍓 🥭 🍍 🍋 🍅 🥕 🌽 🍞 🧀 🍗 🍔 🍟 🍕 🌭 🍜 🍛 🍚 🍲 🥚 ☕ 🍵 🥤 🎉 🎊 🎁 🎈",
        "🏀 ⚽ 🏏 🏈 ⚾ 🎾 🏐 🎱 🏓 🏸 🥅 ⛳ 🥊 🏆 🥇 🥈 🥉 🎮 🎲 🎯 🎨 🎬 🎤 🎧 🎵 🎸 🎹 🥁",
        "🚗 🚕 🚌 🚑 🚒 🚓 🚚 🚜 🏍️ 🚲 🛺 🚂 🚆 ✈️ 🚀 🚁 ⛵ 🚢 🏠 🏢 🏫 🏥 🕌 🌉 🏖️ ⛰️ 🗺️",
        "👑 💍 👓 👕 👖 👗 👟 👜 🎒 🧢 📱 💻 ⌨️ 🖥️ 📷 📺 ⏰ 💡 🔦 💰 💳 ✉️ 📦 ✏️ 📚 📌 ✂️ 🔒 🔑 🔨",
        "🔺 🔻 ✅ ❌ ❓ ❗ ⚠️ 🚫 💯 ➕ ➖ ✖️ ➗ ♻️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ ▶️ ⏸️ ⏹️ 🔔 🔕"
    };

    private List<String> recentEmoji() {
        String saved = getSharedPreferences("jatio_kb", MODE_PRIVATE).getString("recent_emoji", "");
        List<String> out = new ArrayList<>();
        if (!saved.isEmpty()) out.addAll(Arrays.asList(saved.split(" ")));
        return out;
    }

    private void typeEmoji(String e) {
        List<String> list = recentEmoji();
        list.remove(e);
        list.add(0, e);
        while (list.size() > 40) list.remove(list.size() - 1);
        getSharedPreferences("jatio_kb", MODE_PRIVATE).edit()
                .putString("recent_emoji", TextUtils.join(" ", list)).apply();
        typeText(e);
    }

    private View buildEmojiPanel() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(3), dp(4), dp(3), dp(4));

        LinearLayout tabs = row();
        tabs.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(40)));
        for (int i = 0; i < EMOJI_TABS.length; i++) {
            final int idx = i;
            Button b = baseKey(EMOJI_TABS[i], i == emojiTab ? ACCENT : BG);
            b.setOnClickListener(v -> {
                emojiTab = idx;
                render();
            });
            addKey(tabs, b, 1f);
        }
        root.addView(tabs);

        List<String> items = emojiTab == 0 ? recentEmoji()
                : Arrays.asList(EMOJI[emojiTab].split(" "));
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % 8 == 0) {
                r = row();
                r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(46)));
                grid.addView(r);
            }
            final String e = items.get(i);
            Button b = baseKey(e, BG);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            b.setOnClickListener(v -> {
                buzz(v);
                typeEmoji(e);
            });
            addKey(r, b, 1f);
        }
        for (int i = items.size(); i % 8 != 0; i++) spacer(r, 1f);
        ScrollView sv = new ScrollView(this);
        sv.addView(grid);
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, dp(keyHeight() * 4)));

        LinearLayout bottom = row();
        addKey(bottom, funcKey("ABC", () -> {
            showEmoji = false;
            render();
        }), 1.5f);
        spacer(bottom, 5f);
        addKey(bottom, backspaceKey(), 1.5f);
        root.addView(bottom);
        return root;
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

        root.addView(sv, new LinearLayout.LayoutParams(MATCH, dp(keyHeight() * 4 + 40)));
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
