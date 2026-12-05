package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

/** Screens are built in code. Two themes: Deepstone (dark) and Meadow (light). */
final class Ui {
    static int BG, CARD, CARD2, GREEN, GOLD, TEXT, DIM, RED, BAR, ON_GREEN, LINE;
    static boolean light;

    private Ui() {}

    static void loadTheme(Context c) {
        light = c.getSharedPreferences("vcs", 0).getBoolean("light", false);
        if (light) {
            BG = Color.rgb(236, 233, 220); CARD = Color.rgb(250, 249, 244); CARD2 = Color.rgb(226, 232, 218);
            GREEN = Color.rgb(70, 128, 62); GOLD = Color.rgb(150, 105, 20); TEXT = Color.rgb(34, 38, 32);
            DIM = Color.rgb(100, 106, 96); RED = Color.rgb(190, 50, 50); BAR = Color.rgb(52, 92, 50);
            LINE = Color.rgb(205, 205, 190);
        } else {
            BG = Color.rgb(24, 27, 32); CARD = Color.rgb(36, 41, 48); CARD2 = Color.rgb(46, 53, 62);
            GREEN = Color.rgb(98, 168, 70); GOLD = Color.rgb(255, 214, 102); TEXT = Color.rgb(232, 234, 238);
            DIM = Color.rgb(160, 166, 176); RED = Color.rgb(230, 90, 90); BAR = Color.rgb(30, 34, 40);
            LINE = Color.rgb(60, 66, 76);
        }
        ON_GREEN = Color.WHITE;
    }

    /** Keeps content out from under the status bar, navigation bar and keyboard (edge-to-edge on Android 15+). */
    static View insets(View content) {
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(content.getContext());
        wrap.setBackgroundColor(BAR);
        wrap.addView(content, new android.widget.FrameLayout.LayoutParams(-1, -1));
        wrap.setOnApplyWindowInsetsListener((v, in) -> {
            int top, bottom, left, right;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = in.getInsets(android.view.WindowInsets.Type.ime());
                top = s.top; left = s.left; right = s.right; bottom = Math.max(s.bottom, ime.bottom);
            } else {
                top = in.getSystemWindowInsetTop(); bottom = in.getSystemWindowInsetBottom();
                left = in.getSystemWindowInsetLeft(); right = in.getSystemWindowInsetRight();
            }
            v.setPadding(left, top, right, bottom);
            return in;
        });
        return wrap;
    }

    static int dp(Context a, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics());
    }

    static GradientDrawable round(Context a, int color, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, r));
        if (stroke != 0) g.setStroke(dp(a, 1), stroke);
        return g;
    }

    static LinearLayout column(Context a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(a, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    static LinearLayout plain(Context a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Top bar: back arrow (optional), title, optional right action. */
    static LinearLayout topBar(Activity a, String title, Runnable back, String action, Runnable onAction) {
        LinearLayout r = row(a);
        r.setBackgroundColor(BAR);
        r.setPadding(dp(a, 8), dp(a, 14), dp(a, 8), dp(a, 14));
        if (back != null) {
            TextView b = text(a, "←", 24, Color.WHITE);
            b.setPadding(dp(a, 10), 0, dp(a, 14), 0);
            b.setOnClickListener(v -> back.run());
            r.addView(b);
        } else r.setPadding(dp(a, 20), dp(a, 14), dp(a, 8), dp(a, 14));
        TextView t = text(a, title, 21, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            TextView x = text(a, action, 18, Color.WHITE);
            x.setPadding(dp(a, 12), 0, dp(a, 10), 0);
            x.setOnClickListener(v -> onAction.run());
            r.addView(x);
        }
        return r;
    }

    static TextView title(Context a, String s) {
        TextView t = text(a, s, 22, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(a, 8), 0, dp(a, 6));
        return t;
    }

    static TextView section(Context a, String s) {
        TextView t = text(a, s.toUpperCase(), 13, GREEN);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(a, 18), 0, dp(a, 4));
        return t;
    }

    static TextView text(Context a, String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static Button button(Context a, String s, int color, View.OnClickListener on) {
        Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(color == CARD || color == CARD2 ? TEXT : ON_GREEN);
        b.setTextSize(16);
        b.setBackground(round(a, color, 10, 0));
        b.setStateListAnimator(null);
        if (on != null) b.setOnClickListener(on);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(a, 50));
        lp.topMargin = dp(a, 10);
        b.setLayoutParams(lp);
        return b;
    }

    static LinearLayout card(Context a, View inner) {
        LinearLayout c = column(a);
        c.setBackground(round(a, CARD, 14, LINE));
        if (inner != null) c.addView(inner);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(a, 10);
        c.setLayoutParams(lp);
        return c;
    }

    /** A row card: big icon, title, subtitle, chevron. */
    static LinearLayout listCard(Context a, String icon, String title, String sub, View.OnClickListener on) {
        LinearLayout r = row(a);
        TextView ic = text(a, icon, 26, TEXT);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(round(a, CARD2, 12, 0));
        r.addView(ic, new LinearLayout.LayoutParams(dp(a, 52), dp(a, 52)));
        LinearLayout c = plain(a);
        c.setPadding(dp(a, 14), 0, dp(a, 6), 0);
        TextView t = text(a, title, 17, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(t);
        if (sub != null && !sub.isEmpty()) c.addView(text(a, sub, 13, DIM));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text(a, "›", 26, GREEN));
        LinearLayout card = card(a, r);
        if (on != null) card.setOnClickListener(on);
        return card;
    }

    /** Square tile for grids. */
    static LinearLayout tile(Context a, String icon, String label, String count, int tint, View.OnClickListener on) {
        LinearLayout c = plain(a);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(a, 6), dp(a, 14), dp(a, 6), dp(a, 14));
        c.setBackground(round(a, tint, 16, LINE));
        TextView ic = text(a, icon, 30, TEXT);
        ic.setGravity(Gravity.CENTER);
        c.addView(ic);
        TextView l = text(a, label, 15, TEXT);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        l.setGravity(Gravity.CENTER);
        c.addView(l);
        if (count != null) {
            TextView n = text(a, count, 12, DIM);
            n.setGravity(Gravity.CENTER);
            c.addView(n);
        }
        c.setOnClickListener(on);
        return c;
    }

    /** Lays views out in rows of n equal columns. */
    static LinearLayout grid(Context a, int n, View... views) {
        LinearLayout g = plain(a);
        LinearLayout r = null;
        for (int i = 0; i < views.length; i++) {
            if (i % n == 0) {
                r = row(a);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.topMargin = dp(a, 10);
                g.addView(r, rl);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i % n != 0) lp.leftMargin = dp(a, 10);
            r.addView(views[i], lp);
        }
        if (views.length % n != 0) for (int i = views.length % n; i < n; i++) {
            View s = new View(a);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
            lp.leftMargin = dp(a, 10);
            r.addView(s, lp);
        }
        return g;
    }

    /** Horizontal chips; returns the container. on gets the chip index. */
    static HorizontalScrollView chips(Context a, String[] labels, int selected, Consumer<Integer> on) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row(a);
        for (int i = 0; i < labels.length; i++) {
            int idx = i;
            TextView c = text(a, (i == selected ? "✓ " : "") + labels[i], 14, i == selected ? ON_GREEN : TEXT);
            c.setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 8));
            c.setBackground(round(a, i == selected ? GREEN : CARD2, 20, 0));
            c.setOnClickListener(v -> on.accept(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(a, 8);
            r.addView(c, lp);
        }
        hs.addView(r);
        hs.setPadding(0, dp(a, 10), 0, 0);
        return hs;
    }

    static EditText search(Context a, String hint, String value, Consumer<String> on) {
        EditText e = new EditText(a);
        e.setHint("🔍  " + hint);
        e.setText(value);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        e.setBackground(round(a, CARD, 24, LINE));
        e.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 12));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {}
            public void afterTextChanged(Editable s) { on.accept(s.toString()); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(a, 6);
        e.setLayoutParams(lp);
        return e;
    }

    /** Big centered empty state. */
    static LinearLayout empty(Context a, String icon, String title, String sub, String action, View.OnClickListener on) {
        LinearLayout c = plain(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(a, 24), dp(a, 60), dp(a, 24), dp(a, 24));
        TextView ic = text(a, icon, 44, TEXT);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(round(a, CARD2, 28, 0));
        c.addView(ic, new LinearLayout.LayoutParams(dp(a, 96), dp(a, 96)));
        TextView t = text(a, title, 20, TEXT);
        t.setPadding(0, dp(a, 16), 0, dp(a, 4));
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        TextView s = text(a, sub, 14, DIM);
        s.setGravity(Gravity.CENTER);
        c.addView(s);
        if (action != null) {
            Button b = button(a, action, GREEN, on);
            b.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(a, 50)));
            b.setPadding(dp(a, 24), 0, dp(a, 24), 0);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.topMargin = dp(a, 18);
            c.addView(b);
        }
        return c;
    }

    static TextView badge(Context a, String s, int color) {
        TextView t = text(a, s, 12, color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(a, 10), dp(a, 3), dp(a, 10), dp(a, 3));
        GradientDrawable g = round(a, Color.argb(40, Color.red(color), Color.green(color), Color.blue(color)), 12, 0);
        t.setBackground(g);
        return t;
    }

    static EditText field(Context a, ViewGroup parent, String label, String value, boolean number) {
        TextView l = text(a, label, 13, DIM);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        l.setPadding(dp(a, 4), dp(a, 14), 0, dp(a, 6));
        parent.addView(l);
        EditText e = new EditText(a);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        android.graphics.drawable.StateListDrawable st = new android.graphics.drawable.StateListDrawable();
        GradientDrawable focused = round(a, CARD, 12, 0);
        focused.setStroke(dp(a, 2), GREEN);
        st.addState(new int[]{android.R.attr.state_focused}, focused);
        st.addState(new int[]{}, round(a, CARD, 12, LINE));
        e.setBackground(st);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        parent.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    /** A setting row with a switch (replaces the old checkbox). */
    static android.widget.CompoundButton check(Context a, ViewGroup parent, String label, boolean value) {
        android.widget.Switch sw = new android.widget.Switch(a);
        sw.setText(label);
        sw.setTextColor(TEXT);
        sw.setTextSize(16);
        sw.setChecked(value);
        sw.setPadding(dp(a, 16), dp(a, 14), dp(a, 12), dp(a, 14));
        sw.setBackground(round(a, CARD, 12, LINE));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{GREEN, DIM}));
        sw.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{Color.argb(120, Color.red(GREEN), Color.green(GREEN), Color.blue(GREEN)), LINE}));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(a, 10);
        parent.addView(sw, lp);
        return sw;
    }

    /** Fixed bottom navigation; returns the bar. */
    static LinearLayout bottomNav(Activity a, String[] icons, String[] labels, int selected, Consumer<Integer> on) {
        LinearLayout bar = row(a);
        bar.setBackgroundColor(BAR);
        bar.setPadding(0, dp(a, 8), 0, dp(a, 8));
        for (int i = 0; i < labels.length; i++) {
            int idx = i;
            LinearLayout c = plain(a);
            c.setGravity(Gravity.CENTER);
            TextView ic = text(a, icons[i], 20, Color.WHITE);
            ic.setGravity(Gravity.CENTER);
            ic.setPadding(dp(a, 18), dp(a, 2), dp(a, 18), dp(a, 2));
            if (i == selected) ic.setBackground(round(a, Color.argb(70, 255, 255, 255), 16, 0));
            c.addView(ic);
            TextView l = text(a, labels[i], 12, Color.WHITE);
            l.setGravity(Gravity.CENTER);
            c.addView(l);
            c.setOnClickListener(v -> on.accept(idx));
            bar.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return bar;
    }
}
