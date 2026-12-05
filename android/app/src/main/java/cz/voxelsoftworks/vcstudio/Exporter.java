package cz.voxelsoftworks.vcstudio;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports a studio project for Minecraft:
 *  - Bedrock: one .mcaddon with a behaviour pack and a resource pack (items, blocks, recipes, mobs, loot, spawn rules,
 *    textures, box models as geometry, names).
 *  - Java: a .zip laid out like a mod's resources (assets/ + data/): textures, block and item models, blockstates,
 *    names, recipes and loot tables, plus a README. Java needs a mod loader to register new blocks and items.
 * Only the add-on's own content is written; nothing from Minecraft is copied.
 */
final class Exporter {
    static final class Result {
        File file;
        final StringBuilder notes = new StringBuilder();
    }

    private final Project p;
    private final String ns;
    private final Map<String, byte[]> out = new LinkedHashMap<>();
    private final Result res = new Result();

    private Exporter(Project p) { this.p = p; this.ns = p.namespace(); }

    // ------------------------------------------------------------------ helpers
    private void text(String path, String s) { out.put(path, s.getBytes(StandardCharsets.UTF_8)); }

    private void json(String path, JSONObject o) throws Exception { text(path, o.toString(2)); }

    private static byte[] read(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return b;
        } catch (Exception e) { return null; }
    }

    private void writeZip(File file) throws Exception {
        file.getParentFile().mkdirs();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(file))) {
            for (Map.Entry<String, byte[]> e : out.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        res.file = file;
    }

    private static String stem(String tex) { return tex.replaceAll("\\.png$", ""); }

    /** VoxelCraft item reference → Minecraft identifier. */
    private String mc(String ref) {
        if (ref == null || ref.isEmpty()) return "minecraft:air";
        if (ref.indexOf(':') >= 0) return ref;
        return "minecraft:" + ref;
    }

    private int[] version() {
        String[] v = p.manifest.optString("version", "1.0.0").split("\\.");
        int[] r = {1, 0, 0};
        for (int i = 0; i < Math.min(3, v.length); i++) try { r[i] = Integer.parseInt(v[i].replaceAll("\\D", "")); } catch (Exception ignored) {}
        return r;
    }

    private static JSONArray arr(int... v) {
        JSONArray a = new JSONArray();
        for (int x : v) a.put(x);
        return a;
    }

    private static UUID uuid(String s) { return UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8)); }

    private String name(JSONObject o) { return o.optString("name", o.optString("id")); }

    // ------------------------------------------------------------------ Bedrock
    static Result bedrock(Project p, File file) throws Exception {
        Exporter e = new Exporter(p);
        e.bedrock();
        e.writeZip(file);
        return e.res;
    }

    private void bedrock() throws Exception {
        String BP = ns + "_BP/", RP = ns + "_RP/";
        int[] v = version();
        String title = p.name(), desc = p.manifest.optString("description", "Made with VC Addon Studio");
        UUID bpH = uuid(ns + ":bp"), bpM = uuid(ns + ":bp:data"), rpH = uuid(ns + ":rp"), rpM = uuid(ns + ":rp:res");
        json(BP + "manifest.json", new JSONObject().put("format_version", 2)
                .put("header", new JSONObject().put("name", title + " BP").put("description", desc).put("uuid", bpH.toString())
                        .put("version", arr(v)).put("min_engine_version", arr(1, 21, 0)))
                .put("modules", new JSONArray().put(new JSONObject().put("type", "data").put("uuid", bpM.toString()).put("version", arr(v))))
                .put("dependencies", new JSONArray().put(new JSONObject().put("uuid", rpH.toString()).put("version", arr(v)))));
        json(RP + "manifest.json", new JSONObject().put("format_version", 2)
                .put("header", new JSONObject().put("name", title + " RP").put("description", desc).put("uuid", rpH.toString())
                        .put("version", arr(v)).put("min_engine_version", arr(1, 21, 0)))
                .put("modules", new JSONArray().put(new JSONObject().put("type", "resources").put("uuid", rpM.toString()).put("version", arr(v)))));
        StringBuilder lang = new StringBuilder();
        JSONObject itemTex = new JSONObject(), terrainTex = new JSONObject();

        // items
        JSONArray items = p.items();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String id = it.optString("id"), key = ns + "_" + id;
            String tex = it.optString("texture");
            if (!tex.isEmpty() && copyTexture(tex, RP + "textures/items/")) itemTex.put(key, new JSONObject().put("textures", "textures/items/" + stem(tex)));
            JSONObject c = new JSONObject().put("minecraft:icon", key).put("minecraft:max_stack_size", it.optInt("stack", 64));
            int food = it.optInt("food");
            if (food > 0) {
                c.put("minecraft:food", new JSONObject().put("nutrition", food).put("saturation_modifier", 0.6).put("can_always_eat", false));
                c.put("minecraft:use_animation", "eat");
                c.put("minecraft:use_modifiers", new JSONObject().put("use_duration", 1.6).put("movement_modifier", 0.35));
            }
            json(BP + "items/" + id + ".json", new JSONObject().put("format_version", "1.21.0").put("minecraft:item",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":" + id)
                            .put("menu_category", new JSONObject().put("category", food > 0 ? "equipment" : "items"))).put("components", c)));
            lang.append("item.").append(ns).append(':').append(id).append("=").append(name(it)).append('\n');
        }

        // blocks
        JSONArray blocks = p.blocks();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject bl = blocks.optJSONObject(i);
            if (bl == null) continue;
            String id = bl.optString("id");
            JSONObject mat = new JSONObject();
            String render = bl.optBoolean("transparent") ? "alpha_test" : "opaque";
            JSONObject faces = bl.optJSONObject("textures");
            if (faces != null) {
                String[][] map = {{"up", "top"}, {"down", "bottom"}, {"*", "side"}};
                for (String[] m : map) {
                    String tex = faces.optString(m[1]);
                    if (tex.isEmpty()) continue;
                    String key = ns + "_" + stem(tex);
                    if (copyTexture(tex, RP + "textures/blocks/")) terrainTex.put(key, new JSONObject().put("textures", "textures/blocks/" + stem(tex)));
                    mat.put(m[0], new JSONObject().put("texture", key).put("render_method", render));
                }
            } else {
                String tex = bl.optString("texture");
                String key = ns + "_" + stem(tex);
                if (!tex.isEmpty() && copyTexture(tex, RP + "textures/blocks/")) terrainTex.put(key, new JSONObject().put("textures", "textures/blocks/" + stem(tex)));
                mat.put("*", new JSONObject().put("texture", key).put("render_method", render));
            }
            JSONObject c = new JSONObject()
                    .put("minecraft:destructible_by_mining", new JSONObject().put("seconds_to_destroy", bl.optDouble("hardness", 1.5)))
                    .put("minecraft:destructible_by_explosion", new JSONObject().put("explosion_resistance", Math.max(1, bl.optDouble("hardness", 1.5) * 3)))
                    .put("minecraft:material_instances", mat);
            if (bl.optBoolean("light")) c.put("minecraft:light_emission", 15);
            if (bl.optBoolean("transparent")) c.put("minecraft:light_dampening", 0);
            String model = bl.optString("model");
            if (!model.isEmpty() && geometry(stem(model), RP)) {
                c.put("minecraft:geometry", "geometry." + ns + "." + stem(model));
                for (java.util.Iterator<String> k = mat.keys(); k.hasNext(); ) mat.optJSONObject(k.next()).put("texture", ns + "_model_" + stem(model));
                terrainTex.put(ns + "_model_" + stem(model), new JSONObject().put("textures", "textures/models/" + stem(model)));
            }
            String drop = bl.optString("drop");
            if (!drop.isEmpty()) {
                c.put("minecraft:loot", "loot_tables/blocks/" + id + ".json");
                json(BP + "loot_tables/blocks/" + id + ".json", loot(drop, 1, 1));
            }
            json(BP + "blocks/" + id + ".json", new JSONObject().put("format_version", "1.21.0").put("minecraft:block",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":" + id)
                            .put("menu_category", new JSONObject().put("category", "construction"))).put("components", c)));
            lang.append("tile.").append(ns).append(':').append(id).append(".name=").append(name(bl)).append('\n');
        }

        // mobs
        JSONArray mobs = p.mobs();
        for (int i = 0; i < mobs.length(); i++) {
            JSONObject m = mobs.optJSONObject(i);
            if (m == null) continue;
            String id = m.optString("id"), base = m.optString("base", "pig");
            boolean hostile = base.equals("zombie") || base.equals("spider") || base.equals("slime");
            int hp = m.optInt("health", 10);
            JSONObject c = new JSONObject()
                    .put("minecraft:type_family", new JSONObject().put("family", new JSONArray().put(id).put(hostile ? "monster" : "animal").put("mob")))
                    .put("minecraft:health", new JSONObject().put("value", hp).put("max", hp))
                    .put("minecraft:physics", new JSONObject()).put("minecraft:pushable", new JSONObject().put("is_pushable", true))
                    .put("minecraft:collision_box", new JSONObject().put("width", base.equals("chicken") ? 0.5 : 0.9).put("height", base.equals("zombie") || base.equals("villager") ? 1.9 : 0.9))
                    .put("minecraft:movement", new JSONObject().put("value", hostile ? 0.23 : 0.25))
                    .put("minecraft:navigation.walk", new JSONObject().put("can_walk", true).put("avoid_water", true))
                    .put("minecraft:movement.basic", new JSONObject()).put("minecraft:jump.static", new JSONObject())
                    .put("minecraft:breathable", new JSONObject().put("total_supply", 15).put("suffocate_time", 0))
                    .put("minecraft:behavior.float", new JSONObject().put("priority", 0))
                    .put("minecraft:behavior.random_stroll", new JSONObject().put("priority", 6).put("speed_multiplier", 1.0))
                    .put("minecraft:behavior.look_at_player", new JSONObject().put("priority", 7).put("look_distance", 6))
                    .put("minecraft:behavior.random_look_around", new JSONObject().put("priority", 8));
            if (hostile) {
                c.put("minecraft:attack", new JSONObject().put("damage", 3));
                c.put("minecraft:behavior.melee_attack", new JSONObject().put("priority", 3));
                c.put("minecraft:behavior.nearest_attackable_target", new JSONObject().put("priority", 2).put("entity_types",
                        new JSONArray().put(new JSONObject().put("filters", new JSONObject().put("test", "is_family").put("subject", "other").put("value", "player")).put("max_dist", 16))));
            } else c.put("minecraft:behavior.panic", new JSONObject().put("priority", 1).put("speed_multiplier", 1.25));
            JSONArray drops = m.optJSONArray("drops");
            if (drops != null && drops.length() > 0) {
                c.put("minecraft:loot", new JSONObject().put("table", "loot_tables/entities/" + id + ".json"));
                JSONArray pools = new JSONArray();
                for (int k = 0; k < drops.length(); k++) {
                    JSONObject d = drops.optJSONObject(k);
                    if (d == null) continue;
                    pools.put(loot(d.optString("item"), 0, d.optInt("count", 1)).getJSONArray("pools").get(0));
                }
                json(BP + "loot_tables/entities/" + id + ".json", new JSONObject().put("pools", pools));
            }
            json(BP + "entities/" + id + ".json", new JSONObject().put("format_version", "1.21.0").put("minecraft:entity",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":" + id).put("is_spawnable", true)
                            .put("is_summonable", true).put("is_experimental", false)).put("components", c)));
            json(BP + "spawn_rules/" + id + ".json", new JSONObject().put("format_version", "1.8.0").put("minecraft:spawn_rules",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":" + id).put("population_control", hostile ? "monster" : "animal"))
                            .put("conditions", new JSONArray().put(new JSONObject()
                                    .put("minecraft:spawns_on_surface", new JSONObject())
                                    .put("minecraft:brightness_filter", new JSONObject().put("min", hostile ? 0 : 7).put("max", hostile ? 7 : 15).put("adjust_for_weather", hostile))
                                    .put("minecraft:weight", new JSONObject().put("default", Math.max(1, (int) Math.round(m.optDouble("spawn", 0.1) * 100))))
                                    .put("minecraft:herd", new JSONObject().put("min_size", 1).put("max_size", hostile ? 1 : 3))
                                    .put("minecraft:biome_filter", new JSONObject().put("test", "has_biome_tag").put("value", hostile ? "monster" : "animal"))))));
            // client side: own box model, or the vanilla body of the same name
            String model = m.optString("model"), tex = m.optString("texture");
            String geo = "geometry." + base, texPath = "textures/entity/" + id;
            if (!model.isEmpty() && geometry(stem(model), RP)) { geo = "geometry." + ns + "." + stem(model); texPath = "textures/models/" + stem(model); }
            else if (!tex.isEmpty()) {
                copyTextureAs(tex, RP + "textures/entity/" + id + ".png");
                if (res.notes.indexOf("vanilla body") < 0)
                    res.notes.append("Mobs without a box model use Minecraft's own body of the same kind; their skin must match that body's layout.\n");
            }
            int egg = averageColor(tex);
            json(RP + "entity/" + id + ".entity.json", new JSONObject().put("format_version", "1.10.0").put("minecraft:client_entity",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":" + id)
                            .put("materials", new JSONObject().put("default", "entity_alphatest"))
                            .put("textures", new JSONObject().put("default", texPath))
                            .put("geometry", new JSONObject().put("default", geo))
                            .put("render_controllers", new JSONArray().put("controller.render.default"))
                            .put("spawn_egg", new JSONObject().put("base_color", hex(egg)).put("overlay_color", hex(darker(egg)))))));
            lang.append("entity.").append(ns).append(':').append(id).append(".name=").append(name(m)).append('\n');
            lang.append("item.spawn_egg.entity.").append(ns).append(':').append(id).append(".name=Spawn ").append(name(m)).append('\n');
        }

        // recipes
        JSONArray rec = p.recipeList();
        int n = 0;
        for (int i = 0; i < rec.length(); i++) {
            JSONObject r = rec.optJSONObject(i);
            if (r == null) continue;
            String rid = ns + ":recipe_" + (n++);
            JSONObject result = new JSONObject().put("item", mc(r.optString("result"))).put("count", r.optInt("count", 1));
            if ("shapeless".equals(r.optString("type"))) {
                JSONArray ing = new JSONArray(), ri = r.optJSONArray("ingredients");
                if (ri != null) for (int k = 0; k < ri.length(); k++) ing.put(new JSONObject().put("item", mc(ri.optString(k))));
                json(BP + "recipes/recipe_" + (n - 1) + ".json", new JSONObject().put("format_version", "1.20.10").put("minecraft:recipe_shapeless",
                        new JSONObject().put("description", new JSONObject().put("identifier", rid)).put("tags", new JSONArray().put("crafting_table"))
                                .put("ingredients", ing).put("result", result)));
            } else {
                JSONObject key = new JSONObject(), rk = r.optJSONObject("key");
                if (rk != null) for (java.util.Iterator<String> k = rk.keys(); k.hasNext(); ) { String kk = k.next(); key.put(kk, new JSONObject().put("item", mc(rk.optString(kk)))); }
                json(BP + "recipes/recipe_" + (n - 1) + ".json", new JSONObject().put("format_version", "1.20.10").put("minecraft:recipe_shaped",
                        new JSONObject().put("description", new JSONObject().put("identifier", rid)).put("tags", new JSONArray().put("crafting_table"))
                                .put("pattern", r.optJSONArray("pattern")).put("key", key).put("result", result)));
            }
        }
        JSONArray sm = p.smelting();
        for (int i = 0; i < sm.length(); i++) {
            JSONObject r = sm.optJSONObject(i);
            if (r == null) continue;
            json(BP + "recipes/smelt_" + i + ".json", new JSONObject().put("format_version", "1.20.10").put("minecraft:recipe_furnace",
                    new JSONObject().put("description", new JSONObject().put("identifier", ns + ":smelt_" + i))
                            .put("tags", new JSONArray().put("furnace").put("blast_furnace")).put("input", mc(r.optString("input"))).put("output", mc(r.optString("output")))));
        }
        if (n + sm.length() > 0) res.notes.append("Recipes using game items (stick, planks…) get the minecraft: prefix; check names that differ between the games.\n");

        if (itemTex.length() > 0) json(RP + "textures/item_texture.json", new JSONObject().put("resource_pack_name", ns).put("texture_name", "atlas.items").put("texture_data", itemTex));
        if (terrainTex.length() > 0) json(RP + "textures/terrain_texture.json", new JSONObject().put("resource_pack_name", ns).put("texture_name", "atlas.terrain").put("padding", 8).put("num_mip_levels", 4).put("texture_data", terrainTex));
        text(RP + "texts/en_US.lang", lang.toString());
        text(RP + "texts/languages.json", "[\"en_US\"]");
        if (new File(p.dir, "shaders").exists()) res.notes.append("Shaders are not exported: Bedrock does not load custom shaders.\n");
        if (new File(p.dir, "biomes").exists()) res.notes.append("Biomes are not exported: Bedrock add-ons cannot add Overworld biomes the same way.\n");
    }

    private JSONObject loot(String item, int min, int max) throws Exception {
        JSONObject entry = new JSONObject().put("type", "item").put("name", mc(item)).put("weight", 1);
        if (max > 1 || min != 1) entry.put("functions", new JSONArray().put(new JSONObject().put("function", "set_count")
                .put("count", new JSONObject().put("min", min).put("max", max))));
        return new JSONObject().put("pools", new JSONArray().put(new JSONObject().put("rolls", 1).put("entries", new JSONArray().put(entry))));
    }

    private boolean copyTexture(String tex, String folder) { return copyTextureAs(tex, folder + tex); }

    private boolean copyTextureAs(String tex, String path) {
        byte[] b = read(p.texture(tex));
        if (b == null) return false;
        out.put(path, b);
        return true;
    }

    private int averageColor(String tex) {
        Bitmap bm = tex.isEmpty() ? null : BitmapFactory.decodeFile(p.texture(tex).getAbsolutePath());
        if (bm == null) return 0xFF62A846;
        return Bitmap.createScaledBitmap(bm, 1, 1, true).getPixel(0, 0) | 0xFF000000;
    }

    private static int darker(int c) { return Color.rgb(Color.red(c) * 6 / 10, Color.green(c) * 6 / 10, Color.blue(c) * 6 / 10); }

    private static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    private final java.util.Set<String> geometryDone = new java.util.HashSet<>();

    /** Box model → Bedrock geometry + a palette texture (one pixel per box). */
    private boolean geometry(String name, String RP) throws Exception {
        if (geometryDone.contains(name)) return true;
        List<ModelEditorActivity.Box> boxes = ModelIO.load(ModelEditorActivity.srcOf(p.dir, name));
        if (boxes.isEmpty()) {
            res.notes.append("Model ").append(name).append(" was imported, not made in the studio: it is left out.\n");
            return false;
        }
        int size = 16;
        while (size * size < boxes.size()) size *= 2;
        int[] pal = new int[size * size];
        JSONArray cubes = new JSONArray();
        for (int i = 0; i < boxes.size(); i++) {
            ModelEditorActivity.Box b = boxes.get(i);
            pal[i] = b.color | 0xFF000000;
            int u = i % size, v = i / size;
            JSONObject face = new JSONObject().put("uv", arr(u, v)).put("uv_size", arr(1, 1));
            JSONObject uv = new JSONObject();
            for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) uv.put(f, face);
            cubes.put(new JSONObject().put("origin", new JSONArray().put(b.x - 8).put(b.y).put(b.z - 8))
                    .put("size", new JSONArray().put(b.w).put(b.h).put(b.d)).put("uv", uv));
        }
        json(RP + "models/entity/" + name + ".geo.json", new JSONObject().put("format_version", "1.12.0").put("minecraft:geometry",
                new JSONArray().put(new JSONObject().put("description", new JSONObject().put("identifier", "geometry." + ns + "." + name)
                        .put("texture_width", size).put("texture_height", size).put("visible_bounds_width", 3).put("visible_bounds_height", 3)
                        .put("visible_bounds_offset", arr(0, 1, 0)))
                        .put("bones", new JSONArray().put(new JSONObject().put("name", "root").put("pivot", arr(0, 0, 0)).put("cubes", cubes))))));
        Bitmap bm = Bitmap.createBitmap(pal, size, size, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.PNG, 100, o);
        out.put(RP + "textures/models/" + name + ".png", o.toByteArray());
        geometryDone.add(name);
        return true;
    }

    // ------------------------------------------------------------------ Java
    static Result java(Project p, File file) throws Exception {
        Exporter e = new Exporter(p);
        e.java();
        e.writeZip(file);
        return e.res;
    }

    private void java() throws Exception {
        String A = "assets/" + ns + "/", D = "data/" + ns + "/";
        json("pack.mcmeta", new JSONObject().put("pack", new JSONObject().put("pack_format", 46)
                .put("supported_formats", new JSONObject().put("min_inclusive", 34).put("max_inclusive", 99))
                .put("description", p.name() + " — " + p.manifest.optString("description", "Made with VC Addon Studio"))));
        JSONObject lang = new JSONObject();

        JSONArray blocks = p.blocks();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject bl = blocks.optJSONObject(i);
            if (bl == null) continue;
            String id = bl.optString("id");
            JSONObject model;
            JSONObject faces = bl.optJSONObject("textures");
            String mdl = bl.optString("model");
            if (!mdl.isEmpty() && javaElements(stem(mdl), A)) {
                model = new JSONObject().put("parent", ns + ":block/" + stem(mdl));
            } else if (faces != null) {
                for (String k : new String[]{"top", "side", "bottom"}) copyTexture(faces.optString(k), A + "textures/block/");
                model = new JSONObject().put("parent", "minecraft:block/cube_bottom_top").put("textures", new JSONObject()
                        .put("top", ns + ":block/" + stem(faces.optString("top"))).put("side", ns + ":block/" + stem(faces.optString("side")))
                        .put("bottom", ns + ":block/" + stem(faces.optString("bottom"))));
            } else {
                String tex = bl.optString("texture");
                copyTexture(tex, A + "textures/block/");
                model = new JSONObject().put("parent", bl.optBoolean("transparent") ? "minecraft:block/cube_all" : "minecraft:block/cube_all")
                        .put("textures", new JSONObject().put("all", ns + ":block/" + stem(tex)));
                if (bl.optBoolean("transparent")) model.put("render_type", "minecraft:cutout");
            }
            json(A + "models/block/" + id + ".json", model);
            json(A + "blockstates/" + id + ".json", new JSONObject().put("variants", new JSONObject().put("", new JSONObject().put("model", ns + ":block/" + id))));
            json(A + "models/item/" + id + ".json", new JSONObject().put("parent", ns + ":block/" + id));
            json(A + "items/" + id + ".json", new JSONObject().put("model", new JSONObject().put("type", "minecraft:model").put("model", ns + ":item/" + id)));
            lang.put("block." + ns + "." + id, name(bl));
            String drop = bl.optString("drop");
            json(D + "loot_table/blocks/" + id + ".json", new JSONObject().put("type", "minecraft:block").put("pools", new JSONArray().put(
                    new JSONObject().put("rolls", 1).put("entries", new JSONArray().put(new JSONObject().put("type", "minecraft:item").put("name", mc(drop.isEmpty() ? ns + ":" + id : drop))))
                            .put("conditions", new JSONArray().put(new JSONObject().put("condition", "minecraft:survives_explosion"))))));
        }
        JSONArray items = p.items();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String id = it.optString("id"), tex = it.optString("texture");
            copyTexture(tex, A + "textures/item/");
            json(A + "models/item/" + id + ".json", new JSONObject().put("parent", "minecraft:item/generated").put("textures", new JSONObject().put("layer0", ns + ":item/" + stem(tex))));
            json(A + "items/" + id + ".json", new JSONObject().put("model", new JSONObject().put("type", "minecraft:model").put("model", ns + ":item/" + id)));
            lang.put("item." + ns + "." + id, name(it));
        }
        JSONArray mobs = p.mobs();
        for (int i = 0; i < mobs.length(); i++) {
            JSONObject m = mobs.optJSONObject(i);
            if (m == null) continue;
            String id = m.optString("id");
            copyTextureAs(m.optString("texture"), A + "textures/entity/" + id + ".png");
            lang.put("entity." + ns + "." + id, name(m));
            JSONArray drops = m.optJSONArray("drops");
            if (drops != null && drops.length() > 0) {
                JSONArray pools = new JSONArray();
                for (int k = 0; k < drops.length(); k++) {
                    JSONObject d = drops.optJSONObject(k);
                    if (d == null) continue;
                    pools.put(new JSONObject().put("rolls", 1).put("entries", new JSONArray().put(new JSONObject().put("type", "minecraft:item").put("name", mc(d.optString("item")))
                            .put("functions", new JSONArray().put(new JSONObject().put("function", "minecraft:set_count")
                                    .put("count", new JSONObject().put("type", "minecraft:uniform").put("min", 0).put("max", d.optInt("count", 1))))))));
                }
                json(D + "loot_table/entities/" + id + ".json", new JSONObject().put("type", "minecraft:entity").put("pools", pools));
            }
        }
        if (mobs.length() > 0) res.notes.append("Java mobs need code (a mod) for their body and behaviour; their skins, names and loot tables are included.\n");
        json(A + "lang/en_us.json", lang);

        JSONArray rec = p.recipeList();
        for (int i = 0; i < rec.length(); i++) {
            JSONObject r = rec.optJSONObject(i);
            if (r == null) continue;
            JSONObject result = new JSONObject().put("id", mc(r.optString("result"))).put("count", r.optInt("count", 1));
            JSONObject o;
            if ("shapeless".equals(r.optString("type"))) {
                JSONArray ing = new JSONArray(), ri = r.optJSONArray("ingredients");
                if (ri != null) for (int k = 0; k < ri.length(); k++) ing.put(mc(ri.optString(k)));
                o = new JSONObject().put("type", "minecraft:crafting_shapeless").put("ingredients", ing).put("result", result);
            } else {
                JSONObject key = new JSONObject(), rk = r.optJSONObject("key");
                if (rk != null) for (java.util.Iterator<String> k = rk.keys(); k.hasNext(); ) { String kk = k.next(); key.put(kk, mc(rk.optString(kk))); }
                o = new JSONObject().put("type", "minecraft:crafting_shaped").put("pattern", r.optJSONArray("pattern")).put("key", key).put("result", result);
            }
            json(D + "recipe/recipe_" + i + ".json", o);
        }
        JSONArray sm = p.smelting();
        for (int i = 0; i < sm.length(); i++) {
            JSONObject r = sm.optJSONObject(i);
            if (r == null) continue;
            json(D + "recipe/smelt_" + i + ".json", new JSONObject().put("type", "minecraft:smelting").put("ingredient", mc(r.optString("input")))
                    .put("result", new JSONObject().put("id", mc(r.optString("output")))).put("experience", 0.1).put("cookingtime", 200));
        }
        text("README.txt", p.name() + " — exported by VC Addon Studio\n\n"
                + "This zip is laid out like the resources of a Java mod (namespace \"" + ns + "\"):\n"
                + "  assets/" + ns + "/  textures, block and item models, blockstates, names (lang/en_us.json)\n"
                + "  data/" + ns + "/    recipes and loot tables\n\n"
                + "Vanilla Java cannot add new blocks, items or mobs without code. Put these folders into a Fabric or\n"
                + "NeoForge mod's src/main/resources and register the ids listed in lang/en_us.json; the textures,\n"
                + "models, recipes and loot tables then work as they are. Formats target Minecraft Java 1.21.4+.\n");
        res.notes.append("Java needs a mod loader (Fabric/NeoForge) to register new blocks and items: see README.txt in the zip.\n");
        if (new File(p.dir, "shaders").exists()) res.notes.append("Shaders are not exported: VoxelCraft shaders are GLSL ES for phones, Java shader packs (Iris/OptiFine) use a different system.\n");
    }

    /** Box model → Java block model with elements and a palette texture. */
    private boolean javaElements(String name, String A) throws Exception {
        List<ModelEditorActivity.Box> boxes = ModelIO.load(ModelEditorActivity.srcOf(p.dir, name));
        if (boxes.isEmpty()) return false;
        int[] pal = new int[256];
        JSONArray el = new JSONArray();
        for (int i = 0; i < Math.min(256, boxes.size()); i++) {
            ModelEditorActivity.Box b = boxes.get(i);
            pal[i] = b.color | 0xFF000000;
            float u = i % 16, v = i / 16;
            JSONObject face = new JSONObject().put("uv", new JSONArray().put(u).put(v).put(u + 1).put(v + 1)).put("texture", "#palette");
            JSONObject faces = new JSONObject();
            for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) faces.put(f, face);
            el.put(new JSONObject().put("from", new JSONArray().put(clamp(b.x)).put(clamp(b.y)).put(clamp(b.z)))
                    .put("to", new JSONArray().put(clamp(b.x + b.w)).put(clamp(b.y + b.h)).put(clamp(b.z + b.d))).put("faces", faces));
        }
        Bitmap bm = Bitmap.createBitmap(pal, 16, 16, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.PNG, 100, o);
        out.put(A + "textures/block/" + name + "_palette.png", o.toByteArray());
        json(A + "models/block/" + name + ".json", new JSONObject()
                .put("textures", new JSONObject().put("palette", ns + ":block/" + name + "_palette").put("particle", ns + ":block/" + name + "_palette"))
                .put("elements", el));
        return true;
    }

    private static float clamp(float v) { return Math.max(-16, Math.min(32, v)); }
}
