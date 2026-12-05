package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Box model creator. A model is a list of boxes (in pixels, 16 = one block).
 * The editable source is kept as JSON next to the projects; Save writes models/<name>.obj + .mtl.
 */
public class ModelEditorActivity extends Activity {
    static final class Box {
        String name = "box";
        float x, y, z, w = 4, h = 4, d = 4;
        int color = Color.rgb(98, 168, 70);
    }

    private final List<Box> boxes = new ArrayList<>();
    private int sel = -1;
    private File objFile, srcFile;
    private String name;
    private Preview preview;
    private LinearLayout list;
    private float yaw = 0.7f, pitch = 0.5f;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.loadTheme(this);
        File dir = new File(getIntent().getStringExtra("dir"));
        name = getIntent().getStringExtra("name");
        objFile = new File(dir, "models/" + name + ".obj");
        srcFile = srcOf(dir, name);
        load();

        LinearLayout root = Ui.plain(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.topBar(this, "Model · " + name, this::finish, "Save", this::save));
        preview = new Preview(this);
        root.addView(preview, new LinearLayout.LayoutParams(-1, getResources().getDisplayMetrics().widthPixels * 3 / 4));
        LinearLayout tools = Ui.row(this);
        tools.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        tools.addView(Ui.button(this, "+ Box", Ui.GREEN, v -> { Box x = new Box(); x.name = "box" + (boxes.size() + 1); boxes.add(x); sel = boxes.size() - 1; edit(sel); }), new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        View sp = new View(this);
        tools.addView(sp, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        tools.addView(Ui.button(this, "Templates", Ui.CARD2, v -> templates()), new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        root.addView(tools);
        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        refresh();
    }

    static File srcOf(File projectDir, String name) {
        return new File(projectDir.getParentFile().getParentFile(), "modelsrc/" + projectDir.getName() + "/" + name + ".json");
    }

    private void refresh() {
        list.removeAllViews();
        list.addView(Ui.text(this, boxes.size() + " boxes · 16 px = 1 block · drag the preview to turn it", 13, Ui.DIM));
        for (int i = 0; i < boxes.size(); i++) {
            Box x = boxes.get(i);
            int idx = i;
            LinearLayout r = Ui.row(this);
            View sw = new View(this);
            sw.setBackground(Ui.round(this, x.color, 6, Ui.LINE));
            r.addView(sw, new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
            TextView t = Ui.text(this, "  " + x.name + "   " + f(x.w) + "×" + f(x.h) + "×" + f(x.d) + " @ " + f(x.x) + "," + f(x.y) + "," + f(x.z), 15, i == sel ? Ui.GREEN : Ui.TEXT);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout c = Ui.card(this, r);
            c.setOnClickListener(v -> { sel = idx; preview.invalidate(); edit(idx); });
            c.setOnLongClickListener(v -> { boxes.remove(idx); sel = -1; refresh(); return true; });
            list.addView(c);
        }
        preview.invalidate();
    }

    private static String f(float v) { return v == (int) v ? String.valueOf((int) v) : String.valueOf(v); }

    private static final int[] COLORS = {
            Color.rgb(98, 168, 70), Color.rgb(140, 95, 60), Color.rgb(128, 128, 128), Color.rgb(200, 40, 60),
            Color.rgb(60, 140, 220), Color.rgb(255, 214, 102), Color.rgb(240, 200, 170), Color.rgb(40, 40, 44),
            Color.WHITE, Color.rgb(150, 90, 200), Color.rgb(240, 140, 40), Color.rgb(30, 60, 130)};

    private void edit(int i) {
        Box x = boxes.get(i);
        LinearLayout f = Ui.column(this);
        EditText n = Ui.field(this, f, "Name", x.name, false);
        LinearLayout pos = Ui.row(this);
        EditText px = field3(pos, "X", x.x), py = field3(pos, "Y", x.y), pz = field3(pos, "Z", x.z);
        f.addView(pos);
        LinearLayout size = Ui.row(this);
        EditText sw = field3(size, "Width", x.w), sh = field3(size, "Height", x.h), sd = field3(size, "Depth", x.d);
        f.addView(size);
        f.addView(Ui.text(this, "Colour", 13, Ui.DIM));
        final int[] col = {x.color};
        LinearLayout pal = Ui.row(this);
        for (int c : COLORS) {
            View s = new View(this);
            s.setBackground(Ui.round(this, c, 4, Ui.LINE));
            s.setOnClickListener(v -> { col[0] = c; Toast.makeText(this, "Colour picked", Toast.LENGTH_SHORT).show(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 28), 1);
            lp.setMargins(2, 4, 2, 4);
            pal.addView(s, lp);
        }
        f.addView(pal);
        ScrollView s = new ScrollView(this);
        s.addView(f);
        new AlertDialog.Builder(this).setTitle("Box").setView(s)
                .setPositiveButton("OK", (a, bb) -> {
                    x.name = n.getText().toString().trim().isEmpty() ? "box" : n.getText().toString().trim();
                    x.x = num(px); x.y = num(py); x.z = num(pz);
                    x.w = Math.max(0.1f, num(sw)); x.h = Math.max(0.1f, num(sh)); x.d = Math.max(0.1f, num(sd));
                    x.color = col[0];
                    refresh();
                })
                .setNeutralButton("Duplicate", (a, bb) -> {
                    Box c = new Box();
                    c.name = x.name + "_copy"; c.x = x.x + x.w; c.y = x.y; c.z = x.z; c.w = x.w; c.h = x.h; c.d = x.d; c.color = x.color;
                    boxes.add(c); sel = boxes.size() - 1; refresh();
                })
                .setNegativeButton("Delete", (a, bb) -> { boxes.remove(i); sel = -1; refresh(); })
                .show();
    }

    private EditText field3(LinearLayout row, String label, float v) {
        LinearLayout c = Ui.plain(this);
        EditText e = Ui.field(this, c, label, f(v), true);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        row.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        return e;
    }

    private static float num(EditText e) {
        try { return Float.parseFloat(e.getText().toString().trim()); } catch (Exception x) { return 0; }
    }

    private void templates() {
        String[] t = {"Block (16×16×16)", "Slab", "Pillar", "Table", "Lamp", "Small creature"};
        new AlertDialog.Builder(this).setTitle("Start from").setItems(t, (d, w) -> {
            boxes.clear();
            switch (w) {
                case 0: add("block", 0, 0, 0, 16, 16, 16, COLORS[2]); break;
                case 1: add("slab", 0, 0, 0, 16, 8, 16, COLORS[2]); break;
                case 2: add("pillar", 4, 0, 4, 8, 16, 8, COLORS[6]); break;
                case 3:
                    add("top", 0, 12, 0, 16, 2, 16, COLORS[1]);
                    add("leg1", 1, 0, 1, 2, 12, 2, COLORS[1]); add("leg2", 13, 0, 1, 2, 12, 2, COLORS[1]);
                    add("leg3", 1, 0, 13, 2, 12, 2, COLORS[1]); add("leg4", 13, 0, 13, 2, 12, 2, COLORS[1]);
                    break;
                case 4:
                    add("base", 4, 0, 4, 8, 2, 8, COLORS[7]); add("pole", 7, 2, 7, 2, 8, 2, COLORS[7]);
                    add("light", 5, 10, 5, 6, 6, 6, COLORS[5]);
                    break;
                default:
                    add("body", 3, 4, 2, 10, 7, 12, COLORS[0]); add("head", 4, 7, -5, 8, 7, 7, COLORS[0]);
                    add("leg1", 4, 0, 3, 3, 4, 3, COLORS[1]); add("leg2", 9, 0, 3, 3, 4, 3, COLORS[1]);
                    add("leg3", 4, 0, 10, 3, 4, 3, COLORS[1]); add("leg4", 9, 0, 10, 3, 4, 3, COLORS[1]);
                    add("eye1", 5, 11, -5.2f, 2, 2, 0.2f, COLORS[7]); add("eye2", 9, 11, -5.2f, 2, 2, 0.2f, COLORS[7]);
            }
            sel = -1;
            refresh();
        }).show();
    }

    private void add(String n, float x, float y, float z, float w, float h, float d, int c) {
        Box b = new Box();
        b.name = n; b.x = x; b.y = y; b.z = z; b.w = w; b.h = h; b.d = d; b.color = c;
        boxes.add(b);
    }

    // ---- load / save ----
    private void load() {
        JSONObject o = Project.read(srcFile);
        JSONArray a = o.optJSONArray("boxes");
        if (a == null) { add("block", 0, 0, 0, 16, 16, 16, COLORS[2]); return; }
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (j == null) continue;
            Box b = new Box();
            b.name = j.optString("name", "box");
            b.x = (float) j.optDouble("x"); b.y = (float) j.optDouble("y"); b.z = (float) j.optDouble("z");
            b.w = (float) j.optDouble("w", 4); b.h = (float) j.optDouble("h", 4); b.d = (float) j.optDouble("d", 4);
            b.color = j.optInt("color", COLORS[0]);
            boxes.add(b);
        }
    }

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Box b : boxes) {
                JSONObject j = new JSONObject();
                j.put("name", b.name); j.put("x", b.x); j.put("y", b.y); j.put("z", b.z);
                j.put("w", b.w); j.put("h", b.h); j.put("d", b.d); j.put("color", b.color);
                a.put(j);
            }
            Project.write(srcFile, new JSONObject().put("boxes", a));
            writeObj();
            Toast.makeText(this, "Saved models/" + name + ".obj", Toast.LENGTH_SHORT).show();
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** OBJ in block units (16 px = 1.0), with a .mtl that gives every box its colour. */
    private void writeObj() throws Exception {
        objFile.getParentFile().mkdirs();
        StringBuilder obj = new StringBuilder("# Made with VC Addon Studio\nmtllib " + name + ".mtl\n");
        StringBuilder mtl = new StringBuilder();
        int base = 1, k = 0;
        for (Box b : boxes) {
            String m = "m" + (k++);
            mtl.append("newmtl ").append(m).append("\nKd ")
                    .append(Color.red(b.color) / 255f).append(' ').append(Color.green(b.color) / 255f).append(' ')
                    .append(Color.blue(b.color) / 255f).append("\n\n");
            float x0 = b.x / 16, y0 = b.y / 16, z0 = b.z / 16, x1 = (b.x + b.w) / 16, y1 = (b.y + b.h) / 16, z1 = (b.z + b.d) / 16;
            float[][] v = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
            obj.append("o ").append(b.name.replace(' ', '_')).append("\nusemtl ").append(m).append('\n');
            for (float[] p : v) obj.append("v ").append(p[0]).append(' ').append(p[1]).append(' ').append(p[2]).append('\n');
            int[][] faces = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {0, 4, 7, 3}, {1, 2, 6, 5}};
            for (int[] fc : faces)
                obj.append("f ").append(base + fc[0]).append(' ').append(base + fc[1]).append(' ')
                        .append(base + fc[2]).append(' ').append(base + fc[3]).append('\n');
            base += 8;
        }
        try (FileOutputStream o = new FileOutputStream(objFile)) { o.write(obj.toString().getBytes(StandardCharsets.UTF_8)); }
        try (FileOutputStream o = new FileOutputStream(new File(objFile.getParentFile(), name + ".mtl"))) { o.write(mtl.toString().getBytes(StandardCharsets.UTF_8)); }
    }

    // ---- 3D preview: painter's algorithm over box faces ----
    private class Preview extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float lx, ly;

        Preview(Context c) { super(c); }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_MOVE) {
                yaw += (e.getX() - lx) * 0.01f;
                pitch = Math.max(-1.4f, Math.min(1.4f, pitch + (e.getY() - ly) * 0.01f));
                invalidate();
            }
            lx = e.getX(); ly = e.getY();
            return true;
        }

        private float[] proj(float x, float y, float z, float cx, float cy, float s) {
            x -= 8; y -= 8; z -= 8;
            float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
            float rx = x * cyw - z * syw, rz = x * syw + z * cyw;
            float cp = (float) Math.cos(pitch), spt = (float) Math.sin(pitch);
            float ry = y * cp - rz * spt, rz2 = y * spt + rz * cp;
            return new float[]{cx + rx * s, cy - ry * s, rz2};
        }

        @Override
        protected void onDraw(Canvas cv) {
            cv.drawColor(Ui.light ? Color.rgb(30, 40, 46) : Color.rgb(14, 18, 24));
            float cx = getWidth() / 2f, cy = getHeight() / 2f, s = Math.min(getWidth(), getHeight()) / 40f;
            p.setStyle(Paint.Style.STROKE);
            p.setColor(Color.argb(70, 120, 200, 220));
            p.setStrokeWidth(1);
            for (int i = 0; i <= 16; i++) {
                float[] a = proj(i, 0, 0, cx, cy, s), b = proj(i, 0, 16, cx, cy, s);
                cv.drawLine(a[0], a[1], b[0], b[1], p);
                a = proj(0, 0, i, cx, cy, s); b = proj(16, 0, i, cx, cy, s);
                cv.drawLine(a[0], a[1], b[0], b[1], p);
            }
            List<float[]> quads = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            List<Boolean> selected = new ArrayList<>();
            float[] shade = {0.7f, 0.85f, 0.6f, 1f, 0.75f, 0.9f};
            int[][] faces = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {0, 4, 7, 3}, {1, 2, 6, 5}};
            for (int i = 0; i < boxes.size(); i++) {
                Box b = boxes.get(i);
                float[][] v = new float[8][];
                float x0 = b.x, y0 = b.y, z0 = b.z, x1 = b.x + b.w, y1 = b.y + b.h, z1 = b.z + b.d;
                float[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
                for (int k = 0; k < 8; k++) v[k] = proj(c[k][0], c[k][1], c[k][2], cx, cy, s);
                for (int f = 0; f < 6; f++) {
                    int[] fc = faces[f];
                    float[] q = new float[9];
                    float depth = 0;
                    for (int k = 0; k < 4; k++) { q[k * 2] = v[fc[k]][0]; q[k * 2 + 1] = v[fc[k]][1]; depth += v[fc[k]][2]; }
                    q[8] = depth / 4;
                    quads.add(q);
                    int col = b.color;
                    colors.add(Color.rgb((int) (Color.red(col) * shade[f]), (int) (Color.green(col) * shade[f]), (int) (Color.blue(col) * shade[f])));
                    selected.add(i == sel);
                }
            }
            Integer[] order = new Integer[quads.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, Comparator.comparingDouble(i -> -quads.get(i)[8]));
            Path path = new Path();
            for (int i : order) {
                float[] q = quads.get(i);
                path.reset();
                path.moveTo(q[0], q[1]); path.lineTo(q[2], q[3]); path.lineTo(q[4], q[5]); path.lineTo(q[6], q[7]); path.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(colors.get(i));
                cv.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(selected.get(i) ? 4 : 1.5f);
                p.setColor(selected.get(i) ? Color.rgb(255, 214, 102) : Color.argb(90, 0, 0, 0));
                cv.drawPath(path, p);
            }
        }
    }
}
