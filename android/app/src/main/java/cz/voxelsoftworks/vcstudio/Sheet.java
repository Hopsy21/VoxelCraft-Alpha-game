package cz.voxelsoftworks.vcstudio;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** VoxelCraft-style bottom sheet. Same calls as AlertDialog.Builder, so screens just swap the class. */
final class Sheet {
    private final Context c;
    private String title, message;
    private View view;
    private CharSequence[] items;
    private DialogInterface.OnClickListener itemsOn;
    private String pos, neg, neu;
    private DialogInterface.OnClickListener posOn, negOn, neuOn;

    Sheet(Context c) { this.c = c; }

    Sheet setTitle(String t) { title = t; return this; }
    Sheet setMessage(String m) { message = m; return this; }
    Sheet setView(View v) { view = v; return this; }
    Sheet setItems(CharSequence[] i, DialogInterface.OnClickListener on) { items = i; itemsOn = on; return this; }
    Sheet setPositiveButton(String t, DialogInterface.OnClickListener on) { pos = t; posOn = on; return this; }
    Sheet setNegativeButton(String t, DialogInterface.OnClickListener on) { neg = t; negOn = on; return this; }
    Sheet setNeutralButton(String t, DialogInterface.OnClickListener on) { neu = t; neuOn = on; return this; }

    private int dp(float v) { return Ui.dp(c, v); }

    private TextView btn(String t, int bg, int fg, int stroke) {
        TextView b = Ui.text(c, t, 16, fg);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable g = Ui.round(c, bg, 12, 0);
        if (stroke != 0) g.setStroke(dp(1.5f), stroke);
        b.setBackground(g);
        return b;
    }

    Dialog show() {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.plain(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        float r = dp(22);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);

        View grip = new View(c);
        grip.setBackground(Ui.round(c, Ui.LINE, 3, 0));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(dp(44), dp(5));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.topMargin = dp(10);
        root.addView(grip, gl);

        LinearLayout head = Ui.row(c);
        head.setPadding(dp(20), dp(8), dp(8), dp(8));
        TextView t = Ui.text(c, title == null ? "" : title, 20, Ui.TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = Ui.text(c, "✕", 20, Ui.DIM);
        x.setPadding(dp(14), dp(8), dp(14), dp(8));
        x.setOnClickListener(v -> d.dismiss());
        head.addView(x);
        root.addView(head);
        View line = new View(c);
        line.setBackgroundColor(Ui.GREEN);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(2)));

        boolean form = view != null;
        View body;
        if (items != null) {
            LinearLayout l = Ui.plain(c);
            l.setPadding(dp(14), dp(8), dp(14), dp(14));
            for (int i = 0; i < items.length; i++) {
                int idx = i;
                TextView it = Ui.text(c, items[i].toString(), 16, Ui.TEXT);
                it.setPadding(dp(16), dp(15), dp(16), dp(15));
                it.setBackground(Ui.round(c, Ui.CARD, 12, Ui.LINE));
                it.setOnClickListener(v -> { d.dismiss(); itemsOn.onClick(d, idx); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(8);
                l.addView(it, lp);
            }
            ScrollView s = new ScrollView(c);
            s.addView(l);
            body = s;
        } else if (form) {
            if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
            if (view instanceof ScrollView) body = view;
            else { ScrollView s = new ScrollView(c); s.addView(view); body = s; }
        } else {
            TextView m = Ui.text(c, message == null ? "" : message, 15, Ui.TEXT);
            m.setLineSpacing(0, 1.2f);
            m.setPadding(dp(22), dp(16), dp(22), dp(8));
            ScrollView s = new ScrollView(c);
            s.addView(m);
            body = s;
        }
        root.addView(body, new LinearLayout.LayoutParams(-1, form ? 0 : -2, form ? 1 : 0));

        if (pos != null || neg != null || neu != null) {
            LinearLayout bar = Ui.row(c);
            bar.setPadding(dp(16), dp(10), dp(16), dp(18));
            bar.setBackgroundColor(Ui.BAR);
            if (neu != null) {
                boolean danger = neu.equalsIgnoreCase("Delete");
                TextView b = btn(danger ? "🗑" : neu, Ui.BG, danger ? Ui.RED : Ui.TEXT, danger ? Ui.RED : Ui.LINE);
                b.setOnClickListener(v -> { d.dismiss(); if (neuOn != null) neuOn.onClick(d, DialogInterface.BUTTON_NEUTRAL); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(52));
                lp.rightMargin = dp(10);
                bar.addView(b, lp);
            }
            if (neg != null) {
                boolean danger = neg.equalsIgnoreCase("Delete");
                TextView b = btn(neg, Ui.BG, danger ? Ui.RED : Ui.TEXT, danger ? Ui.RED : Ui.LINE);
                b.setOnClickListener(v -> { d.dismiss(); if (negOn != null) negOn.onClick(d, DialogInterface.BUTTON_NEGATIVE); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
                if (pos != null) lp.rightMargin = dp(10);
                bar.addView(b, lp);
            }
            if (pos != null) {
                boolean danger = pos.equalsIgnoreCase("Delete");
                TextView b = btn(pos, danger ? Ui.RED : Ui.GREEN, Color.WHITE, 0);
                b.setOnClickListener(v -> { d.dismiss(); if (posOn != null) posOn.onClick(d, DialogInterface.BUTTON_POSITIVE); });
                bar.addView(b, new LinearLayout.LayoutParams(0, dp(52), 1.4f));
            }
            root.addView(bar);
        }
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            int h = c.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, form ? (int) (h * 0.88f) : ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setDimAmount(0.6f);
        }
        d.show();
        return d;
    }
}
