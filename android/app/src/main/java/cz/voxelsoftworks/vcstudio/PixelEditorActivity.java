package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;

/** A 16×16 pixel editor that saves a PNG into textures/mod/. */
public class PixelEditorActivity extends Activity {
    static final int N = 16;
    private final int[] px = new int[N * N];
    private int color = Color.rgb(200, 40, 60);
    private boolean fill;
    private File file;
    private Grid grid;

    private static final int[] PALETTE = {
            Color.TRANSPARENT, Color.BLACK, Color.WHITE, Color.rgb(128, 128, 128), Color.rgb(90, 90, 96),
            Color.rgb(200, 40, 60), Color.rgb(120, 20, 40), Color.rgb(240, 140, 40), Color.rgb(255, 214, 102),
            Color.rgb(98, 168, 70), Color.rgb(50, 110, 40), Color.rgb(60, 140, 220), Color.rgb(30, 60, 130),
            Color.rgb(150, 90, 200), Color.rgb(140, 95, 60), Color.rgb(90, 60, 35),
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        file = new File(getIntent().getStringExtra("file"));
        if (file.exists()) {
            Bitmap bm = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bm != null) {
                bm = Bitmap.createScaledBitmap(bm, N, N, false);
                bm.getPixels(px, 0, N, 0, 0, N, N);
            }
        }
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.title(this, file.getName()));
        grid = new Grid(this);
        root.addView(grid, new LinearLayout.LayoutParams(-1, getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32)));

        LinearLayout pal = null;
        for (int i = 0; i < PALETTE.length; i++) {
            if (i % 8 == 0) { pal = Ui.row(this); root.addView(pal); }
            int c = PALETTE[i];
            View sw = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setColor(c == Color.TRANSPARENT ? Color.rgb(50, 50, 50) : c);
            g.setStroke(Ui.dp(this, 1), Ui.DIM);
            sw.setBackground(g);
            sw.setOnClickListener(v -> { color = c; toast(c == Color.TRANSPARENT ? "Eraser" : "Colour picked"); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 36), 1);
            lp.setMargins(4, 8, 4, 0);
            pal.addView(sw, lp);
        }
        LinearLayout tools = Ui.row(this);
        android.widget.Button fb = Ui.button(this, "Mode: pencil", Ui.CARD, null);
        fb.setOnClickListener(v -> { fill = !fill; fb.setText(fill ? "Mode: fill" : "Mode: pencil"); });
        tools.addView(fb, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
        android.widget.Button save = Ui.button(this, "Save PNG", Ui.GREEN, v -> save());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1);
        sp.leftMargin = Ui.dp(this, 8);
        tools.addView(save, sp);
        root.addView(tools);
        setContentView(root);
    }

    private void save() {
        Bitmap bm = Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888);
        file.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(file)) {
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
            toast("Saved " + file.getName());
            finish();
        } catch (Exception e) {
            toast("Save failed: " + e.getMessage());
        }
    }

    private void flood(int x, int y, int from) {
        if (from == color) return;
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[]{x, y});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (c[0] < 0 || c[1] < 0 || c[0] >= N || c[1] >= N || px[c[1] * N + c[0]] != from) continue;
            px[c[1] * N + c[0]] = color;
            q.add(new int[]{c[0] + 1, c[1]}); q.add(new int[]{c[0] - 1, c[1]});
            q.add(new int[]{c[0], c[1] + 1}); q.add(new int[]{c[0], c[1] - 1});
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private class Grid extends View {
        private final Paint p = new Paint();

        Grid(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight()) / (float) N;
            for (int y = 0; y < N; y++)
                for (int x = 0; x < N; x++) {
                    int c = px[y * N + x];
                    p.setColor(((x + y) & 1) == 0 ? Color.rgb(60, 60, 64) : Color.rgb(44, 44, 48));
                    cv.drawRect(x * s, y * s, (x + 1) * s, (y + 1) * s, p);
                    if (Color.alpha(c) > 0) { p.setColor(c); cv.drawRect(x * s, y * s, (x + 1) * s, (y + 1) * s, p); }
                }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float s = Math.min(getWidth(), getHeight()) / (float) N;
            int x = (int) (e.getX() / s), y = (int) (e.getY() / s);
            if (x < 0 || y < 0 || x >= N || y >= N) return true;
            if (fill) { if (e.getAction() == MotionEvent.ACTION_DOWN) flood(x, y, px[y * N + x]); }
            else px[y * N + x] = color;
            invalidate();
            return true;
        }
    }
}
