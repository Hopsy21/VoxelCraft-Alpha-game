package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Biome maker: biomes/<id>.json in the game's format (climate, terrain, blocks, trees, plants, peaks),
 * with a live side view of the landscape and a climate map showing where the biome sits.
 */
public class BiomeActivity extends Activity {
    private File dir;
    private Project p;
    private JSONObject b;      // biome being edited, null = list
    private String fileName;
    private LinearLayout body;
    private Landscape view;
    private Climate climate;
    private long seed = 7;

    static final String[] VANILLA = {"grass", "dirt", "sand", "red_sand", "gravel", "stone", "cobblestone", "mossy_cobblestone",
            "clay", "snow", "snow_block", "ice", "sandstone", "deepstone", "hardened_stone", "obsidian", "glowstone", "wasteland_grass",
            "log", "spruce_log", "gray_log", "leaves", "spruce_leaves", "red_leaves", "air"};
    static final Map<String, Integer> COLORS = new HashMap<>();
    static {
        Object[][] c = {{"grass", 0xFF5FA845}, {"dirt", 0xFF86603E}, {"sand", 0xFFDCCB8C}, {"red_sand", 0xFFC0703C}, {"gravel", 0xFF8A8580},
                {"stone", 0xFF7C7C80}, {"cobblestone", 0xFF6E6E70}, {"mossy_cobblestone", 0xFF5E7454}, {"clay", 0xFF9AA0B0},
                {"snow", 0xFFF2F6FA}, {"snow_block", 0xFFEAF0F6}, {"ice", 0xFF9CC4F0}, {"sandstone", 0xFFD8C690}, {"deepstone", 0xFF44464E},
                {"hardened_stone", 0xFF5A5C64}, {"obsidian", 0xFF241C34}, {"glowstone", 0xFFF0D070}, {"wasteland_grass", 0xFF8A8A50},
                {"log", 0xFF6E5030}, {"spruce_log", 0xFF4A3420}, {"gray_log", 0xFF707070}, {"leaves", 0xFF3E8A34},
                {"spruce_leaves", 0xFF2E5E3A}, {"red_leaves", 0xFFB84A30}};
        for (Object[] x : c) COLORS.put((String) x[0], (Integer) x[1]);
    }

    /** The game's own biomes on the climate map: name, temperature, humidity. */
    static final Object[][] GAME_BIOMES = {{"Plains", 0.5, 0.35}, {"Forest", 0.45, 0.7}, {"Desert", 0.9, 0.1}, {"Mountains", 0.3, 0.4},
            {"Ocean", 0.5, 0.9}, {"Taiga", 0.2, 0.55}, {"Snow", 0.05, 0.4}, {"Savanna", 0.8, 0.3}};

    static final Object[][] PRESETS = {
            {"🌸 Blossom Meadow", "{\"climate\":{\"temperature\":0.55,\"humidity\":0.5},\"terrain\":{\"height\":67,\"variation\":4},\"blocks\":{\"surface\":\"grass\",\"filler\":\"dirt\",\"filler_depth\":3,\"beach\":\"sand\",\"underwater\":\"sand\"},\"trees\":{\"density\":0.01,\"trunk\":\"log\",\"leaves\":\"red_leaves\",\"shape\":\"oak\"},\"plants\":{\"grass\":0.3,\"flowers\":0.12}}"},
            {"🌲 Frost Pines", "{\"climate\":{\"temperature\":0.1,\"humidity\":0.55},\"terrain\":{\"height\":72,\"variation\":14},\"blocks\":{\"surface\":\"snow\",\"filler\":\"dirt\",\"filler_depth\":3,\"beach\":\"gravel\",\"underwater\":\"gravel\"},\"trees\":{\"density\":0.06,\"trunk\":\"spruce_log\",\"leaves\":\"spruce_leaves\",\"shape\":\"pine\"},\"plants\":{\"grass\":0.02,\"flowers\":0},\"freeze\":true,\"peaks\":{\"snow_height\":80}}"},
            {"🏜 Red Canyon", "{\"climate\":{\"temperature\":0.95,\"humidity\":0.05},\"terrain\":{\"height\":74,\"variation\":24},\"blocks\":{\"surface\":\"red_sand\",\"filler\":\"sandstone\",\"filler_depth\":6,\"beach\":\"red_sand\",\"underwater\":\"clay\"},\"trees\":{\"density\":0},\"plants\":{\"grass\":0,\"flowers\":0,\"cactus\":0.02}}"},
            {"⛰ Stone Peaks", "{\"climate\":{\"temperature\":0.3,\"humidity\":0.3},\"terrain\":{\"height\":90,\"variation\":40},\"blocks\":{\"surface\":\"grass\",\"filler\":\"stone\",\"filler_depth\":2,\"beach\":\"gravel\",\"underwater\":\"gravel\"},\"trees\":{\"density\":0.01,\"trunk\":\"spruce_log\",\"leaves\":\"spruce_leaves\",\"shape\":\"pine\"},\"plants\":{\"grass\":0.05},\"peaks\":{\"block\":\"hardened_stone\",\"height\":100,\"snow_height\":110}}"},
            {"🍄 Mossy Wilds", "{\"climate\":{\"temperature\":0.6,\"humidity\":0.85},\"terrain\":{\"height\":65,\"variation\":7},\"blocks\":{\"surface\":\"grass\",\"filler\":\"mossy_cobblestone\",\"filler_depth\":4,\"beach\":\"clay\",\"underwater\":\"clay\"},\"trees\":{\"density\":0.09,\"trunk\":\"log\",\"leaves\":\"leaves\"},\"plants\":{\"grass\":0.4,\"flowers\":0.02}}"},
            {"🏝 Sandy Isles", "{\"climate\":{\"temperature\":0.8,\"humidity\":0.75},\"terrain\":{\"height\":60,\"variation\":6},\"blocks\":{\"surface\":\"sand\",\"filler\":\"sand\",\"filler_depth\":4,\"beach\":\"sand\",\"underwater\":\"sand\"},\"trees\":{\"density\":0.008},\"plants\":{\"grass\":0.05,\"flowers\":0.01}}"},
    };

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        Ui.loadTheme(this);
        p = Project.open(new File(getIntent().getStringExtra("dir")));
        dir = new File(p.dir, "biomes");
        render();
    }

    @Override
    public void onBackPressed() {
        if (b != null) { b = null; render(); } else super.onBackPressed();
    }

    private void render() {
        LinearLayout root = Ui.plain(this);
        root.setBackgroundColor(Ui.BG);
        if (b == null) {
            root.addView(Ui.topBar(this, "🌍  Biomes", this::finish, null, null));
            ScrollView sv = new ScrollView(this);
            body = Ui.column(this);
            sv.addView(body);
            root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout bar = Ui.row(this);
            bar.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));
            bar.addView(Ui.button(this, "+  Add biome", Ui.GREEN, v -> addBiome()), new LinearLayout.LayoutParams(-1, Ui.dp(this, 60)));
            root.addView(bar);
            setContentView(Ui.insets(root));
            list();
        } else {
            root.addView(Ui.topBar(this, b.optString("name", "Biome"), this::onBackPressed, "Save", this::save));
            view = new Landscape(this);
            int w = getResources().getDisplayMetrics().widthPixels;
            root.addView(view, new LinearLayout.LayoutParams(-1, w * 9 / 16));
            ScrollView sv = new ScrollView(this);
            body = Ui.column(this);
            sv.addView(body);
            root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
            setContentView(Ui.insets(root));
            editor();
        }
    }

    // ------------------------------------------------------------ list
    private File[] files() {
        File[] f = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (f == null) return new File[0];
        Arrays.sort(f);
        return f;
    }

    private void list() {
        body.addView(Ui.text(this, "New biomes join the Overworld of new worlds. Old worlds keep their terrain.", 14, Ui.DIM));
        File[] f = files();
        if (f.length == 0) {
            body.addView(Ui.empty(this, "🌍", "No biomes yet", "Start from a preset or make one from scratch.", null, null));
            return;
        }
        for (File x : f) {
            JSONObject o = Project.read(x);
            JSONObject c = o.optJSONObject("climate");
            String sub = o.optString("id") + " · " + (c == null ? "" : String.format(Locale.US, "temp %.2f · wet %.2f", c.optDouble("temperature", 0.5), c.optDouble("humidity", 0.5)));
            LinearLayout card = Ui.listCard(this, "🌍", o.optString("name", x.getName()), sub, v -> open(x));
            card.setOnLongClickListener(v -> {
                new Sheet(this).setTitle(o.optString("name")).setItems(new String[]{"Edit", "Duplicate", "Delete"}, (d, w) -> {
                    if (w == 0) open(x);
                    else if (w == 1) {
                        try {
                            JSONObject c2 = new JSONObject(o.toString());
                            String id = freeId(o.optString("id") + "_copy");
                            c2.put("id", id).put("name", o.optString("name") + " Copy");
                            Project.write(new File(dir, id + ".json"), c2);
                        } catch (Exception ignored) {}
                        render();
                    } else new Sheet(this).setTitle("Delete " + o.optString("name") + "?")
                            .setPositiveButton("Delete", (q, r) -> { x.delete(); render(); }).setNegativeButton("Cancel", null).show();
                }).show();
                return true;
            });
            body.addView(card);
        }
    }

    private String freeId(String base) {
        base = Importer.cleanId(base);
        String n = base;
        for (int i = 2; new File(dir, n + ".json").exists(); i++) n = base + "_" + i;
        return n;
    }

    private void open(File f) {
        b = Project.read(f);
        fileName = f.getName();
        render();
    }

    private void addBiome() {
        String[] opts = new String[PRESETS.length + 1];
        opts[0] = "✏ Empty biome";
        for (int i = 0; i < PRESETS.length; i++) opts[i + 1] = (String) PRESETS[i][0];
        new Sheet(this).setTitle("New biome").setItems(opts, (d, w) -> {
            try {
                String base = w == 0 ? "new_biome" : ((String) PRESETS[w - 1][0]).substring(2).trim();
                b = w == 0 ? new JSONObject(PRESETS[0][1].toString()) : new JSONObject((String) PRESETS[w - 1][1]);
                String id = freeId(p.namespace() + "_" + base);
                b.put("id", id).put("name", base.equals("new_biome") ? "New Biome" : base);
                fileName = id + ".json";
                render();
            } catch (Exception e) { toast(e.getMessage()); }
        }).show();
    }

    // ------------------------------------------------------------ editor
    private JSONObject obj(String k) {
        JSONObject o = b.optJSONObject(k);
        if (o == null) { o = new JSONObject(); try { b.put(k, o); } catch (Exception ignored) {} }
        return o;
    }

    private void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (Exception ignored) {}
        if (view != null) view.invalidate();
        if (climate != null) climate.invalidate();
    }

    private void editor() {
        EditText name = Ui.field(this, body, "Name", b.optString("name"), false);
        name.addTextChangedListener(watch(s -> put(b, "name", s)));
        EditText id = Ui.field(this, body, "Id (a-z, 0-9, _)", b.optString("id"), false);
        id.addTextChangedListener(watch(s -> put(b, "id", Importer.cleanId(s))));
        LinearLayout tools = Ui.row(this);
        tools.addView(Ui.button(this, "🎲 New seed", Ui.CARD2, v -> { seed = System.nanoTime(); view.invalidate(); }), new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
        body.addView(tools);

        JSONObject c = obj("climate"), t = obj("terrain"), bl = obj("blocks"), tr = obj("trees"), pl = obj("plants"), pk = obj("peaks");
        body.addView(Ui.section(this, "Climate — where it appears"));
        climate = new Climate(this, c);
        body.addView(climate, new LinearLayout.LayoutParams(-1, Ui.dp(this, 200)));
        slider("Temperature (cold → hot)", 0, 1, c.optDouble("temperature", 0.5), x -> put(c, "temperature", r2(x)));
        slider("Humidity (dry → wet)", 0, 1, c.optDouble("humidity", 0.5), x -> put(c, "humidity", r2(x)));

        body.addView(Ui.section(this, "Terrain"));
        slider("Base height (sea is 62)", 40, 110, t.optDouble("height", 66), x -> put(t, "height", Math.round(x)));
        slider("Hilliness", 0, 60, t.optDouble("variation", 8), x -> put(t, "variation", Math.round(x)));

        body.addView(Ui.section(this, "Ground blocks"));
        blockPick("Surface", bl, "surface", "grass");
        blockPick("Under the surface", bl, "filler", "dirt");
        slider("Under-surface depth", 0, 20, bl.optDouble("filler_depth", 3), x -> put(bl, "filler_depth", Math.round(x)));
        blockPick("Beach", bl, "beach", "sand");
        blockPick("Sea floor", bl, "underwater", bl.optString("beach", "sand"));

        body.addView(Ui.section(this, "Trees"));
        slider("Tree density", 0, 0.15, tr.optDouble("density", 0), x -> put(tr, "density", r3(x)));
        String[] shapes = {"oak", "pine"};
        body.addView(Ui.chips(this, new String[]{"🌳 Round crown", "🌲 Pine"}, "pine".equals(tr.optString("shape")) ? 1 : 0, i -> { put(tr, "shape", shapes[i]); render(); }));
        blockPick("Trunk", tr, "trunk", "log");
        blockPick("Leaves", tr, "leaves", "leaves");

        body.addView(Ui.section(this, "Plants"));
        slider("Tall grass", 0, 0.6, pl.optDouble("grass", 0.12), x -> put(pl, "grass", r3(x)));
        slider("Flowers", 0, 0.2, pl.optDouble("flowers", 0.015), x -> put(pl, "flowers", r3(x)));
        slider("Cacti (on sand)", 0, 0.05, pl.optDouble("cactus", 0), x -> put(pl, "cactus", r3(x)));

        body.addView(Ui.section(this, "Cold and peaks"));
        android.widget.CompoundButton fr = Ui.check(this, body, "Sea freezes to ice", b.optBoolean("freeze"));
        fr.setOnCheckedChangeListener((v, ch) -> put(b, "freeze", ch));
        slider("Snow above height", 60, 128, pk.optDouble("snow_height", 128), x -> put(pk, "snow_height", Math.round(x)));
        blockPick("Peak block (high up)", pk, "block", "air");
        slider("Peak block above height", 60, 128, pk.optDouble("height", 128), x -> put(pk, "height", Math.round(x)));

        TextView note = Ui.text(this, "Blocks of this add-on can be used too. The preview is a sketch; the game adds caves, ores and structures.", 12, Ui.DIM);
        note.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 20));
        body.addView(note);
    }

    private static double r2(double x) { return Math.round(x * 100) / 100.0; }
    private static double r3(double x) { return Math.round(x * 1000) / 1000.0; }

    interface S { void on(String s); }

    private static android.text.TextWatcher watch(S s) {
        return new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(android.text.Editable e) { s.on(e.toString()); }
        };
    }

    interface D { void on(double x); }

    private void slider(String label, double min, double max, double value, D on) {
        LinearLayout r = Ui.row(this);
        r.addView(Ui.text(this, label, 14, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        TextView val = Ui.text(this, fmt(value, max), 14, Ui.GREEN);
        val.setTypeface(Typeface.MONOSPACE);
        r.addView(val);
        r.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        body.addView(r);
        SeekBar s = new SeekBar(this);
        s.setMax(1000);
        s.setProgress((int) Math.round((Math.max(min, Math.min(max, value)) - min) / (max - min) * 1000));
        int[][] st = {{}};
        s.setProgressTintList(new android.content.res.ColorStateList(st, new int[]{Ui.GREEN}));
        s.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{Ui.GREEN}));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int pr, boolean user) {
                double x = min + (max - min) * pr / 1000.0;
                val.setText(fmt(x, max));
                if (user) on.on(x);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        body.addView(s);
    }

    private static String fmt(double x, double max) {
        return max > 5 ? String.valueOf(Math.round(x)) : String.format(Locale.US, max < 0.3 ? "%.3f" : "%.2f", x);
    }

    private void blockPick(String label, JSONObject o, String key, String def) {
        TextView l = Ui.text(this, label, 13, Ui.DIM);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        l.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 6));
        body.addView(l);
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        r.setBackground(Ui.round(this, Ui.CARD, 12, Ui.LINE));
        View sw = new View(this);
        TextView t = Ui.text(this, "", 15, Ui.TEXT);
        Runnable upd = () -> {
            String v = o.optString(key, def);
            sw.setBackground(Ui.round(this, colorOf(v), 4, Ui.LINE));
            t.setText("   " + v + "  ▾");
        };
        upd.run();
        r.addView(sw, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        r.addView(t);
        r.setOnClickListener(v -> {
            List<String> all = new ArrayList<>(Arrays.asList(VANILLA));
            JSONArray own = p.blocks();
            for (int i = 0; i < own.length(); i++) if (own.optJSONObject(i) != null) all.add(p.namespace() + ":" + own.optJSONObject(i).optString("id"));
            String[] a = all.toArray(new String[0]);
            new Sheet(this).setTitle(label).setItems(a, (d, w) -> { put(o, key, a[w]); upd.run(); }).show();
        });
        body.addView(r);
    }

    private final Map<String, Integer> ownColors = new HashMap<>();

    /** Colour of a block for the preview: game blocks from a table, own blocks from their texture. */
    int colorOf(String key) {
        Integer c = COLORS.get(key);
        if (c != null) return c;
        if (key.equals("air")) return 0;
        if (ownColors.containsKey(key)) return ownColors.get(key);
        int col = 0xFFB040B0;
        String id = key.contains(":") ? key.substring(key.indexOf(':') + 1) : key;
        JSONArray own = p.blocks();
        for (int i = 0; i < own.length(); i++) {
            JSONObject o = own.optJSONObject(i);
            if (o == null || !id.equals(o.optString("id"))) continue;
            String tex = o.optString("texture");
            if (tex.isEmpty() && o.optJSONObject("textures") != null) tex = o.optJSONObject("textures").optString("top");
            Bitmap bm = BitmapFactory.decodeFile(p.texture(tex).getAbsolutePath());
            if (bm != null) col = Bitmap.createScaledBitmap(bm, 1, 1, true).getPixel(0, 0) | 0xFF000000;
        }
        ownColors.put(key, col);
        return col;
    }

    private void save() {
        try {
            String id = Importer.cleanId(b.optString("id", "biome"));
            b.put("id", id);
            File target = new File(dir, id + ".json");
            if (fileName != null && !fileName.equals(id + ".json")) new File(dir, fileName).delete();
            Project.write(target, b);
            toast("Saved biomes/" + id + ".json");
            b = null;
            render();
        } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ------------------------------------------------------------ previews
    private static double noise1(long seed, double x) {
        long i = (long) Math.floor(x);
        double f = x - i, u = f * f * (3 - 2 * f);
        return lerp(hash(seed, i), hash(seed, i + 1), u);
    }

    private static double hash(long seed, long i) {
        long h = i * 0x9E3779B97F4A7C15L + seed * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0x94D049BB133111EBL; h ^= h >>> 29;
        return (h & 0xFFFF) / 65535.0 * 2 - 1;
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** Side view: 96 columns of the biome around sea level. */
    private class Landscape extends View {
        private final Paint paint = new Paint();

        Landscape(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas cv) {
            if (b == null) return;
            JSONObject t = obj("terrain"), bl = obj("blocks"), tr = obj("trees"), pl = obj("plants"), pk = obj("peaks");
            int cols = 96, top = 128, bottom = 40, rows = top - bottom;
            float cw = getWidth() / (float) cols, ch = getHeight() / (float) rows;
            boolean warm = obj("climate").optDouble("temperature", 0.5) > 0.7;
            paint.setColor(warm ? 0xFF8EC4EE : 0xFF7FB2E6);
            cv.drawRect(0, 0, getWidth(), getHeight(), paint);
            double height = t.optDouble("height", 66), varia = t.optDouble("variation", 8);
            int sea = 62, depth = bl.optInt("filler_depth", 3);
            int snowH = pk.optInt("snow_height", 128), peakH = pk.optInt("height", 128);
            String peak = pk.optString("block", "air");
            int surface = colorOf(bl.optString("surface", "grass")), filler = colorOf(bl.optString("filler", "dirt"));
            int beach = colorOf(bl.optString("beach", "sand")), under = colorOf(bl.optString("underwater", bl.optString("beach", "sand")));
            int stone = COLORS.get("stone"), water = 0xCC3060C8;
            int[] h = new int[cols];
            java.util.Random rnd = new java.util.Random(seed);
            for (int x = 0; x < cols; x++) {
                double n = noise1(seed, x / 14.0) * 0.7 + noise1(seed + 9, x / 5.0) * 0.3;
                h[x] = (int) Math.round(height + n * varia);
            }
            for (int x = 0; x < cols; x++) {
                for (int y = bottom; y <= Math.max(h[x], sea); y++) {
                    int col;
                    if (y > h[x]) {
                        col = y == sea && b.optBoolean("freeze") ? COLORS.get("ice") : water;
                    } else {
                        boolean atBeach = h[x] <= sea + 1 && h[x] >= sea - 2;
                        if (y == h[x]) {
                            if (h[x] < sea - 2) col = under;
                            else if (atBeach) col = beach;
                            else if (!peak.equals("air") && y >= peakH) col = colorOf(peak);
                            else if (y >= snowH) col = COLORS.get("snow");
                            else col = surface;
                        } else if (y > h[x] - 1 - depth) col = h[x] < sea - 2 ? under : atBeach ? beach : (!peak.equals("air") && y >= peakH ? colorOf(peak) : filler);
                        else col = stone;
                    }
                    if (col == 0) continue;
                    paint.setColor(col);
                    float py = (top - y) * ch;
                    cv.drawRect(x * cw, py, (x + 1) * cw + 0.5f, py + ch + 0.5f, paint);
                }
            }
            // plants and trees on dry ground
            double trees = tr.optDouble("density", 0), grass = pl.optDouble("grass", 0.12), flowers = pl.optDouble("flowers", 0.015), cactus = pl.optDouble("cactus", 0);
            boolean pine = "pine".equals(tr.optString("shape"));
            int trunk = colorOf(tr.optString("trunk", "log")), leaves = colorOf(tr.optString("leaves", "leaves"));
            boolean grassy = bl.optString("surface", "grass").contains("grass");
            boolean sandy = bl.optString("surface", "").contains("sand");
            for (int x = 1; x < cols - 1; x++) {
                if (h[x] <= sea + 1) continue;
                double r = rnd.nextDouble();
                float gy = (top - h[x] - 1) * ch;
                if (r < trees * 6) {
                    int th = pine ? 6 : 4 + rnd.nextInt(2);
                    paint.setColor(trunk);
                    cv.drawRect(x * cw, gy - (th - 1) * ch, (x + 1) * cw, gy + ch, paint);
                    paint.setColor(leaves);
                    if (pine) for (int k = 0; k < 5; k++) {
                        int wdt = Math.max(0, 2 - k / 2);
                        float ly = gy - (th - 2 + k) * ch;
                        cv.drawRect((x - wdt) * cw, ly, (x + 1 + wdt) * cw, ly + ch, paint);
                    }
                    else {
                        float cy = gy - th * ch;
                        cv.drawRect((x - 2) * cw, cy, (x + 3) * cw, cy + 2 * ch, paint);
                        cv.drawRect((x - 1) * cw, cy - ch, (x + 2) * cw, cy, paint);
                    }
                    x += 2;
                } else if (sandy && r < trees * 6 + cactus * 8) {
                    paint.setColor(0xFF3C8A3C);
                    cv.drawRect(x * cw + cw * 0.15f, gy - 2 * ch, (x + 1) * cw - cw * 0.15f, gy + ch, paint);
                } else if (grassy && h[x] < snowH && r < trees * 6 + grass * 2) {
                    paint.setColor(r < trees * 6 + flowers * 4 ? (rnd.nextBoolean() ? 0xFFE84A5A : 0xFFF0D040) : 0xFF4E9A3A);
                    cv.drawRect(x * cw + cw * 0.3f, gy + ch * 0.4f, (x + 1) * cw - cw * 0.3f, gy + ch, paint);
                }
            }
            paint.setColor(0x99000000);
            paint.setTextSize(Ui.dp(getContext(), 11));
            cv.drawText("sea 62 · height " + (int) height + " · hills " + (int) varia, Ui.dp(getContext(), 8), getHeight() - Ui.dp(getContext(), 8), paint);
        }
    }

    /** Temperature × humidity map with the game's biomes; drag to move this biome. */
    private class Climate extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final JSONObject c;

        Climate(Context ctx, JSONObject c) { super(ctx); this.c = c; }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            for (int y = 0; y < h; y += 8)
                for (int x = 0; x < w; x += 8) {
                    float t = x / (float) w, hu = 1 - y / (float) h;
                    int r = (int) (60 + 150 * t), g = (int) (90 + 60 * hu), bb = (int) (170 - 120 * t + 60 * hu);
                    paint.setColor(Color.rgb(Math.min(255, r), Math.min(255, g), Math.max(0, Math.min(255, bb))));
                    cv.drawRect(x, y, x + 8, y + 8, paint);
                }
            paint.setTextSize(Ui.dp(getContext(), 11));
            for (Object[] gb : GAME_BIOMES) {
                float x = (float) ((double) gb[1] * w), y = (float) ((1 - (double) gb[2]) * h);
                paint.setColor(0x88000000);
                cv.drawCircle(x, y, Ui.dp(getContext(), 5), paint);
                paint.setColor(Color.WHITE);
                cv.drawText((String) gb[0], x + Ui.dp(getContext(), 7), y + Ui.dp(getContext(), 4), paint);
            }
            float x = (float) (c.optDouble("temperature", 0.5) * w), y = (float) ((1 - c.optDouble("humidity", 0.5)) * h);
            paint.setColor(Ui.GOLD);
            cv.drawCircle(x, y, Ui.dp(getContext(), 9), paint);
            paint.setColor(Color.BLACK);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            cv.drawText(b.optString("name", "You"), x + Ui.dp(getContext(), 12), y - Ui.dp(getContext(), 8), paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setColor(0xCCFFFFFF);
            cv.drawText("cold", 6, h - 6, paint);
            cv.drawText("hot", w - Ui.dp(getContext(), 24), h - 6, paint);
            cv.drawText("wet", 6, Ui.dp(getContext(), 14), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            double t = Math.max(0, Math.min(1, e.getX() / getWidth())), hu = Math.max(0, Math.min(1, 1 - e.getY() / getHeight()));
            put(c, "temperature", r2(t));
            put(c, "humidity", r2(hu));
            return true;
        }
    }
}
