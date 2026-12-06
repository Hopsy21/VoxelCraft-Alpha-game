package cz.voxelsoftworks.vcstudio;

import android.app.Activity;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Home, My add-ons, Templates, Settings. */
public class MainActivity extends Activity {
    static final String VERSION = "0.3.1";
    private static final int PICK_IMPORT = 41;
    private int tab;
    private String query = "";
    private LinearLayout content;
    private String pendingSection;

    static File projectsDir(Activity a) {
        File d = new File(a.getFilesDir(), "projects");
        d.mkdirs();
        return d;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) tab = b.getInt("tab");
        else takeShared(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        Ui.loadTheme(this);
        getWindow().setStatusBarColor(Ui.BAR);
        getWindow().setNavigationBarColor(Ui.BAR);
        LinearLayout root = Ui.plain(this);
        root.setBackgroundColor(Ui.BG);
        ScrollView sv = new ScrollView(this);
        content = Ui.column(this);
        sv.addView(content);
        String[] titles = {"VC Addon Studio", "My add-ons", "Templates", "Settings"};
        root.addView(Ui.topBar(this, titles[tab], null, null, null));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(Ui.bottomNav(this, new String[]{"⌂", "▤", "▦", "⚙"}, new String[]{"Home", "My add-ons", "Templates", "Settings"}, tab, i -> { tab = i; query = ""; render(); }));
        setContentView(Ui.insets(root));
        switch (tab) {
            case 0: home(); break;
            case 1: addons(); break;
            case 2: templates(); break;
            default: settings();
        }
    }

    // ------------------------------------------------------------ Home
    private void home() {
        LinearLayout hero = Ui.plain(this);
        hero.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        hero.setBackground(Ui.round(this, Ui.BAR, 18, 0));
        TextView k = Ui.text(this, "VOXELCRAFT ADD-ONS", 12, 0xFFB8D8A8);
        k.setLetterSpacing(0.1f);
        hero.addView(k);
        TextView h = Ui.text(this, "Build your own blocks, items, mobs and models", 21, 0xFFFFFFFF);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        hero.addView(h);
        int n = count();
        hero.addView(Ui.text(this, n == 0 ? "Start with a quick block below." : n + " add-on" + (n == 1 ? "" : "s") + " on this phone", 14, 0xFFD8E4D0));
        content.addView(hero);

        content.addView(Ui.section(this, "Quick start"));
        content.addView(Ui.grid(this, 3,
                Ui.tile(this, "🧱", "Block", null, Ui.CARD, v -> quick("blocks")),
                Ui.tile(this, "🗡", "Item", null, Ui.CARD, v -> quick("items")),
                Ui.tile(this, "🐷", "Mob", null, Ui.CARD, v -> quick("mobs"))));
        content.addView(Ui.grid(this, 3,
                Ui.tile(this, "🎨", "Texture", null, Ui.CARD, v -> quick("textures")),
                Ui.tile(this, "🧊", "Model", null, Ui.CARD, v -> quick("models")),
                Ui.tile(this, "⚒", "Recipe", null, Ui.CARD, v -> quick("recipes"))));

        content.addView(Ui.section(this, "Bring content in"));
        content.addView(Ui.listCard(this, "📥", "Import add-on", ".vcaddon, Bedrock .mcaddon/.mcpack, Java pack .zip", v -> pickImport()));

        content.addView(Ui.section(this, "Learn"));
        content.addView(Ui.listCard(this, "📗", "Your first add-on", "Guide · 4 steps", v -> guide()));
        content.addView(Ui.listCard(this, "🔁", "Converting Bedrock and Java", "What converts and what does not", v -> convertHelp()));
        content.addView(Ui.button(this, "+  Create add-on", Ui.GREEN, v -> newProject(null)));
    }

    private int count() {
        File[] d = projectsDir(this).listFiles(File::isDirectory);
        return d == null ? 0 : d.length;
    }

    /** Quick start: pick (or make) an add-on, then open the section ready to add. */
    private void quick(String section) {
        File[] dirs = projectsDir(this).listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) { pendingSection = section; newProject(null); return; }
        Arrays.sort(dirs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        String[] names = new String[dirs.length + 1];
        for (int i = 0; i < dirs.length; i++) names[i] = Project.open(dirs[i]).name();
        names[dirs.length] = "+ New add-on";
        new Sheet(this).setTitle("Add to which add-on?").setItems(names, (d, w) -> {
            if (w == dirs.length) { pendingSection = section; newProject(null); }
            else open(dirs[w], section, true);
        }).show();
    }

    private void open(File dir, String section, boolean add) {
        Intent i = new Intent(this, ProjectActivity.class).putExtra("dir", dir.getAbsolutePath());
        if (section != null) i.putExtra("section", section).putExtra("add", add);
        startActivity(i);
    }

    private void guide() {
        new Sheet(this).setTitle("Your first add-on").setMessage(
                "1. Create add-on: give it a name. The add-on code (namespace) keeps your blocks apart from other add-ons.\n\n" +
                "2. Textures: paint a 16×16 picture, or import a PNG.\n\n" +
                "3. Blocks / Items / Mobs: add one and pick the texture. Models: build a 3D shape from boxes.\n\n" +
                "4. Build: tap Check, then Build .vcaddon. The file goes to Download/VoxelCraft. In VoxelCraft open Mods → Import and pick it.")
                .setPositiveButton("Let's go", (d, w) -> newProject(null)).setNegativeButton("Close", null).show();
    }

    private void convertHelp() {
        new Sheet(this).setTitle("Bedrock and Java").setMessage(
                "Bedrock (.mcaddon, .mcpack, .zip)\n• Custom items: name, icon, stack size, food\n• Custom blocks: name, textures (all or top/side/bottom), mining time, light\n• Recipes: shaped, shapeless, furnace\n• Names from texts/en_US.lang\n\n" +
                "Java (resource pack or datapack .zip, mod .jar)\n• Textures from assets/<your namespace>/textures/block and /item become blocks and items\n• Recipes: crafting_shaped, crafting_shapeless, smelting\n• Mod code (.class) cannot be converted\n\n" +
                "Skipped on purpose: vanilla (minecraft:) textures and definitions. VoxelCraft has its own look. Convert only packs you made or may use.\n\n" +
                "After import, open Problems to see what needs fixing.")
                .setPositiveButton("Import now", (d, w) -> pickImport()).setNegativeButton("Close", null).show();
    }

    // ------------------------------------------------------------ My add-ons
    private void addons() {
        File[] dirs = projectsDir(this).listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            content.addView(Ui.empty(this, "🗂", "It's empty here for now", "Create your first add-on or import one.", "Create add-on", v -> newProject(null)));
            content.addView(Ui.button(this, "Import add-on", Ui.CARD2, v -> pickImport()));
            return;
        }
        content.addView(Ui.search(this, "Search add-ons", query, s -> { query = s; filterAddons(); }));
        LinearLayout list = Ui.plain(this);
        list.setTag("list");
        content.addView(list);
        content.addView(Ui.button(this, "+  Create add-on", Ui.GREEN, v -> newProject(null)));
        content.addView(Ui.button(this, "Import add-on", Ui.CARD2, v -> pickImport()));
        filterAddons();
    }

    private void filterAddons() {
        LinearLayout list = content.findViewWithTag("list");
        list.removeAllViews();
        File[] dirs = projectsDir(this).listFiles(File::isDirectory);
        if (dirs == null) return;
        Arrays.sort(dirs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        String q = query.toLowerCase(Locale.ROOT);
        for (File d : dirs) {
            Project p = Project.open(d);
            if (!q.isEmpty() && !p.name().toLowerCase(Locale.ROOT).contains(q) && !p.namespace().contains(q)) continue;
            String sub = p.namespace() + " · " + p.blocks().length() + " blocks · " + p.items().length() + " items · " + p.mobs().length() + " mobs";
            LinearLayout c = Ui.listCard(this, iconOf(p), p.name(), sub, v -> open(d, null, false));
            c.setOnLongClickListener(v -> {
                new Sheet(this).setTitle(p.name()).setItems(new String[]{"Open", "Duplicate", "Delete"}, (x, w) -> {
                    if (w == 0) open(d, null, false);
                    else if (w == 1) { copyTree(d, freeDir(d.getName() + "_copy")); filterAddons(); }
                    else new Sheet(this).setTitle("Delete " + p.name() + "?")
                                .setMessage("The project is deleted from this phone. Built .vcaddon files stay.")
                                .setPositiveButton("Delete", (y, z) -> { Project.deleteTree(d); Project.deleteTree(ModelEditorActivity.srcOf(d, "x").getParentFile()); render(); })
                                .setNegativeButton("Cancel", null).show();
                }).show();
                return true;
            });
            list.addView(c);
        }
        if (list.getChildCount() == 0) list.addView(Ui.text(this, "Nothing matches “" + query + "”.", 14, Ui.DIM));
    }

    private String iconOf(Project p) {
        if (p.mobs().length() > 0) return "🐷";
        if (p.blocks().length() > 0) return "🧱";
        if (p.items().length() > 0) return "🗡";
        return "📦";
    }

    private File freeDir(String base) {
        File d = new File(projectsDir(this), base);
        for (int i = 2; d.exists(); i++) d = new File(projectsDir(this), base + "_" + i);
        return d;
    }

    static void copyTree(File from, File to) {
        if (from.isDirectory()) {
            to.mkdirs();
            File[] k = from.listFiles();
            if (k != null) for (File f : k) copyTree(f, new File(to, f.getName()));
        } else {
            try (InputStream in = new java.io.FileInputStream(from); java.io.OutputStream o = new java.io.FileOutputStream(to)) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            } catch (Exception ignored) {}
        }
    }

    // ------------------------------------------------------------ New add-on
    private static String randomNs() {
        return "addon_" + Integer.toHexString(new Random().nextInt(0xFFFFFF) | 0x100000);
    }

    /** template: null = starter (one block, one item, one recipe). */
    private void newProject(Template template) {
        LinearLayout f = Ui.column(this);
        f.addView(Ui.text(this, "Common details", 16, Ui.TEXT));
        EditText name = Ui.field(this, f, "Add-on title", template != null ? template.title : "My Add-on " + (count() + 1), false);
        EditText ns = Ui.field(this, f, "Add-on code (a-z, 0-9, _)", template != null ? template.ns : randomNs(), false);
        f.addView(Ui.text(this, "Keeps your blocks and items apart from other add-ons. You can keep the suggested code.", 12, Ui.DIM));
        EditText author = Ui.field(this, f, "Author (optional)", getSharedPreferences("vcs", 0).getString("author", ""), false);
        TextView regen = Ui.text(this, "↻ New code", 14, Ui.GREEN);
        regen.setPadding(0, Ui.dp(this, 8), 0, 0);
        regen.setOnClickListener(v -> ns.setText(randomNs()));
        f.addView(regen);
        ScrollView s = new ScrollView(this);
        s.addView(f);
        new Sheet(this).setTitle(template != null ? "New from template" : "New add-on").setView(s)
                .setPositiveButton("Create", (x, y) -> {
                    String n = ns.getText().toString().trim();
                    File dir = new File(projectsDir(this), n);
                    if (dir.exists()) { toast("An add-on with this code already exists."); return; }
                    String err = Core.create(dir.getAbsolutePath(), n, name.getText().toString().trim());
                    if (!err.isEmpty()) { toast(err); return; }
                    Project p = Project.open(dir);
                    String a = author.getText().toString().trim();
                    getSharedPreferences("vcs", 0).edit().putString("author", a).apply();
                    try {
                        p.manifest.put("author", a);
                        if (template != null) template.apply(p);
                        p.save();
                    } catch (Exception e) { toast(e.getMessage()); }
                    String sec = pendingSection;
                    pendingSection = null;
                    open(dir, sec, sec != null);
                })
                .setNegativeButton("Cancel", (x, y) -> pendingSection = null).show();
    }

    // ------------------------------------------------------------ Templates
    abstract static class Template {
        final String icon, title, ns, about;
        Template(String icon, String title, String ns, String about) { this.icon = icon; this.title = title; this.ns = ns; this.about = about; }
        abstract void apply(Project p) throws Exception;

        static JSONObject block(String id, String name, String tex, double hard, String tool, boolean light) throws Exception {
            return new JSONObject().put("id", id).put("name", name).put("texture", tex).put("hardness", hard).put("tool", tool).put("light", light).put("transparent", false);
        }
        static JSONObject item(String id, String name, String tex, int food, int stack) throws Exception {
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("texture", tex).put("stack", stack);
            if (food > 0) o.put("food", food);
            return o;
        }
        static void clear(Project p) throws Exception {
            p.content.put("blocks", new JSONArray()).put("items", new JSONArray()).put("mobs", new JSONArray());
            p.recipes.put("recipes", new JSONArray());
            File[] t = new File(p.dir, "textures/mod").listFiles();
            if (t != null) for (File f : t) f.delete();
        }
    }

    private List<Template> templateList() {
        List<Template> t = new ArrayList<>();
        t.add(new Template("💎", "Gem Ore Set", "gems", "Ore, gem, gem block and the recipe that joins them.") {
            void apply(Project p) throws Exception {
                clear(p);
                String n = p.namespace();
                Textures.paint(p, "gem_ore.png", Textures.ORE, 0xFF3FC8E0);
                Textures.paint(p, "gem.png", Textures.GEM, 0xFF3FC8E0);
                Textures.paint(p, "gem_block.png", Textures.BRICKS, 0xFF3FC8E0);
                p.blocks().put(block("gem_ore", "Gem Ore", "gem_ore.png", 3, "pickaxe", false).put("drop", n + ":gem"));
                p.blocks().put(block("gem_block", "Gem Block", "gem_block.png", 4, "pickaxe", false));
                p.items().put(item("gem", "Gem", "gem.png", 0, 64));
                p.recipeList().put(new JSONObject().put("type", "shaped").put("pattern", new JSONArray().put("GGG").put("GGG").put("GGG"))
                        .put("key", new JSONObject().put("G", n + ":gem")).put("result", n + ":gem_block"));
                p.recipeList().put(new JSONObject().put("type", "shapeless").put("ingredients", new JSONArray().put(n + ":gem_block")).put("result", n + ":gem").put("count", 9));
            }
        });
        t.add(new Template("🍎", "Food Pack", "snacks", "Three foods: berries, pie and a sandwich.") {
            void apply(Project p) throws Exception {
                clear(p);
                Textures.paint(p, "berries.png", Textures.BERRIES, 0xFFC8283C);
                Textures.paint(p, "pie.png", Textures.PIE, 0xFFD89040);
                Textures.paint(p, "sandwich.png", Textures.SANDWICH, 0xFF62A846);
                p.items().put(item("berries", "Berries", "berries.png", 2, 64));
                p.items().put(item("pie", "Berry Pie", "pie.png", 8, 16));
                p.items().put(item("sandwich", "Sandwich", "sandwich.png", 6, 16));
                p.recipeList().put(new JSONObject().put("type", "shapeless").put("ingredients", new JSONArray().put(p.namespace() + ":berries").put(p.namespace() + ":berries").put("wheat")).put("result", p.namespace() + ":pie"));
            }
        });
        t.add(new Template("💡", "Light Blocks", "glow", "Glowing lamps in four colours.") {
            void apply(Project p) throws Exception {
                clear(p);
                String[][] c = {{"red", "Red", "FFE05050"}, {"green", "Green", "FF62D046"}, {"blue", "Blue", "FF4C8CF0"}, {"gold", "Gold", "FFFFD666"}};
                for (String[] x : c) {
                    Textures.paint(p, x[0] + "_lamp.png", Textures.LAMP, (int) Long.parseLong(x[2], 16));
                    p.blocks().put(block(x[0] + "_lamp", x[1] + " Lamp", x[0] + "_lamp.png", 0.5, "", true));
                }
            }
        });
        t.add(new Template("🐑", "Friendly Mob", "critters", "A new peaceful mob that drops a custom item.") {
            void apply(Project p) throws Exception {
                clear(p);
                Textures.paint(p, "fluff.png", Textures.GEM, 0xFFF0E6FF);
                Textures.paint(p, "fluffy_skin.png", Textures.BRICKS, 0xFFE8D8F8);
                p.items().put(item("fluff", "Fluff", "fluff.png", 0, 64));
                p.mobs().put(new JSONObject().put("id", "fluffy").put("name", "Fluffy").put("base", "sheep").put("texture", "fluffy_skin.png")
                        .put("health", 8).put("spawn", 0.15).put("drops", new JSONArray().put(new JSONObject().put("item", p.namespace() + ":fluff").put("count", 2))));
            }
        });
        t.add(new Template("🏗", "Building Bricks", "bricks", "Bricks, tiles and a pillar with top and side.") {
            void apply(Project p) throws Exception {
                clear(p);
                Textures.paint(p, "sand_bricks.png", Textures.BRICKS, 0xFFE0C890);
                Textures.paint(p, "slate_tiles.png", Textures.TILES, 0xFF5A6070);
                Textures.paint(p, "pillar_side.png", Textures.PILLAR, 0xFFD8D8D0);
                Textures.paint(p, "pillar_top.png", Textures.TILES, 0xFFD8D8D0);
                p.blocks().put(block("sand_bricks", "Sand Bricks", "sand_bricks.png", 2, "pickaxe", false));
                p.blocks().put(block("slate_tiles", "Slate Tiles", "slate_tiles.png", 2, "pickaxe", false));
                JSONObject pl = block("pillar", "Pillar", "", 2, "pickaxe", false);
                pl.remove("texture");
                pl.put("textures", new JSONObject().put("top", "pillar_top.png").put("side", "pillar_side.png").put("bottom", "pillar_top.png"));
                p.blocks().put(pl);
            }
        });
        return t;
    }

    private void templates() {
        content.addView(Ui.text(this, "Start a new add-on from a ready, editable set. Textures are made for you.", 14, Ui.DIM));
        String[] cats = {"All", "Blocks", "Items", "Mobs"};
        int sel = getSharedPreferences("vcs", 0).getInt("tcat", 0);
        content.addView(Ui.chips(this, cats, sel, i -> { getSharedPreferences("vcs", 0).edit().putInt("tcat", i).apply(); render(); }));
        for (Template t : templateList()) {
            boolean show = sel == 0 || (sel == 1 && (t.ns.equals("gems") || t.ns.equals("glow") || t.ns.equals("bricks")))
                    || (sel == 2 && (t.ns.equals("snacks") || t.ns.equals("gems"))) || (sel == 3 && t.ns.equals("critters"));
            if (show) content.addView(Ui.listCard(this, t.icon, t.title, t.about, v -> newProject(t)));
        }
    }

    // ------------------------------------------------------------ Settings
    private void settings() {
        content.addView(Ui.section(this, "Application"));
        content.addView(Ui.listCard(this, "🎨", "Appearance", Ui.light ? "Meadow (light)" : "Deepstone (dark)", v -> {
            getSharedPreferences("vcs", 0).edit().putBoolean("light", !Ui.light).apply();
            render();
        }));
        content.addView(Ui.listCard(this, "✍", "Default author", getSharedPreferences("vcs", 0).getString("author", "not set"), v -> {
            LinearLayout f = Ui.column(this);
            EditText e = Ui.field(this, f, "Author", getSharedPreferences("vcs", 0).getString("author", ""), false);
            new Sheet(this).setTitle("Default author").setView(f)
                    .setPositiveButton("Save", (x, y) -> { getSharedPreferences("vcs", 0).edit().putString("author", e.getText().toString().trim()).apply(); render(); })
                    .setNegativeButton("Cancel", null).show();
        }));
        content.addView(Ui.listCard(this, "🌐", "Language", "English", null));
        content.addView(Ui.section(this, "Support"));
        content.addView(Ui.listCard(this, "💬", "Bugs & ideas", "Something not working or missing? Tell us in the VoxelCraft Telegram group.", null));
        content.addView(Ui.listCard(this, "ℹ", "About", "VC Addon Studio " + VERSION + " · VoxelSoftworks · by Hoppy_Hopsy21", null));
        TextView foot = Ui.text(this, "Prototype — no ads, no account, everything stays on your phone.", 12, Ui.DIM);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 20), 0, 0);
        content.addView(foot);
    }

    // ------------------------------------------------------------ Import
    private void pickImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        startActivityForResult(i, PICK_IMPORT);
    }

    @Override
    protected void onActivityResult(int req, int code, Intent data) {
        super.onActivityResult(req, code, data);
        if (req != PICK_IMPORT || code != RESULT_OK || data == null || data.getData() == null) return;
        importUri(data.getData());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        takeShared(i);
    }

    /** A file opened with or shared to the studio: imported as a new add-on. */
    private void takeShared(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return;
        i.setAction(Intent.ACTION_MAIN);
        tab = 1;
        importUri(u);
    }

    private void importUri(Uri u) {
        String name = "imported";
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        String fname = name;
        Toast.makeText(this, "Importing " + fname + "…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            File dir = null;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                Importer.Result r = Importer.run(in, fname, projectsDir(this));
                dir = r.dir;
                msg = r.summary();
            } catch (Exception e) {
                msg = "Import failed: " + e.getMessage();
            }
            String m = msg;
            File d = dir;
            runOnUiThread(() -> {
                Sheet b = new Sheet(this).setTitle(d != null ? "Imported" : "Import").setMessage(m);
                if (d != null) b.setPositiveButton("Open", (x, y) -> open(d, "problems", false));
                b.setNegativeButton("Close", null).show();
                render();
            });
        }).start();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
