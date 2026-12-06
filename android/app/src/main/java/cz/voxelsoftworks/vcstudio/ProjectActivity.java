package cz.voxelsoftworks.vcstudio;

import android.app.Activity;

import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** One add-on: a hub of sections (blocks, items, mobs, recipes, textures, models, problems, files, build). */
public class ProjectActivity extends Activity {
    private static final int PICK_PNG = 51;
    private Project p;
    private String section = "hub";
    private String query = "";
    private int filter;
    private LinearLayout body;
    private File browse;

    private static final String[] MOB_BASES = {"pig", "sheep", "cow", "chicken", "spider", "zombie", "slime", "villager"};
    private static final String[] TOOLS = {"pickaxe", "axe", "shovel", "(none)"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Project.open(new File(getIntent().getStringExtra("dir")));
        String s = getIntent().getStringExtra("section");
        if (s != null) section = s;
        if (getIntent().getBooleanExtra("add", false)) getIntent().putExtra("pendingAdd", true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        p = Project.open(p.dir);
        render();
        if (getIntent().getBooleanExtra("pendingAdd", false)) {
            getIntent().removeExtra("pendingAdd");
            addIn(section);
        }
    }

    @Override
    public void onBackPressed() {
        if (section.equals("files") && browse != null && !browse.equals(p.dir)) { browse = browse.getParentFile(); render(); }
        else if (!section.equals("hub")) go("hub");
        else super.onBackPressed();
    }

    private void go(String s) {
        section = s;
        query = "";
        filter = 0;
        browse = null;
        render();
    }

    private static final String[][] SECTIONS = {
            {"blocks", "🧱", "Blocks"}, {"items", "🗡", "Items"}, {"mobs", "🐷", "Mobs"},
            {"recipes", "⚒", "Recipes"}, {"textures", "🎨", "Textures"}, {"models", "🧊", "Models"},
            {"problems", "⚠", "Problems"}, {"convert", "🔁", "Convert"}, {"files", "📁", "Files"}, {"build", "📦", "Build"}};

    private String titleOf(String s) {
        for (String[] x : SECTIONS) if (x[0].equals(s)) return x[1] + "  " + x[2];
        return s.equals("details") ? "Details" : p.name();
    }

    private void render() {
        Ui.loadTheme(this);
        getWindow().setStatusBarColor(Ui.BAR);
        getWindow().setNavigationBarColor(Ui.BAR);
        LinearLayout root = Ui.plain(this);
        root.setBackgroundColor(Ui.BG);
        String action = section.equals("hub") ? "✎" : section.equals("problems") ? "↻" : null;
        root.addView(Ui.topBar(this, titleOf(section), this::onBackPressed, action, () -> { if (section.equals("hub")) go("details"); else render(); }));
        ScrollView sv = new ScrollView(this);
        body = Ui.column(this);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        String add = addLabel(section);
        if (add != null) {
            LinearLayout bar = Ui.row(this);
            bar.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));
            bar.addView(Ui.button(this, "+  " + add, Ui.GREEN, v -> addIn(section)), new LinearLayout.LayoutParams(-1, Ui.dp(this, 60)));
            root.addView(bar);
        }
        setContentView(Ui.insets(root));
        switch (section) {
            case "hub": hub(); break;
            case "details": details(); break;
            case "blocks": entries("blocks"); break;
            case "items": entries("items"); break;
            case "mobs": entries("mobs"); break;
            case "recipes": recipes(); break;
            case "textures": textures(); break;
            case "models": models(); break;
            case "problems": problems(); break;
            case "files": files(); break;
            case "convert": convert(); break;
            default: build();
        }
    }

    private String addLabel(String s) {
        switch (s) {
            case "blocks": return "Add block";
            case "items": return "Add item";
            case "mobs": return "Add mob";
            case "recipes": return "Add recipe";
            case "textures": return "Add texture";
            case "models": return "Add model";
            default: return null;
        }
    }

    private void addIn(String s) {
        switch (s) {
            case "blocks": case "items": case "mobs": edit(s, -1); break;
            case "recipes": addRecipe(); break;
            case "textures": addTexture(); break;
            case "models": addModel(); break;
            default:
        }
    }

    private void save() {
        try { p.save(); } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
    }

    // ------------------------------------------------------------ hub
    private int textureCount() {
        File[] t = new File(p.dir, "textures/mod").listFiles((d, n) -> n.endsWith(".png"));
        return t == null ? 0 : t.length;
    }

    private File[] modelFiles() {
        File[] m = new File(p.dir, "models").listFiles((d, n) -> n.endsWith(".obj") || n.endsWith(".glb"));
        if (m == null) return new File[0];
        Arrays.sort(m);
        return m;
    }

    private void hub() {
        LinearLayout head = Ui.row(this);
        TextView ic = Ui.text(this, "📦", 30, Ui.TEXT);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.round(this, Ui.CARD2, 14, 0));
        head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
        LinearLayout t = Ui.plain(this);
        t.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView n = Ui.text(this, p.name(), 20, Ui.TEXT);
        n.setTypeface(Typeface.DEFAULT_BOLD);
        t.addView(n);
        t.addView(Ui.text(this, p.namespace() + " · v" + p.manifest.optString("version", "1.0.0")
                + (p.manifest.optString("author").isEmpty() ? "" : " · " + p.manifest.optString("author")), 13, Ui.DIM));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(Ui.card(this, head));

        String check = Core.check(p.dir.getAbsolutePath());
        int errors = 0, warns = 0;
        for (String l : check.split("\n")) { if (l.startsWith("E ")) errors++; else if (l.startsWith("W ")) warns++; }
        String status = errors > 0 ? errors + " error" + (errors == 1 ? "" : "s") + " to fix" : warns > 0 ? "Ready · " + warns + " warning" + (warns == 1 ? "" : "s") : "Ready to build";
        LinearLayout st = Ui.listCard(this, errors > 0 ? "⚠" : "✅", status, errors > 0 ? "Tap to see the problems" : "Tap to build the .vcaddon", v -> go(errors_(check) ? "problems" : "build"));
        body.addView(st);

        body.addView(Ui.section(this, "Content"));
        body.addView(Ui.grid(this, 3,
                Ui.tile(this, "🧱", "Blocks", String.valueOf(p.blocks().length()), Ui.CARD, v -> go("blocks")),
                Ui.tile(this, "🗡", "Items", String.valueOf(p.items().length()), Ui.CARD, v -> go("items")),
                Ui.tile(this, "🐷", "Mobs", String.valueOf(p.mobs().length()), Ui.CARD, v -> go("mobs"))));
        body.addView(Ui.grid(this, 3,
                Ui.tile(this, "⚒", "Recipes", String.valueOf(p.recipeList().length() + p.smelting().length()), Ui.CARD, v -> go("recipes")),
                Ui.tile(this, "🎨", "Textures", String.valueOf(textureCount()), Ui.CARD, v -> go("textures")),
                Ui.tile(this, "🧊", "Models", String.valueOf(modelFiles().length), Ui.CARD, v -> go("models"))));
        boolean hasShader = new File(p.dir, "shaders/shader.json").exists();
        File[] bio = new File(p.dir, "biomes").listFiles((d, nm) -> nm.endsWith(".json"));
        body.addView(Ui.grid(this, 3,
                Ui.tile(this, "🌍", "Biomes", String.valueOf(bio == null ? 0 : bio.length), Ui.CARD, v -> startActivity(new Intent(this, BiomeActivity.class).putExtra("dir", p.dir.getAbsolutePath()))),
                Ui.tile(this, "✨", "Shaders", hasShader ? "on" : "none", Ui.CARD, v -> startActivity(new Intent(this, ShaderActivity.class).putExtra("dir", p.dir.getAbsolutePath()))),
                Ui.tile(this, "🔁", "Convert", "Bedrock · Java", Ui.CARD, v -> go("convert"))));
        body.addView(Ui.section(this, "Tools"));
        body.addView(Ui.grid(this, 2,
                Ui.tile(this, "⚠", "Problems", errors + " / " + warns, Ui.CARD, v -> go("problems")),
                Ui.tile(this, "📁", "Files", null, Ui.CARD, v -> go("files")),
                Ui.tile(this, "📦", "Build", null, Ui.CARD, v -> go("build")),
                Ui.tile(this, "✎", "Details", null, Ui.CARD, v -> go("details"))));
    }

    private static boolean errors_(String check) {
        for (String l : check.split("\n")) if (l.startsWith("E ")) return true;
        return false;
    }

    // ------------------------------------------------------------ details
    private void details() {
        LinearLayout f = Ui.plain(this);
        EditText name = Ui.field(this, f, "Add-on title", p.manifest.optString("name"), false);
        EditText ver = Ui.field(this, f, "Version", p.manifest.optString("version", "1.0.0"), false);
        EditText author = Ui.field(this, f, "Author", p.manifest.optString("author"), false);
        EditText desc = Ui.field(this, f, "Description", p.manifest.optString("description"), false);
        desc.setSingleLine(false);
        desc.setMinLines(2);
        f.addView(Ui.text(this, "Add-on code: " + p.namespace() + " (fixed, worlds remember it)", 13, Ui.DIM));
        f.addView(Ui.button(this, "Save", Ui.GREEN, v -> {
            try {
                p.manifest.put("name", name.getText().toString().trim());
                p.manifest.put("version", ver.getText().toString().trim());
                p.manifest.put("author", author.getText().toString().trim());
                p.manifest.put("description", desc.getText().toString().trim());
            } catch (JSONException ignored) {}
            save();
            toast("Saved");
            go("hub");
        }));
        body.addView(Ui.card(this, f));
    }

    // ------------------------------------------------------------ blocks / items / mobs
    private JSONArray arrOf(String kind) {
        return kind.equals("blocks") ? p.blocks() : kind.equals("items") ? p.items() : p.mobs();
    }

    private String texOf(JSONObject o) {
        String t = o.optString("texture");
        if (!t.isEmpty()) return t;
        JSONObject f = o.optJSONObject("textures");
        if (f != null) return f.optString("side", f.optString("top"));
        return "";
    }

    private Bitmap loadTex(String name) {
        if (name == null || name.isEmpty()) return null;
        File f = p.texture(name);
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    private ImageView thumb(String tex, int sizeDp) {
        ImageView img = new ImageView(this);
        img.setBackground(Ui.round(this, Ui.CARD2, 10, 0));
        int pad = Ui.dp(this, 6);
        img.setPadding(pad, pad, pad, pad);
        Bitmap bm = loadTex(tex);
        if (bm != null) img.setImageBitmap(Bitmap.createScaledBitmap(bm, bm.getWidth() * 8, bm.getHeight() * 8, false));
        img.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp)));
        return img;
    }

    private void entries(String kind) {
        JSONArray arr = arrOf(kind);
        String what = kind.equals("blocks") ? "blocks" : kind.equals("items") ? "items" : "mobs";
        body.addView(Ui.text(this, kind.equals("mobs") ? "Mobs use a VoxelCraft body (pig, sheep…) with your texture, health, spawn and drops."
                : kind.equals("blocks") ? "Blocks you can place, mine and craft." : "Items: materials, tools-to-be and food.", 14, Ui.DIM));
        if (arr.length() == 0) {
            body.addView(Ui.empty(this, kind.equals("blocks") ? "🧱" : kind.equals("items") ? "🗡" : "🐷",
                    "No " + what + " yet", "Tap the button below to add the first one.", null, null));
            return;
        }
        body.addView(Ui.search(this, "Name or id", query, s -> { query = s; listEntries(kind); }));
        LinearLayout list = Ui.plain(this);
        list.setTag("list");
        body.addView(list);
        listEntries(kind);
    }

    private void listEntries(String kind) {
        LinearLayout list = body.findViewWithTag("list");
        list.removeAllViews();
        JSONArray arr = arrOf(kind);
        String q = query.toLowerCase(Locale.ROOT);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (!q.isEmpty() && !o.optString("name").toLowerCase(Locale.ROOT).contains(q) && !o.optString("id").contains(q)) continue;
            int idx = i;
            LinearLayout r = Ui.row(this);
            r.addView(thumb(texOf(o), 52));
            LinearLayout c = Ui.plain(this);
            c.setPadding(Ui.dp(this, 14), 0, 0, 0);
            TextView t = Ui.text(this, o.optString("name", "?"), 17, Ui.TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            c.addView(t);
            c.addView(Ui.text(this, p.namespace() + ":" + o.optString("id"), 12, Ui.DIM));
            LinearLayout tags = Ui.row(this);
            tags.setPadding(0, Ui.dp(this, 4), 0, 0);
            for (String tag : tagsOf(kind, o)) {
                TextView b = Ui.badge(this, tag, Ui.GREEN);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(this, 6);
                tags.addView(b, lp);
            }
            c.addView(tags);
            r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout card = Ui.card(this, r);
            card.setOnClickListener(v -> edit(kind, idx));
            card.setOnLongClickListener(v -> {
                new Sheet(this).setTitle(o.optString("name")).setItems(new String[]{"Edit", "Duplicate", "Delete"}, (x, w) -> {
                    if (w == 0) edit(kind, idx);
                    else if (w == 1) {
                        try {
                            JSONObject c2 = new JSONObject(o.toString());
                            c2.put("id", o.optString("id") + "_copy");
                            c2.put("name", o.optString("name") + " Copy");
                            arr.put(c2);
                        } catch (JSONException ignored) {}
                        save(); render();
                    } else { arr.remove(idx); save(); render(); }
                }).show();
                return true;
            });
            list.addView(card);
        }
    }

    private List<String> tagsOf(String kind, JSONObject o) {
        List<String> t = new ArrayList<>();
        if (kind.equals("blocks")) {
            t.add("⛏ " + o.optDouble("hardness", 1));
            if (!o.optString("tool").isEmpty()) t.add(o.optString("tool"));
            if (o.optBoolean("light")) t.add("light");
            if (o.optJSONObject("textures") != null) t.add("3 faces");
            if (!o.optString("model").isEmpty()) t.add("model");
        } else if (kind.equals("items")) {
            if (o.optInt("food") > 0) t.add("🍖 " + o.optInt("food"));
            t.add("×" + o.optInt("stack", 64));
        } else {
            t.add(o.optString("base", "pig"));
            t.add("❤ " + o.optInt("health", 10));
            JSONArray d = o.optJSONArray("drops");
            if (d != null && d.length() > 0) t.add(d.length() + " drop" + (d.length() == 1 ? "" : "s"));
        }
        return t;
    }

    private String[] textureNames() {
        File[] t = new File(p.dir, "textures/mod").listFiles((d, n) -> n.endsWith(".png"));
        if (t == null) return new String[0];
        String[] n = new String[t.length];
        for (int i = 0; i < t.length; i++) n[i] = t[i].getName();
        Arrays.sort(n);
        return n;
    }

    /** A texture field: shows a preview and opens a picker (existing / paint new). */
    private TextView texField(LinearLayout parent, String label, String value, String suggested) {
        TextView l = Ui.text(this, label, 13, Ui.DIM);
        l.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 6)); l.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(l);
        TextView v = Ui.text(this, value.isEmpty() ? "(none) — tap to choose" : value, 15, Ui.TEXT);
        v.setPadding(Ui.dp(this, 16), Ui.dp(this, 15), Ui.dp(this, 16), Ui.dp(this, 15));
        v.setBackground(Ui.round(this, Ui.CARD, 12, Ui.LINE));
        v.setTag(value);
        v.setOnClickListener(x -> {
            String[] names = textureNames();
            String[] opts = new String[names.length + 2];
            opts[0] = "🖌 Paint a new texture";
            opts[1] = "(none)";
            System.arraycopy(names, 0, opts, 2, names.length);
            new Sheet(this).setTitle(label).setItems(opts, (d, w) -> {
                String pick;
                if (w == 0) {
                    pick = freeTex(suggested.isEmpty() ? "texture" : suggested);
                    startActivity(new Intent(this, PixelEditorActivity.class).putExtra("file", p.texture(pick).getAbsolutePath()));
                } else pick = w == 1 ? "" : opts[w];
                v.setTag(pick);
                v.setText(pick.isEmpty() ? "(none) — tap to choose" : pick);
            }).show();
        });
        parent.addView(v);
        return v;
    }

    private String freeTex(String base) {
        base = Importer.cleanId(base);
        String n = base + ".png";
        for (int i = 2; p.texture(n).exists(); i++) n = base + "_" + i + ".png";
        return n;
    }

    private String modelPick(LinearLayout parent, String value, TextView[] out) {
        TextView l = Ui.text(this, "3D model (optional)", 13, Ui.DIM);
        l.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 6)); l.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(l);
        TextView v = Ui.text(this, value.isEmpty() ? "(none)" : value, 15, Ui.TEXT);
        v.setPadding(Ui.dp(this, 16), Ui.dp(this, 15), Ui.dp(this, 16), Ui.dp(this, 15));
        v.setBackground(Ui.round(this, Ui.CARD, 12, Ui.LINE));
        v.setTag(value);
        v.setOnClickListener(x -> {
            File[] m = modelFiles();
            String[] opts = new String[m.length + 1];
            opts[0] = "(none)";
            for (int i = 0; i < m.length; i++) opts[i + 1] = m[i].getName();
            new Sheet(this).setTitle("Model").setItems(opts, (d, w) -> {
                String pick = w == 0 ? "" : opts[w];
                v.setTag(pick);
                v.setText(w == 0 ? "(none)" : pick);
            }).show();
        });
        parent.addView(v);
        out[0] = v;
        return value;
    }

    private void edit(String kind, int idx) {
        JSONArray arr = arrOf(kind);
        JSONObject o = idx >= 0 ? arr.optJSONObject(idx) : new JSONObject();
        boolean isNew = idx < 0;
        String defId = kind.equals("blocks") ? "new_block" : kind.equals("items") ? "new_item" : "new_mob";
        if (isNew) defId = uniqueId(defId);
        LinearLayout f = Ui.column(this);
        EditText name = Ui.field(this, f, "Name", o.optString("name", kind.equals("blocks") ? "New Block" : kind.equals("items") ? "New Item" : "New Mob"), false);
        EditText id = Ui.field(this, f, "Id (a-z, 0-9, _)", o.optString("id", defId), false);
        if (!isNew) f.addView(Ui.text(this, "⚠ Changing the id of a block that is already in worlds makes it a new block.", 12, Ui.GOLD));
        String sugg = o.optString("id", defId);
        TextView[] model = new TextView[1];

        if (kind.equals("blocks")) {
            JSONObject faces = o.optJSONObject("textures");
            android.widget.CompoundButton perFace = Ui.check(this, f, "Different top / side / bottom", faces != null);
            TextView all = texField(f, "Texture", o.optString("texture"), sugg);
            TextView top = texField(f, "Top", faces != null ? faces.optString("top") : "", sugg + "_top");
            TextView side = texField(f, "Side", faces != null ? faces.optString("side") : "", sugg + "_side");
            TextView bottom = texField(f, "Bottom", faces != null ? faces.optString("bottom") : "", sugg + "_bottom");
            Runnable vis = () -> {
                boolean pf = perFace.isChecked();
                int a = pf ? View.GONE : View.VISIBLE, b = pf ? View.VISIBLE : View.GONE;
                for (TextView t : new TextView[]{all}) { t.setVisibility(a); ((View) labelOf(f, t)).setVisibility(a); }
                for (TextView t : new TextView[]{top, side, bottom}) { t.setVisibility(b); ((View) labelOf(f, t)).setVisibility(b); }
            };
            perFace.setOnCheckedChangeListener((c, ch) -> vis.run());
            vis.run();
            EditText hard = Ui.field(this, f, "Hardness (0 = instant, 50 = very hard)", String.valueOf(o.optDouble("hardness", 1.5)), true);
            final int[] tool = {Math.max(0, Arrays.asList(TOOLS).indexOf(o.optString("tool", "pickaxe").isEmpty() ? "(none)" : o.optString("tool", "pickaxe")))};
            TextView toolV = choice(f, "Best tool", TOOLS, tool);
            android.widget.CompoundButton light = Ui.check(this, f, "Gives light", o.optBoolean("light", false));
            android.widget.CompoundButton trans = Ui.check(this, f, "Transparent (glass, leaves)", o.optBoolean("transparent", false));
            EditText drop = Ui.field(this, f, "Drops (item id, empty = itself)", o.optString("drop"), false);
            modelPick(f, o.optString("model"), model);
            dialog(kind, isNew ? "New block" : "Edit block", f, () -> {
                o.put("name", name.getText().toString().trim());
                o.put("id", Importer.cleanId(id.getText().toString()));
                if (perFace.isChecked()) {
                    o.remove("texture");
                    o.put("textures", new JSONObject().put("top", top.getTag()).put("side", side.getTag()).put("bottom", bottom.getTag()));
                } else { o.remove("textures"); o.put("texture", all.getTag()); }
                o.put("hardness", num(hard, 1.5));
                o.put("tool", TOOLS[tool[0]].equals("(none)") ? "" : TOOLS[tool[0]]);
                o.put("light", light.isChecked());
                o.put("transparent", trans.isChecked());
                putOpt(o, "drop", drop.getText().toString().trim());
                putOpt(o, "model", (String) model[0].getTag());
                if (toolV == null) o.remove("tool");
            }, o, isNew, arr, idx);
        } else if (kind.equals("items")) {
            TextView tex = texField(f, "Texture", o.optString("texture"), sugg);
            EditText stack = Ui.field(this, f, "Max stack (1–64)", String.valueOf(o.optInt("stack", 64)), true);
            android.widget.CompoundButton food = Ui.check(this, f, "Food", o.optInt("food") > 0);
            EditText hunger = Ui.field(this, f, "Hunger restored", String.valueOf(Math.max(1, o.optInt("food", 4))), true);
            dialog(kind, isNew ? "New item" : "Edit item", f, () -> {
                o.put("name", name.getText().toString().trim());
                o.put("id", Importer.cleanId(id.getText().toString()));
                o.put("texture", tex.getTag());
                o.put("stack", (int) Math.max(1, Math.min(64, num(stack, 64))));
                if (food.isChecked()) o.put("food", (int) Math.max(1, num(hunger, 4))); else o.remove("food");
            }, o, isNew, arr, idx);
        } else {
            final int[] base = {Math.max(0, Arrays.asList(MOB_BASES).indexOf(o.optString("base", "pig")))};
            choice(f, "Body and behaviour", MOB_BASES, base);
            TextView tex = texField(f, "Skin texture", o.optString("texture"), sugg + "_skin");
            TextView face = texField(f, "Face texture (optional)", o.optString("face"), sugg + "_face");
            EditText hp = Ui.field(this, f, "Health (1–1024)", String.valueOf(o.optInt("health", 10)), true);
            EditText spawn = Ui.field(this, f, "Spawn chance (0–1)", String.valueOf(o.optDouble("spawn", 0.1)), true);
            JSONArray drops = o.optJSONArray("drops");
            StringBuilder ds = new StringBuilder();
            if (drops != null) for (int i = 0; i < drops.length(); i++) {
                JSONObject d = drops.optJSONObject(i);
                if (d == null) continue;
                if (ds.length() > 0) ds.append(", ");
                ds.append(d.optString("item")).append('×').append(d.optInt("count", 1));
            }
            EditText dr = Ui.field(this, f, "Drops (item×count, comma separated)", ds.toString(), false);
            modelPick(f, o.optString("model"), model);
            dialog(kind, isNew ? "New mob" : "Edit mob", f, () -> {
                o.put("name", name.getText().toString().trim());
                o.put("id", Importer.cleanId(id.getText().toString()));
                o.put("base", MOB_BASES[base[0]]);
                o.put("texture", tex.getTag());
                putOpt(o, "face", (String) face.getTag());
                o.put("health", (int) Math.max(1, Math.min(1024, num(hp, 10))));
                o.put("spawn", Math.max(0, Math.min(1, num(spawn, 0.1))));
                JSONArray nd = new JSONArray();
                for (String part : dr.getText().toString().split(",")) {
                    String s = part.trim();
                    if (s.isEmpty()) continue;
                    String[] kv = s.split("[×x*]", 2);
                    int c = 1;
                    try { if (kv.length == 2) c = Integer.parseInt(kv[1].trim()); } catch (Exception ignored) {}
                    nd.put(new JSONObject().put("item", kv[0].trim()).put("count", c));
                }
                o.put("drops", nd);
                putOpt(o, "model", (String) model[0].getTag());
            }, o, isNew, arr, idx);
        }
    }

    private static View labelOf(LinearLayout f, View v) {
        int i = f.indexOfChild(v);
        return i > 0 ? f.getChildAt(i - 1) : v;
    }

    private TextView choice(LinearLayout f, String label, String[] opts, int[] sel) {
        TextView l = Ui.text(this, label, 13, Ui.DIM);
        l.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 6)); l.setTypeface(Typeface.DEFAULT_BOLD);
        f.addView(l);
        TextView v = Ui.text(this, opts[sel[0]] + "  ▾", 15, Ui.TEXT);
        v.setPadding(Ui.dp(this, 16), Ui.dp(this, 15), Ui.dp(this, 16), Ui.dp(this, 15));
        v.setBackground(Ui.round(this, Ui.CARD, 12, Ui.LINE));
        v.setOnClickListener(x -> new Sheet(this).setTitle(label).setItems(opts, (d, w) -> { sel[0] = w; v.setText(opts[w] + "  ▾"); }).show());
        f.addView(v);
        return v;
    }

    private static void putOpt(JSONObject o, String k, String v) throws JSONException {
        if (v == null || v.isEmpty()) o.remove(k); else o.put(k, v);
    }

    private String uniqueId(String base) {
        java.util.Set<String> used = new java.util.HashSet<>();
        for (JSONArray a : new JSONArray[]{p.blocks(), p.items(), p.mobs()})
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) used.add(a.optJSONObject(i).optString("id"));
        String n = base;
        for (int i = 2; used.contains(n); i++) n = base + "_" + i;
        return n;
    }

    interface Apply { void run() throws Exception; }

    private void dialog(String kind, String title, LinearLayout f, Apply apply, JSONObject o, boolean isNew, JSONArray arr, int idx) {
        ScrollView s = new ScrollView(this);
        s.addView(f);
        Sheet b = new Sheet(this).setTitle(title).setView(s)
                .setPositiveButton("Save", (x, y) -> {
                    try {
                        apply.run();
                        if (o.optString("id").isEmpty()) { toast("The id cannot be empty."); return; }
                        if (isNew) arr.put(o);
                    } catch (Exception e) { toast(e.getMessage()); }
                    save();
                    render();
                })
                .setNegativeButton("Cancel", null);
        if (!isNew) b.setNeutralButton("Delete", (x, y) -> new Sheet(this).setTitle("Delete " + o.optString("name") + "?")
                .setPositiveButton("Delete", (q, w) -> { arr.remove(idx); save(); render(); }).setNegativeButton("Cancel", null).show());
        b.show();
    }

    private static double num(EditText e, double def) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return def; }
    }

    // ------------------------------------------------------------ recipes
    private void recipes() {
        JSONArray arr = p.recipeList(), sm = p.smelting();
        body.addView(Ui.chips(this, new String[]{"All", "Shaped", "Shapeless", "Smelting"}, filter, i -> { filter = i; render(); }));
        int shown = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r == null) continue;
            boolean shaped = !"shapeless".equals(r.optString("type"));
            if ((filter == 1 && !shaped) || (filter == 2 && shaped) || filter == 3) continue;
            int idx = i;
            LinearLayout c = Ui.plain(this);
            LinearLayout top = Ui.row(this);
            TextView t = Ui.text(this, "→ " + r.optString("result") + (r.optInt("count", 1) > 1 ? " ×" + r.optInt("count") : ""), 16, Ui.TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(Ui.badge(this, shaped ? "SHAPED" : "SHAPELESS", Ui.GREEN));
            c.addView(top);
            StringBuilder sb = new StringBuilder();
            if (shaped) {
                JSONArray pat = r.optJSONArray("pattern");
                if (pat != null) for (int k = 0; k < pat.length(); k++) sb.append("[").append(pad3(pat.optString(k))).append("]\n");
                JSONObject key = r.optJSONObject("key");
                if (key != null) for (java.util.Iterator<String> it = key.keys(); it.hasNext(); ) { String k = it.next(); sb.append(k).append(" = ").append(key.optString(k)).append('\n'); }
            } else {
                JSONArray ing = r.optJSONArray("ingredients");
                if (ing != null) for (int k = 0; k < ing.length(); k++) sb.append("• ").append(ing.optString(k)).append('\n');
            }
            TextView pt = Ui.text(this, sb.toString().trim(), 14, Ui.DIM);
            pt.setTypeface(Typeface.MONOSPACE);
            c.addView(pt);
            LinearLayout card = Ui.card(this, c);
            card.setOnClickListener(v -> { if (shaped) editShaped(idx); else editShapeless(idx); });
            card.setOnLongClickListener(v -> { confirmDelete("recipe", () -> arr.remove(idx)); return true; });
            body.addView(card);
            shown++;
        }
        if (filter == 0 || filter == 3) for (int i = 0; i < sm.length(); i++) {
            JSONObject r = sm.optJSONObject(i);
            if (r == null) continue;
            int idx = i;
            LinearLayout c = Ui.row(this);
            c.addView(Ui.text(this, "🔥 " + r.optString("input") + "  →  " + r.optString("output"), 15, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(Ui.badge(this, "SMELT", Ui.GOLD));
            LinearLayout card = Ui.card(this, c);
            card.setOnClickListener(v -> editSmelt(idx));
            card.setOnLongClickListener(v -> { confirmDelete("smelting recipe", () -> sm.remove(idx)); return true; });
            body.addView(card);
            shown++;
        }
        if (shown == 0) body.addView(Ui.empty(this, "⚒", "No recipes here", "Recipes let players craft or smelt your items.", null, null));
    }

    private static String pad3(String s) { StringBuilder b = new StringBuilder(s); while (b.length() < 3) b.append(' '); return b.toString().replace(' ', '·'); }

    private void confirmDelete(String what, Runnable r) {
        new Sheet(this).setTitle("Delete this " + what + "?").setPositiveButton("Delete", (x, y) -> { r.run(); save(); render(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void addRecipe() {
        new Sheet(this).setTitle("New recipe").setItems(new String[]{"Shaped (crafting grid)", "Shapeless (any order)", "Smelting (furnace)"},
                (d, w) -> { if (w == 0) editShaped(-1); else if (w == 1) editShapeless(-1); else editSmelt(-1); }).show();
    }

    private String[] itemRefs() {
        List<String> r = new ArrayList<>();
        for (JSONArray a : new JSONArray[]{p.items(), p.blocks()})
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) r.add(p.namespace() + ":" + a.optJSONObject(i).optString("id"));
        for (String v : new String[]{"stick", "planks", "cobblestone", "iron_ingot", "gold_ingot", "diamond", "coal", "wheat", "string", "glass"}) r.add(v);
        return r.toArray(new String[0]);
    }

    private EditText itemField(LinearLayout f, String label, String value) {
        EditText e = Ui.field(this, f, label, value, false);
        TextView pick = Ui.text(this, "Choose…", 13, Ui.GREEN);
        pick.setOnClickListener(v -> { String[] r = itemRefs(); new Sheet(this).setItems(r, (d, w) -> e.setText(r[w])).show(); });
        f.addView(pick);
        return e;
    }

    private void editShaped(int idx) {
        JSONArray arr = p.recipeList();
        JSONObject r = idx >= 0 ? arr.optJSONObject(idx) : new JSONObject();
        JSONArray pat = r.optJSONArray("pattern");
        String[] rows = {"", "", ""};
        if (pat != null) for (int k = 0; k < Math.min(3, pat.length()); k++) rows[k] = pat.optString(k);
        JSONObject key = r.optJSONObject("key");
        StringBuilder ks = new StringBuilder();
        if (key != null) for (java.util.Iterator<String> it = key.keys(); it.hasNext(); ) {
            String k = it.next();
            if (ks.length() > 0) ks.append(", ");
            ks.append(k).append('=').append(key.optString(k));
        }
        LinearLayout f = Ui.column(this);
        f.addView(Ui.text(this, "Up to 3 rows of up to 3 letters. A space is an empty slot.", 13, Ui.DIM));
        EditText r1 = Ui.field(this, f, "Row 1", rows[0], false);
        EditText r2 = Ui.field(this, f, "Row 2", rows[1], false);
        EditText r3 = Ui.field(this, f, "Row 3", rows[2], false);
        EditText keys = Ui.field(this, f, "Letters (G=" + p.namespace() + ":gem, S=stick)", ks.toString(), false);
        EditText item = itemField(f, "Result", r.optString("result", p.namespace() + ":"));
        EditText count = Ui.field(this, f, "Count", String.valueOf(r.optInt("count", 1)), true);
        recipeDialog("Shaped recipe", f, idx, arr, r, () -> {
            JSONArray np = new JSONArray();
            for (EditText e : new EditText[]{r1, r2, r3}) { String s = e.getText().toString(); if (!s.trim().isEmpty()) np.put(s.length() > 3 ? s.substring(0, 3) : s); }
            JSONObject nk = new JSONObject();
            for (String part : keys.getText().toString().split(",")) {
                String[] kv = part.split("=", 2);
                if (kv.length == 2 && kv[0].trim().length() == 1) nk.put(kv[0].trim(), kv[1].trim());
            }
            r.put("type", "shaped").put("pattern", np).put("key", nk).put("result", item.getText().toString().trim());
            int c = (int) num(count, 1);
            if (c > 1) r.put("count", c); else r.remove("count");
        });
    }

    private void editShapeless(int idx) {
        JSONArray arr = p.recipeList();
        JSONObject r = idx >= 0 ? arr.optJSONObject(idx) : new JSONObject();
        JSONArray ing = r.optJSONArray("ingredients");
        StringBuilder s = new StringBuilder();
        if (ing != null) for (int i = 0; i < ing.length(); i++) s.append(i > 0 ? ", " : "").append(ing.optString(i));
        LinearLayout f = Ui.column(this);
        EditText in = Ui.field(this, f, "Ingredients (comma separated, up to 9)", s.toString(), false);
        EditText item = itemField(f, "Result", r.optString("result", p.namespace() + ":"));
        EditText count = Ui.field(this, f, "Count", String.valueOf(r.optInt("count", 1)), true);
        recipeDialog("Shapeless recipe", f, idx, arr, r, () -> {
            JSONArray ni = new JSONArray();
            for (String x : in.getText().toString().split(",")) if (!x.trim().isEmpty()) ni.put(x.trim());
            r.put("type", "shapeless").put("ingredients", ni).put("result", item.getText().toString().trim());
            int c = (int) num(count, 1);
            if (c > 1) r.put("count", c); else r.remove("count");
        });
    }

    private void editSmelt(int idx) {
        JSONArray arr = p.smelting();
        JSONObject r = idx >= 0 ? arr.optJSONObject(idx) : new JSONObject();
        LinearLayout f = Ui.column(this);
        EditText in = itemField(f, "Input", r.optString("input"));
        EditText out = itemField(f, "Output", r.optString("output", p.namespace() + ":"));
        recipeDialog("Smelting", f, idx, arr, r, () -> r.put("input", in.getText().toString().trim()).put("output", out.getText().toString().trim()));
    }

    private void recipeDialog(String title, LinearLayout f, int idx, JSONArray arr, JSONObject r, Apply apply) {
        ScrollView s = new ScrollView(this);
        s.addView(f);
        new Sheet(this).setTitle(title).setView(s)
                .setPositiveButton("Save", (x, y) -> {
                    try { apply.run(); if (idx < 0) arr.put(r); } catch (Exception e) { toast(e.getMessage()); }
                    save();
                    render();
                }).setNegativeButton("Cancel", null).show();
    }

    // ------------------------------------------------------------ textures
    private void textures() {
        String[] names = textureNames();
        int unused = 0;
        for (String n : names) if (Textures.usedBy(p, n).isEmpty()) unused++;
        body.addView(Ui.text(this, names.length + " textures · " + unused + " unused · 16×16 recommended", 13, Ui.DIM));
        body.addView(Ui.chips(this, new String[]{"All", "Used", "Unused"}, filter, i -> { filter = i; render(); }));
        List<View> cards = new ArrayList<>();
        for (String n : names) {
            List<String> used = Textures.usedBy(p, n);
            if ((filter == 1 && used.isEmpty()) || (filter == 2 && !used.isEmpty())) continue;
            LinearLayout c = Ui.plain(this);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            c.setBackground(Ui.round(this, Ui.CARD, 14, Ui.LINE));
            ImageView img = thumb(n, 96);
            c.addView(img);
            TextView t = Ui.text(this, n.replace(".png", ""), 14, Ui.TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setSingleLine(true);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(t);
            BitmapFactory.Options op = new BitmapFactory.Options();
            op.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(p.texture(n).getAbsolutePath(), op);
            c.addView(Ui.text(this, op.outWidth + "×" + op.outHeight + " · " + (p.texture(n).length() + 99) / 100 / 10.0 + " KB", 12, Ui.DIM));
            c.addView(Ui.text(this, used.isEmpty() ? "Unused" : "Used by " + used.size(), 12, used.isEmpty() ? Ui.GOLD : Ui.GREEN));
            c.setOnClickListener(v -> startActivity(new Intent(this, PixelEditorActivity.class).putExtra("file", p.texture(n).getAbsolutePath())));
            c.setOnLongClickListener(v -> { textureMenu(n, used); return true; });
            cards.add(c);
        }
        if (cards.isEmpty()) body.addView(Ui.empty(this, "🎨", "No textures here", "Paint one, start from a pattern or import a PNG.", null, null));
        else body.addView(Ui.grid(this, 2, cards.toArray(new View[0])));
    }

    private void textureMenu(String n, List<String> used) {
        new Sheet(this).setTitle(n + (used.isEmpty() ? "" : "\nUsed by: " + String.join(", ", used)))
                .setItems(new String[]{"Edit", "Duplicate", "Delete"}, (d, w) -> {
                    if (w == 0) startActivity(new Intent(this, PixelEditorActivity.class).putExtra("file", p.texture(n).getAbsolutePath()));
                    else if (w == 1) { MainActivity.copyTree(p.texture(n), p.texture(freeTex(n.replace(".png", "") + "_copy"))); render(); }
                    else if (!used.isEmpty()) toast("Still used by " + String.join(", ", used) + ". Change those first.");
                    else confirmDelete("texture", () -> p.texture(n).delete());
                }).show();
    }

    private static final String[] PATTERNS = {"Plain", "Ore", "Gem", "Bricks", "Tiles", "Pillar", "Lamp", "Berries", "Pie", "Sandwich"};
    private static final int[] PATTERN_IDS = {Textures.PLAIN, Textures.ORE, Textures.GEM, Textures.BRICKS, Textures.TILES, Textures.PILLAR, Textures.LAMP, Textures.BERRIES, Textures.PIE, Textures.SANDWICH};
    private static final int[] PATTERN_COLORS = {0xFF62A846, 0xFF3FC8E0, 0xFFC8283C, 0xFFE0C890, 0xFF5A6070, 0xFFD8D8D0, 0xFFFFD666, 0xFF9650C8, 0xFFF08C28, 0xFF8C5F3C};

    private void addTexture() {
        new Sheet(this).setTitle("Add texture").setItems(new String[]{"🖌 Paint 16×16", "🖌 Paint 32×32", "✨ From a pattern", "🖼 Import PNG"}, (d, w) -> {
            if (w <= 1) askName("texture", n -> startActivity(new Intent(this, PixelEditorActivity.class)
                    .putExtra("file", p.texture(freeTex(n)).getAbsolutePath()).putExtra("size", w == 0 ? 16 : 32)));
            else if (w == 2) {
                new Sheet(this).setTitle("Pattern").setItems(PATTERNS, (x, pi) -> {
                    new Sheet(this).setTitle("Colour").setItems(new String[]{"Green", "Cyan", "Red", "Sand", "Slate", "White", "Gold", "Purple", "Orange", "Brown"}, (y, ci) -> {
                        askName(PATTERNS[pi].toLowerCase(Locale.ROOT), n -> {
                            try { Textures.paint(p, freeTex(n), PATTERN_IDS[pi], PATTERN_COLORS[ci]); } catch (Exception e) { toast(e.getMessage()); }
                            render();
                        });
                    }).show();
                }).show();
            } else {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(i, PICK_PNG);
            }
        }).show();
    }

    interface Named { void run(String n); }

    private void askName(String def, Named on) {
        LinearLayout f = Ui.column(this);
        EditText e = Ui.field(this, f, "File name (a-z, 0-9, _)", def, false);
        new Sheet(this).setTitle("Name").setView(f)
                .setPositiveButton("OK", (x, y) -> on.run(Importer.cleanId(e.getText().toString()))).setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int req, int code, Intent data) {
        super.onActivityResult(req, code, data);
        if (req == PICK_CONVERT && code == RESULT_OK && data != null && data.getData() != null) { importPack(data.getData()); return; }
        if (req != PICK_PNG || code != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try (InputStream in = getContentResolver().openInputStream(u)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) { toast("Not a picture."); return; }
            int max = Math.max(b.getWidth(), b.getHeight());
            if (max > 64) {
                int size = 16;
                b = Bitmap.createScaledBitmap(b, size, size, true);
                toast("Big picture scaled to 16×16. Pixel art looks best.");
            }
            String n = freeTex("imported");
            p.texture(n).getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(p.texture(n))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            toast("Added " + n);
            render();
        } catch (Exception e) {
            toast("Import failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ models
    private void models() {
        body.addView(Ui.text(this, "Box models for blocks and mobs. 16 px = one block. Saved as .obj with colours.", 13, Ui.DIM));
        File[] m = modelFiles();
        if (m.length == 0) {
            body.addView(Ui.empty(this, "🧊", "No models yet", "Build a 3D shape from boxes: a table, a lamp, a creature…", null, null));
            return;
        }
        for (File f : m) {
            String n = f.getName().replaceAll("\\.(obj|glb)$", "");
            int refs = 0;
            for (JSONArray a : new JSONArray[]{p.blocks(), p.mobs()})
                for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && f.getName().equals(a.optJSONObject(i).optString("model"))) refs++;
            boolean editable = ModelEditorActivity.srcOf(p.dir, n).exists();
            LinearLayout c = Ui.listCard(this, "🧊", n, (refs == 0 ? "Not used yet" : "Used by " + refs) + " · " + (f.getName().endsWith(".glb") ? "GLB" : "OBJ")
                    + (editable ? "" : " · imported"), v -> {
                if (f.getName().endsWith(".glb")) { toast("GLB models can be used but not edited here."); return; }
                if (!editable) new Sheet(this).setTitle("Imported model")
                        .setMessage("This model was not made in the studio. Editing starts a new box model with this name and replaces the file when you save.")
                        .setPositiveButton("Edit anyway", (x, y) -> openModel(n)).setNegativeButton("Cancel", null).show();
                else openModel(n);
            });
            int r = refs;
            c.setOnLongClickListener(v -> {
                if (r > 0) toast("Still used by " + r + ". Remove it there first.");
                else confirmDelete("model", () -> { f.delete(); new File(f.getParentFile(), n + ".mtl").delete(); ModelEditorActivity.srcOf(p.dir, n).delete(); });
                return true;
            });
            body.addView(c);
        }
    }

    private void addModel() {
        askName("model", n -> {
            if (new File(p.dir, "models/" + n + ".obj").exists()) { toast("A model with this name exists."); return; }
            openModel(n);
        });
    }

    private void openModel(String n) {
        startActivity(new Intent(this, ModelEditorActivity.class).putExtra("dir", p.dir.getAbsolutePath()).putExtra("name", n));
    }

    // ------------------------------------------------------------ problems
    private void problems() {
        String r = Core.check(p.dir.getAbsolutePath());
        List<String[]> all = new ArrayList<>();
        for (String l : r.split("\n")) {
            if (l.length() < 3) continue;
            String lvl = l.substring(0, 1);
            String rest = l.substring(2);
            int c = rest.indexOf(": ");
            all.add(new String[]{lvl, c > 0 ? rest.substring(0, c) : "", c > 0 ? rest.substring(c + 2) : rest});
        }
        int e = 0, w = 0;
        for (String[] x : all) if (x[0].equals("E")) e++; else w++;
        LinearLayout head = Ui.row(this);
        TextView ic = Ui.text(this, e > 0 ? "⚠" : "✅", 30, Ui.TEXT);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.round(this, Ui.CARD2, 30, 0));
        head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
        LinearLayout ht = Ui.plain(this);
        ht.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView h = Ui.text(this, e > 0 ? "Add-on has errors" : w > 0 ? "Ready, with warnings" : "No problems found", 19, Ui.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        ht.addView(h);
        ht.addView(Ui.text(this, all.size() + " findings", 13, Ui.DIM));
        head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(Ui.card(this, head));
        body.addView(Ui.grid(this, 2,
                Ui.tile(this, String.valueOf(e), "Errors", "must fix before build", Ui.CARD, v -> { filter = 1; render(); }),
                Ui.tile(this, String.valueOf(w), "Warnings", "good to fix", Ui.CARD, v -> { filter = 2; render(); })));
        body.addView(Ui.search(this, "Search problems", query, s -> { query = s; listProblems(all); }));
        body.addView(Ui.chips(this, new String[]{"All", "Errors", "Warnings"}, filter, i -> { filter = i; render(); }));
        LinearLayout list = Ui.plain(this);
        list.setTag("list");
        body.addView(list);
        listProblems(all);
    }

    private void listProblems(List<String[]> all) {
        LinearLayout list = body.findViewWithTag("list");
        list.removeAllViews();
        String q = query.toLowerCase(Locale.ROOT);
        int shown = 0;
        for (String[] x : all) {
            boolean err = x[0].equals("E");
            if ((filter == 1 && !err) || (filter == 2 && err)) continue;
            if (!q.isEmpty() && !(x[1] + " " + x[2]).toLowerCase(Locale.ROOT).contains(q)) continue;
            LinearLayout c = Ui.plain(this);
            LinearLayout top = Ui.row(this);
            top.addView(Ui.badge(this, err ? "ERROR" : "WARNING", err ? Ui.RED : Ui.GOLD));
            TextView where = Ui.text(this, "  " + x[1], 13, Ui.DIM);
            where.setTypeface(Typeface.MONOSPACE);
            top.addView(where);
            c.addView(top);
            TextView m = Ui.text(this, x[2], 15, Ui.TEXT);
            m.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(m);
            String target = x[1].startsWith("block") ? "blocks" : x[1].startsWith("item") ? "items" : x[1].startsWith("mob") ? "mobs"
                    : x[1].startsWith("recipe") || x[1].startsWith("smelt") ? "recipes" : x[1].startsWith("texture") ? "textures" : x[1].startsWith("manifest") ? "details" : null;
            if (target != null) c.addView(Ui.text(this, "Tap to open " + target, 12, Ui.GREEN));
            LinearLayout card = Ui.card(this, c);
            card.setBackground(Ui.round(this, Ui.CARD, 14, err ? Ui.RED : Ui.GOLD));
            if (target != null) card.setOnClickListener(v -> go(target));
            list.addView(card);
            shown++;
        }
        if (shown == 0) list.addView(Ui.empty(this, "✅", "All clear", all.isEmpty() ? "The add-on is ready to build." : "Nothing matches this filter.", null, null));
    }

    // ------------------------------------------------------------ files
    private void files() {
        if (browse == null) browse = p.dir;
        String rel = p.dir.toURI().relativize(browse.toURI()).getPath();
        body.addView(Ui.card(this, Ui.text(this, "📁 " + (rel.isEmpty() ? "Add-on" : "Add-on/" + rel), 15, Ui.TEXT)));
        File[] k = browse.listFiles();
        if (k == null) return;
        Arrays.sort(k, (a, b) -> a.isDirectory() != b.isDirectory() ? (a.isDirectory() ? -1 : 1) : a.getName().compareTo(b.getName()));
        for (File f : k) {
            String sub = f.isDirectory() ? "Folder" : "File · " + (f.length() < 1024 ? f.length() + " B" : f.length() / 1024 + " KB");
            body.addView(Ui.listCard(this, f.isDirectory() ? "📁" : f.getName().endsWith(".png") ? "🖼" : "📄", f.getName(), sub, v -> {
                if (f.isDirectory()) { browse = f; render(); }
                else if (f.getName().endsWith(".png")) startActivity(new Intent(this, PixelEditorActivity.class).putExtra("file", f.getAbsolutePath()));
                else editText(f);
            }));
        }
    }

    private void editText(File f) {
        if (f.length() > 200_000) { toast("File too big to edit here."); return; }
        String text;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            text = new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) { toast(e.getMessage()); return; }
        EditText e = new EditText(this);
        e.setText(text);
        e.setTypeface(Typeface.MONOSPACE);
        e.setTextSize(12);
        e.setTextColor(Ui.TEXT);
        e.setHorizontallyScrolling(true);
        e.setGravity(Gravity.TOP);
        new Sheet(this).setTitle(f.getName()).setView(e)
                .setPositiveButton("Save", (x, y) -> {
                    String s = e.getText().toString();
                    if (f.getName().endsWith(".json")) {
                        try { new JSONObject(s); } catch (JSONException ex) { toast("Not valid JSON: " + ex.getMessage()); return; }
                    }
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Exception ex) { toast(ex.getMessage()); }
                    p = Project.open(p.dir);
                    toast("Saved");
                }).setNegativeButton("Close", null).show();
    }


    // ------------------------------------------------------------ convert
    private static final int PICK_CONVERT = 61;

    private void convert() {
        body.addView(Ui.text(this, "Take this add-on to Minecraft, or bring Minecraft packs in. Only your own content is converted.", 14, Ui.DIM));
        body.addView(Ui.section(this, "Export"));
        body.addView(Ui.listCard(this, "🟩", "Minecraft Bedrock (.mcaddon)", "Items, blocks, recipes, mobs, loot, spawn rules, box models, names", v -> exportTo(true)));
        body.addView(Ui.listCard(this, "☕", "Minecraft Java (.zip)", "Mod resources: textures, models, blockstates, recipes, loot tables", v -> exportTo(false)));
        body.addView(Ui.listCard(this, "📦", "VoxelCraft (.vcaddon)", "The game's own format", v -> go("build")));
        body.addView(Ui.section(this, "Import"));
        body.addView(Ui.listCard(this, "📥", "Bedrock or Java pack", ".mcaddon, .mcpack, resource pack, datapack, mod .jar, shader pack — becomes a new add-on", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            startActivityForResult(i, PICK_CONVERT);
        }));
        body.addView(Ui.section(this, "What converts"));
        String[][] rows = {
                {"Blocks, items, recipes, textures", "✓", "✓", "✓"},
                {"Mobs (stats, drops, skin)", "✓", "✓", "skin, loot"},
                {"Box models", "✓", "✓", "✓"},
                {"Animations", "—", "—", "—"},
                {"Shaders", "—", "kept, retune", "—"},
                {"Biomes", "—", "—", "—"}};
        LinearLayout t = Ui.plain(this);
        LinearLayout h = Ui.row(this);
        for (String x : new String[]{"", "Bedrock", "Java in", "Java out"}) {
            TextView c = Ui.text(this, x, 12, Ui.GREEN);
            c.setTypeface(Typeface.DEFAULT_BOLD);
            h.addView(c, new LinearLayout.LayoutParams(0, -2, x.isEmpty() ? 2.2f : 1));
        }
        t.addView(h);
        for (String[] r : rows) {
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 6), 0, 0);
            for (int k = 0; k < 4; k++) row.addView(Ui.text(this, r[k], 13, k == 0 ? Ui.TEXT : r[k].equals("—") ? Ui.DIM : Ui.GREEN), new LinearLayout.LayoutParams(0, -2, k == 0 ? 2.2f : 1));
            t.addView(row);
        }
        body.addView(Ui.card(this, t));
    }

    private void exportTo(boolean bedrock) {
        save();
        String e = Core.check(p.dir.getAbsolutePath());
        if (errors_(e)) { toast("Fix the errors first."); go("problems"); return; }
        File tmp = new File(new File(getCacheDir(), "share"), p.namespace() + (bedrock ? ".mcaddon" : "_java.zip"));
        toast("Converting…");
        new Thread(() -> {
            String msg, where = null;
            try {
                Exporter.Result r = bedrock ? Exporter.bedrock(p, tmp) : Exporter.java(p, tmp);
                where = export(tmp);
                msg = "Saved to " + where + (r.notes.length() > 0 ? "\n\n" + r.notes : "");
            } catch (Exception ex) { msg = "Export failed: " + ex.getMessage(); }
            String m = msg;
            boolean ok = where != null;
            runOnUiThread(() -> {
                Sheet s = new Sheet(this).setTitle(ok ? (bedrock ? "Bedrock add-on ready" : "Java pack ready") : "Export").setMessage(m).setNegativeButton("Close", null);
                if (ok) s.setPositiveButton("Share", (x, y) -> shareFile(tmp));
                s.show();
            });
        }).start();
    }

    private void shareFile(File f) {
        Uri u = Uri.parse("content://" + getPackageName() + ".files/share/" + f.getName());
        Intent i = new Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share"));
    }

    private void importPack(Uri u) {
        String name = "imported";
        try (android.database.Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        String fname = name;
        toast("Importing " + fname + "…");
        new Thread(() -> {
            String msg;
            File d = null;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                Importer.Result r = Importer.run(in, fname, p.dir.getParentFile());
                d = r.dir;
                msg = r.summary();
            } catch (Exception e) { msg = "Import failed: " + e.getMessage(); }
            String m = msg;
            File dd = d;
            runOnUiThread(() -> {
                Sheet s = new Sheet(this).setTitle(dd != null ? "Imported as a new add-on" : "Import").setMessage(m).setNegativeButton("Close", null);
                if (dd != null) s.setPositiveButton("Open", (x, y) -> startActivity(new Intent(this, ProjectActivity.class).putExtra("dir", dd.getAbsolutePath()).putExtra("section", "problems")));
                s.show();
            });
        }).start();
    }

    // ------------------------------------------------------------ build
    private void build() {
        String c = Core.check(p.dir.getAbsolutePath());
        boolean err = errors_(c);
        LinearLayout info = Ui.plain(this);
        TextView h = Ui.text(this, p.name() + "  v" + p.manifest.optString("version", "1.0.0"), 18, Ui.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(h);
        info.addView(Ui.text(this, p.blocks().length() + " blocks · " + p.items().length() + " items · " + p.mobs().length() + " mobs · "
                + (p.recipeList().length() + p.smelting().length()) + " recipes · " + textureCount() + " textures · " + modelFiles().length + " models", 13, Ui.DIM));
        body.addView(Ui.card(this, info));
        TextView out = Ui.text(this, err ? "There are errors. Open Problems to fix them first." : "Everything checks out.", 15, err ? Ui.RED : Ui.GREEN);
        body.addView(Ui.card(this, out));
        if (err) body.addView(Ui.button(this, "Open Problems", Ui.CARD2, v -> go("problems")));
        body.addView(Ui.button(this, "📦  Build .vcaddon", Ui.GREEN, v -> {
            save();
            File tmp = new File(getCacheDir(), p.namespace() + ".vcaddon");
            String e = Core.build(p.dir.getAbsolutePath(), tmp.getAbsolutePath());
            if (!e.isEmpty()) { out.setText(e); out.setTextColor(Ui.RED); return; }
            try {
                String where = export(tmp);
                out.setText("✓ Built " + (tmp.length() / 1024 + 1) + " KB\n" + where + "\n\nIn VoxelCraft: Mods → Import, then pick this file.");
                out.setTextColor(Ui.GREEN);
            } catch (Exception ex) {
                out.setText("Export failed: " + ex.getMessage());
                out.setTextColor(Ui.RED);
            }
        }));
        body.addView(Ui.button(this, "▶  Open in VoxelCraft", Ui.GOLD, v -> openInGame()));
        body.addView(Ui.button(this, "↗  Share .vcaddon", Ui.CARD2, v -> share()));
    }

    /** Builds the add-on and lets the player pick the app to open it with (VoxelCraft installs it). */
    private void openInGame() {
        save();
        File dir = new File(getCacheDir(), "share");
        dir.mkdirs();
        File f = new File(dir, p.namespace() + ".vcaddon");
        String e = Core.build(p.dir.getAbsolutePath(), f.getAbsolutePath());
        if (!e.isEmpty()) { toast(e); go("problems"); return; }
        Uri u = Uri.parse("content://" + getPackageName() + ".files/share/" + f.getName());
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/x-vcaddon").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "Open " + p.name() + " in"));
        } catch (Exception ex) {
            toast("No app can open it. Install the newest VoxelCraft.");
        }
    }

    private void share() {
        File dir = new File(getCacheDir(), "share");
        dir.mkdirs();
        File f = new File(dir, p.namespace() + ".vcaddon");
        String e = Core.build(p.dir.getAbsolutePath(), f.getAbsolutePath());
        if (!e.isEmpty()) { toast(e); return; }
        Uri u = Uri.parse("content://" + getPackageName() + ".files/share/" + f.getName());
        Intent i = new Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share add-on"));
    }

    private String export(File src) throws Exception {
        String name = src.getName();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream");
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VoxelCraft");
            Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (u == null) throw new Exception("cannot create the file in Downloads");
            try (InputStream in = new FileInputStream(src); OutputStream o = getContentResolver().openOutputStream(u)) { copy(in, o); }
            return "Download/VoxelCraft/" + name;
        }
        File dst = new File(getExternalFilesDir(null), name);
        try (InputStream in = new FileInputStream(src); OutputStream o = new FileOutputStream(dst)) { copy(in, o); }
        return dst.getAbsolutePath();
    }

    private static void copy(InputStream in, OutputStream o) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
