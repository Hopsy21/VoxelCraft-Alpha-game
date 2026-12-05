package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers so the screens are built in code, in the VoxelCraft colours. */
final class Ui {
    static final int BG = Color.rgb(24, 27, 32);
    static final int CARD = Color.rgb(36, 41, 48);
    static final int GREEN = Color.rgb(98, 168, 70);
    static final int GOLD = Color.rgb(255, 214, 102);
    static final int TEXT = Color.rgb(232, 234, 238);
    static final int DIM = Color.rgb(160, 166, 176);
    static final int RED = Color.rgb(230, 90, 90);

    private Ui() {}

    static int dp(Activity a, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics());
    }

    static LinearLayout column(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(a, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    static LinearLayout row(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static TextView title(Activity a, String s) {
        TextView t = text(a, s, 24, GOLD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(a, 8));
        return t;
    }

    static TextView text(Activity a, String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static Button button(Activity a, String s, int color, View.OnClickListener on) {
        Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, 8));
        b.setBackground(g);
        b.setOnClickListener(on);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 48));
        lp.topMargin = dp(a, 8);
        b.setLayoutParams(lp);
        return b;
    }

    static View card(Activity a, View inner) {
        LinearLayout c = column(a);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(a, 10));
        c.setBackground(g);
        c.addView(inner);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, 10);
        c.setLayoutParams(lp);
        return c;
    }

    static EditText field(Activity a, LinearLayout parent, String label, String value, boolean number) {
        parent.addView(text(a, label, 13, DIM));
        EditText e = new EditText(a);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        parent.addView(e);
        return e;
    }

    static CheckBox check(Activity a, LinearLayout parent, String label, boolean value) {
        CheckBox c = new CheckBox(a);
        c.setText(label);
        c.setTextColor(TEXT);
        c.setChecked(value);
        parent.addView(c);
        return c;
    }
}
