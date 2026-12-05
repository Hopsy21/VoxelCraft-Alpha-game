package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Shader pack editor for VoxelCraft's Vibrant shader: shaders/shader.json numbers with a live preview
 * (the same maths as the game's vibrant_world.fsh, run on a small test scene), and an optional world.fsh.
 */
public class ShaderActivity extends Activity {
    private File dir;
    private final float[] v = new float[6];          // saturation, contrast, warmth, vignette, glow, fog_strength
    private final float[] shade = {0.84f, 0.90f, 1.06f};
    private final float[] fogTint = {1, 1, 1};
    private String name;
    private boolean night;
    private ImageView preview;
    private LinearLayout controls;

    private static final String[] KEYS = {"saturation", "contrast", "warmth", "vignette", "glow", "fog_strength"};
    private static final String[] LABELS = {"Colour strength", "Contrast", "Sun warmth", "Dark corners", "Lamp glow", "Fog"};
    private static final float[] MIN = {0.5f, 0.5f, -0.3f, 0, 0, 0.3f};
    private static final float[] MAX = {2, 1.6f, 0.4f, 0.8f, 1, 2};
    private static final float[] DEF = {1.22f, 1.08f, 0.10f, 0.30f, 0.35f, 1.0f};

    /** name, 6 numbers, shade rgb, fog rgb */
    private static final Object[][] PRESETS = {
            {"Vibrant", new float[]{1.22f, 1.08f, 0.10f, 0.30f, 0.35f, 1.0f}, new float[]{0.84f, 0.90f, 1.06f}, new float[]{1, 1, 1}},
            {"Classic soft", new float[]{1.0f, 1.0f, 0.0f, 0.0f, 0.2f, 1.0f}, new float[]{0.9f, 0.9f, 0.95f}, new float[]{1, 1, 1}},
            {"Golden hour", new float[]{1.3f, 1.1f, 0.35f, 0.35f, 0.5f, 1.1f}, new float[]{0.8f, 0.78f, 0.95f}, new float[]{1.15f, 0.95f, 0.8f}},
            {"Nordic cold", new float[]{0.9f, 1.05f, -0.25f, 0.25f, 0.3f, 1.2f}, new float[]{0.8f, 0.9f, 1.15f}, new float[]{0.85f, 0.95f, 1.15f}},
            {"Cinematic", new float[]{1.1f, 1.35f, 0.15f, 0.6f, 0.45f, 0.9f}, new float[]{0.75f, 0.85f, 1.1f}, new float[]{0.95f, 0.95f, 1.05f}},
            {"Dreamy", new float[]{1.45f, 0.85f, 0.2f, 0.2f, 0.8f, 1.5f}, new float[]{0.95f, 0.85f, 1.1f}, new float[]{1.1f, 0.95f, 1.15f}},
            {"Noir", new float[]{0.5f, 1.45f, 0.0f, 0.7f, 0.2f, 1.3f}, new float[]{0.8f, 0.8f, 0.8f}, new float[]{0.8f, 0.8f, 0.8f}},
            {"Crystal clear", new float[]{1.15f, 1.05f, 0.05f, 0.1f, 0.3f, 0.3f}, new float[]{0.9f, 0.95f, 1.05f}, new float[]{1, 1, 1}},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.loadTheme(this);
        dir = new File(getIntent().getStringExtra("dir"), "shaders");
        System.arraycopy(DEF, 0, v, 0, 6);
        JSONObject j = Project.read(new File(dir, "shader.json"));
        name = j.optString("name", Project.open(dir.getParentFile()).name() + " Shader");
        for (int i = 0; i < 6; i++) v[i] = (float) Math.max(MIN[i], Math.min(MAX[i], j.optDouble(KEYS[i], DEF[i])));
        readRgb(j.optJSONArray("shade"), shade);
        readRgb(j.optJSONArray("fog_tint"), fogTint);

        LinearLayout root = Ui.plain(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.topBar(this, "✨  Shaders", this::finish, "Save", this::save));
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_XY);
        int w = getResources().getDisplayMetrics().widthPixels;
        root.addView(preview, new LinearLayout.LayoutParams(-1, w * 10 / 16));
        LinearLayout dn = Ui.row(this);
        dn.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        dn.addView(Ui.chips(this, new String[]{"☀ Day", "🌙 Night"}, 0, i -> { night = i == 1; draw(); }));
        root.addView(dn);
        ScrollView sv = new ScrollView(this);
        controls = Ui.column(this);
        sv.addView(controls);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(Ui.insets(root));
        build();
        draw();
    }

    private static void readRgb(JSONArray a, float[] out) {
        if (a == null) return;
        for (int k = 0; k < 3; k++) out[k] = (float) Math.max(0, Math.min(2, a.optDouble(k, out[k])));
    }

    private void build() {
        controls.removeAllViews();
        EditText n = Ui.field(this, controls, "Shader name (shown in VoxelCraft video settings)", name, false);
        n.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable s) { name = s.toString(); }
        });
        controls.addView(Ui.section(this, "Presets"));
        String[] names = new String[PRESETS.length];
        for (int i = 0; i < names.length; i++) names[i] = (String) PRESETS[i][0];
        controls.addView(Ui.chips(this, names, -1, i -> {
            System.arraycopy((float[]) PRESETS[i][1], 0, v, 0, 6);
            System.arraycopy((float[]) PRESETS[i][2], 0, shade, 0, 3);
            System.arraycopy((float[]) PRESETS[i][3], 0, fogTint, 0, 3);
            build();
            draw();
        }));
        controls.addView(Ui.section(this, "Look"));
        for (int i = 0; i < 6; i++) {
            int k = i;
            slider(LABELS[i], MIN[i], MAX[i], v[i], x -> { v[k] = x; draw(); });
        }
        controls.addView(Ui.section(this, "Shade colour (out of the sun)"));
        String[] rgb = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) { int k = i; slider(rgb[i], 0.5f, 1.4f, shade[i], x -> { shade[k] = x; draw(); }); }
        controls.addView(Ui.section(this, "Fog colour"));
        for (int i = 0; i < 3; i++) { int k = i; slider(rgb[i], 0.5f, 1.5f, fogTint[i], x -> { fogTint[k] = x; draw(); }); }

        controls.addView(Ui.section(this, "Advanced"));
        File fsh = new File(dir, "world.fsh");
        controls.addView(Ui.listCard(this, "⌨", fsh.exists() ? "Custom GLSL: world.fsh" : "Write your own GLSL",
                fsh.exists() ? "On — tap to edit. Numbers above still apply as uniforms." : "Starts from the Vibrant shader's code (GLSL ES 3.00)", x -> editGlsl()));
        if (fsh.exists()) controls.addView(Ui.button(this, "Turn custom GLSL off", Ui.CARD2, x -> {
            fsh.renameTo(new File(dir, "world.fsh.off"));
            build();
        }));
        controls.addView(Ui.listCard(this, "📖", "Shader guide", "What world.fsh receives and the number ranges", x ->
                new Sheet(this).setTitle("Shader guide").setMessage(asset("shader_guide.txt")).setNegativeButton("Close", null).show()));
        TextView note = Ui.text(this, "The preview runs the same maths as the game's Vibrant shader on a test scene. Shadows and real textures show in the game.", 12, Ui.DIM);
        note.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        controls.addView(note);
        controls.addView(Ui.button(this, "Remove shaders from this add-on", Ui.CARD2, x ->
                new Sheet(this).setTitle("Remove shaders?").setMessage("Deletes the shaders folder of this add-on.")
                        .setPositiveButton("Delete", (d, w) -> { Project.deleteTree(dir); finish(); }).setNegativeButton("Cancel", null).show()));
    }

    interface F { void set(float x); }

    private void slider(String label, float min, float max, float value, F on) {
        LinearLayout r = Ui.row(this);
        TextView l = Ui.text(this, label, 14, Ui.TEXT);
        r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView val = Ui.text(this, String.format(java.util.Locale.US, "%.2f", value), 14, Ui.GREEN);
        val.setTypeface(Typeface.MONOSPACE);
        r.addView(val);
        r.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        controls.addView(r);
        SeekBar s = new SeekBar(this);
        s.setMax(1000);
        s.setProgress(Math.round((value - min) / (max - min) * 1000));
        int[][] st = {{}};
        s.setProgressTintList(new android.content.res.ColorStateList(st, new int[]{Ui.GREEN}));
        s.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{Ui.GREEN}));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) {
                float x = min + (max - min) * p / 1000f;
                val.setText(String.format(java.util.Locale.US, "%.2f", x));
                if (user) on.set(x);
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        controls.addView(s);
    }

    private String asset(String n) {
        try (InputStream in = getAssets().open(n)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int r;
            while ((r = in.read(b)) > 0) o.write(b, 0, r);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private void editGlsl() {
        File f = new File(dir, "world.fsh"), off = new File(dir, "world.fsh.off");
        String text = f.exists() ? read(f) : off.exists() ? read(off) : asset("vibrant_world.fsh");
        LinearLayout box = Ui.column(this);
        EditText e = new EditText(this);
        e.setText(text);
        e.setTypeface(Typeface.MONOSPACE);
        e.setTextSize(11);
        e.setTextColor(Ui.TEXT);
        e.setHorizontallyScrolling(true);
        e.setGravity(Gravity.TOP);
        e.setBackground(Ui.round(this, Ui.CARD, 12, Ui.LINE));
        e.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        box.addView(e);
        new Sheet(this).setTitle("world.fsh").setView(box)
                .setNeutralButton("Reset", (d, w) -> { f.delete(); off.delete(); editGlsl(); })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String s = e.getText().toString();
                    String problem = checkGlsl(s);
                    if (problem != null) { Toast.makeText(this, problem, Toast.LENGTH_LONG).show(); return; }
                    dir.mkdirs();
                    write(f, s);
                    off.delete();
                    build();
                    Toast.makeText(this, "Saved world.fsh — test it in VoxelCraft (Enhanced graphics).", Toast.LENGTH_LONG).show();
                }).show();
    }

    /** Light checks; the real compile happens in the game, which falls back to Vibrant on errors. */
    static String checkGlsl(String s) {
        if (!s.trim().startsWith("#version 300 es")) return "The first line must be #version 300 es";
        if (!s.contains("o_color")) return "The shader must write out vec4 o_color";
        if (!s.contains("void main")) return "There is no void main()";
        int depth = 0;
        for (char c : s.toCharArray()) { if (c == '{') depth++; else if (c == '}') depth--; if (depth < 0) break; }
        if (depth != 0) return "The { } braces do not match";
        if (s.contains("gl_FragColor") || s.contains("texture2D(")) return "Desktop GLSL (gl_FragColor, texture2D) does not run on phones: use o_color and texture()";
        return null;
    }

    private static String read(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void write(File f, String s) {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
    }

    private void save() {
        try {
            JSONObject j = new JSONObject().put("name", name.trim().isEmpty() ? "Shader" : name.trim());
            for (int i = 0; i < 6; i++) j.put(KEYS[i], Math.round(v[i] * 100) / 100.0);
            JSONArray s = new JSONArray(), f = new JSONArray();
            for (int k = 0; k < 3; k++) { s.put(Math.round(shade[k] * 100) / 100.0); f.put(Math.round(fogTint[k] * 100) / 100.0); }
            j.put("shade", s).put("fog_tint", f);
            Project.write(new File(dir, "shader.json"), j);
            File guide = new File(dir, "README.txt");
            if (!guide.exists()) write(guide, asset("shader_guide.txt"));
            Toast.makeText(this, "Saved. In VoxelCraft pick it under Video → Enhanced.", Toast.LENGTH_LONG).show();
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ preview
    private static final int W = 192, H = 120;

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static int noise(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0xFF;
    }

    /** Builds a small voxel test scene: per pixel colour, sky light, lamp light and distance. */
    private void draw() {
        int[] out = new int[W * H];
        float[] fog = night ? new float[]{0.06f, 0.07f, 0.14f} : new float[]{0.62f, 0.78f, 0.95f};
        float bright = night ? 0.22f : 1.0f;
        int px = 6;  // block size in pixels
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                float r, g, bl, light = 1, lamp = 0, dist;
                boolean sky = false;
                // far hills, mid hills, near ground (distances 60, 30, 6)
                int farTop = 52 + (int) (6 * Math.sin(x * 0.05));
                int midTop = 66 + (int) (8 * Math.sin(x * 0.035 + 1.7));
                int nearTop = 86 - ((x / px) % 7 == 3 ? px : 0) - (x > 120 && x < 160 ? px * 2 : 0);
                int n = noise(x / 2, y / 2);
                if (y >= nearTop) {
                    dist = 6 + (y - nearTop) * 0.05f;
                    int by = (y - nearTop) / px;
                    boolean grassTop = by == 0;
                    if (grassTop) { r = 0.38f; g = 0.66f; bl = 0.27f; } else if (by < 3) { r = 0.52f; g = 0.36f; bl = 0.23f; } else { r = 0.5f; g = 0.5f; bl = 0.52f; }
                    float var = 0.9f + n / 255f * 0.2f;
                    r *= var; g *= var; bl *= var;
                    if (x % px == 0 || (y - nearTop) % px == 0) { r *= 0.85f; g *= 0.85f; bl *= 0.85f; }
                    // under the tree: shade
                    if (x > 24 && x < 62) light = 0.45f;
                    if (by >= 3) light = Math.min(light, 0.3f);
                } else if (y >= midTop) {
                    dist = 30; r = 0.33f; g = 0.58f; bl = 0.28f;
                    float var = 0.9f + n / 255f * 0.15f;
                    r *= var; g *= var; bl *= var;
                } else if (y >= farTop) {
                    dist = 62; r = 0.36f; g = 0.55f; bl = 0.34f;
                } else {
                    sky = true; dist = 0;
                    float t = y / (float) farTop;
                    r = night ? 0.02f + t * 0.06f : 0.35f + t * 0.3f;
                    g = night ? 0.03f + t * 0.06f : 0.55f + t * 0.25f;
                    bl = night ? 0.09f + t * 0.08f : 0.9f + t * 0.05f;
                    if (night && noise(x, y) > 252) { r = g = bl = 0.9f; }
                    if (!night) { float dx = x - 150, dy = y - 18; if (dx * dx + dy * dy < 64) { r = 1; g = 0.95f; bl = 0.7f; } }
                }
                // tree: trunk and leaves in front
                boolean trunk = x >= 40 && x < 46 && y >= nearTop - 30 && y < nearTop;
                boolean leaves = Math.pow((x - 43) / 22.0, 2) + Math.pow((y - (nearTop - 38)) / 13.0, 2) < 1;
                if (trunk) { r = 0.42f; g = 0.3f; bl = 0.18f; light = 0.55f; dist = 5; sky = false; }
                else if (leaves) { float var = 0.8f + n / 255f * 0.35f; r = 0.22f * var; g = 0.48f * var; bl = 0.2f * var; light = 0.7f; dist = 5; sky = false; }
                // lamp block on the ground at x 96..102
                boolean lampBlock = x >= 96 && x < 102 && y >= nearTop - px && y < nearTop;
                if (lampBlock) { r = 1; g = 0.85f; bl = 0.45f; lamp = 1; dist = 6; sky = false; }
                else if (!sky) {
                    float dx = x - 99, dy = y - (nearTop - 3);
                    float dd = (float) Math.sqrt(dx * dx + dy * dy);
                    lamp = Math.max(0, 1 - dd / 42f) * (dist < 10 ? 1 : 0);
                }
                float cr, cg, cb;
                if (sky) { cr = r; cg = g; cb = bl; }
                else {
                    float sun = light * bright;
                    float t = smooth(0.25f, 0.9f, light);
                    float skr = sun * (shade[0] + (1 - shade[0]) * t), skg = sun * (shade[1] + (1 - shade[1]) * t), skb = sun * (shade[2] + (1 - shade[2]) * t);
                    float w = smooth(0.7f, 1.0f, light) * (night ? 0 : 1);
                    skr *= 1 + (v[2]) * w; skg *= 1 + v[2] * 0.35f * w; skb *= 1 - v[2] * 0.45f * w;
                    float lr = lamp, lg = lamp * 0.86f, lb = lamp * 0.62f;
                    float vl = night ? 0.15f : light;
                    cr = r * Math.max(skr, lr) + r * lr * v[4] * (1 - vl);
                    cg = g * Math.max(skg, lg) + g * lg * v[4] * (1 - vl);
                    cb = bl * Math.max(skb, lb) + bl * lb * v[4] * (1 - vl);
                    if (lampBlock) { cr = r; cg = g; cb = bl; }
                }
                float gray = cr * 0.299f + cg * 0.587f + cb * 0.114f;
                cr = gray + (cr - gray) * v[0]; cg = gray + (cg - gray) * v[0]; cb = gray + (cb - gray) * v[0];
                cr = (cr - 0.5f) * v[1] + 0.5f; cg = (cg - 0.5f) * v[1] + 0.5f; cb = (cb - 0.5f) * v[1] + 0.5f;
                cr = clamp(cr); cg = clamp(cg); cb = clamp(cb);
                if (!sky) {
                    float f = clamp((dist - 12) / (70 - 12) * v[5]);
                    f = f * f * (3 - 2 * f);
                    cr += (fog[0] * fogTint[0] - cr) * f; cg += (fog[1] * fogTint[1] - cg) * f; cb += (fog[2] * fogTint[2] - cb) * f;
                }
                float qx = x / (float) W - 0.5f, qy = y / (float) H - 0.5f;
                float vig = 1 - v[3] * (qx * qx + qy * qy) * 1.6f;
                out[y * W + x] = Color.rgb((int) (clamp(cr * vig) * 255), (int) (clamp(cg * vig) * 255), (int) (clamp(cb * vig) * 255));
            }
        Bitmap bm = Bitmap.createBitmap(out, W, H, Bitmap.Config.ARGB_8888);
        preview.setImageBitmap(bm);
    }

    private static float clamp(float x) { return Math.max(0, Math.min(1, x)); }
}
