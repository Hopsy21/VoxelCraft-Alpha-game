package cz.voxelsoftworks.vcstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Turns a .vcaddon, a Bedrock add-on (.mcaddon/.mcpack/.zip) or a Java resource pack / datapack (.zip/.jar)
 * into a VC Addon Studio project. Only the author's own content is converted: vanilla ("minecraft:")
 * textures and definitions are skipped.
 */
final class Importer {
    static final class Result {
        String kind = "?";
        File dir;
        int blocks, items, recipes, textures, skipped, mobs, models;
        final StringBuilder notes = new StringBuilder();

        String summary() {
            return kind + ": " + blocks + " blocks, " + items + " items, " + mobs + " mobs, " + recipes + " recipes, " + textures + " textures, " + models + " models"
                    + (skipped > 0 ? "\n" + skipped + " files skipped (vanilla or not supported)" : "")
                    + (notes.length() > 0 ? "\n" + notes : "");
        }
    }

    private final Map<String, byte[]> files = new LinkedHashMap<>();

    private Importer() {}

    static Result run(InputStream in, String fileName, File projectsDir) throws Exception {
        Importer im = new Importer();
        im.unzip(in, "", 0);
        return im.convert(fileName, projectsDir);
    }

    private void unzip(InputStream in, String prefix, int depth) throws IOException {
        ZipInputStream z = new ZipInputStream(in);
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            String n = e.getName().replace('\\', '/');
            if (n.contains("..")) continue;
            byte[] data = readAll(z);
            String low = n.toLowerCase(Locale.ROOT);
            if (depth < 2 && (low.endsWith(".mcpack") || low.endsWith(".zip")))
                unzip(new ByteArrayInputStream(data), prefix + n + "/", depth + 1);
            else files.put(prefix + n, data);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int r;
        while ((r = in.read(b)) > 0) o.write(b, 0, r);
        return o.toByteArray();
    }

    // ---------------------------------------------------------------- helpers
    private static String str(byte[] b) {
        String s = new String(b, StandardCharsets.UTF_8);
        if (s.startsWith("﻿")) s = s.substring(1);
        return s;
    }

    /** JSON with // and /* comments (Bedrock allows them). */
    static JSONObject json(byte[] b) {
        if (b == null) return new JSONObject();
        String s = str(b);
        StringBuilder o = new StringBuilder(s.length());
        boolean inStr = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                o.append(c);
                if (c == '\\' && i + 1 < s.length()) o.append(s.charAt(++i));
                else if (c == '"') inStr = false;
            } else if (c == '"') { inStr = true; o.append(c); }
            else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') { while (i < s.length() && s.charAt(i) != '\n') i++; o.append('\n'); }
            else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') { i += 2; while (i + 1 < s.length() && !(s.charAt(i) == '*' && s.charAt(i + 1) == '/')) i++; i++; }
            else o.append(c);
        }
        try { return new JSONObject(o.toString()); } catch (Exception e) { return new JSONObject(); }
    }

    static String cleanId(String s) {
        String r = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_").replaceAll("_+", "_");
        r = r.replaceAll("^_|_$", "");
        if (r.isEmpty()) r = "imported";
        if (r.length() > 48) r = r.substring(0, 48);
        return r;
    }

    private static String nsOf(String ident) { int i = ident.indexOf(':'); return i < 0 ? "" : ident.substring(0, i); }
    private static String idOf(String ident) { int i = ident.indexOf(':'); return cleanId(i < 0 ? ident : ident.substring(i + 1)); }

    /** Item reference in VoxelCraft form: vanilla "minecraft:stick" → "stick", own "ns:x" → "<ns>:x". */
    private String ref(String ident, String ns) {
        if (ident == null || ident.isEmpty()) return "";
        if (ident.startsWith("#")) ident = ident.substring(1);
        if (ident.startsWith("minecraft:")) return ident.substring(10);
        if (ident.indexOf(':') < 0) return ident;
        return ns + ":" + idOf(ident);
    }

    private static String pretty(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    private final Map<String, String> copied = new HashMap<>();
    private final Set<String> usedTex = new HashSet<>();
    private File texDir;
    private Result res;

    /** Copies a PNG into textures/mod/ with a flat unique name; returns that name or "". */
    private String copyTexture(String path) {
        if (path == null) return "";
        if (copied.containsKey(path)) return copied.get(path);
        byte[] b = files.get(path);
        if (b == null) b = files.get(path + ".png");
        if (b == null) return "";
        String base = cleanId(new File(path).getName().replaceAll("\\.png$", ""));
        String n = base + ".png";
        for (int i = 2; usedTex.contains(n); i++) n = base + "_" + i + ".png";
        usedTex.add(n);
        try (FileOutputStream o = new FileOutputStream(new File(texDir, n))) { o.write(b); } catch (IOException e) { return ""; }
        copied.put(path, n);
        res.textures++;
        return n;
    }

    private String find(String suffix) {
        for (String k : files.keySet()) if (k.equals(suffix) || k.endsWith("/" + suffix)) return k;
        return null;
    }

    private static String rootOf(String path, String marker) {
        int i = path.indexOf(marker);
        return i < 0 ? null : path.substring(0, i);
    }

    // ---------------------------------------------------------------- convert
    private Result convert(String fileName, File projectsDir) throws Exception {
        res = new Result();
        String vcManifest = find("content.json");
        boolean isJava = find("pack.mcmeta") != null || find("fabric.mod.json") != null || find("META-INF/mods.toml") != null || find("META-INF/neoforge.mods.toml") != null;
        if (!isJava) for (String k : files.keySet()) if (k.matches("(.*/)?shaders/.*\\.(fsh|vsh)")) { isJava = true; break; }
        boolean isBedrock = false;
        for (String k : files.keySet()) {
            if (k.endsWith("manifest.json") && json(files.get(k)).has("header")) { isBedrock = true; break; }
        }
        String stem = cleanId(fileName.replaceAll("\\.[A-Za-z0-9]+$", ""));

        if (vcManifest != null && !isBedrock) {
            res.kind = "VoxelCraft add-on";
            String root = vcManifest.substring(0, vcManifest.length() - "content.json".length());
            String ns = cleanId(json(files.get(vcManifest)).optString("namespace", stem));
            res.dir = freeDir(projectsDir, ns);
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                if (!e.getKey().startsWith(root)) continue;
                File f = new File(res.dir, e.getKey().substring(root.length()));
                f.getParentFile().mkdirs();
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(e.getValue()); }
            }
            Project p = Project.open(res.dir);
            res.blocks = p.blocks().length(); res.items = p.items().length(); res.recipes = p.recipeList().length();
            File[] t = new File(res.dir, "textures/mod").listFiles();
            res.textures = t == null ? 0 : t.length;
            return res;
        }
        if (!isBedrock && !isJava) throw new Exception("This file is not a .vcaddon, Bedrock add-on or Java pack.");

        JSONObject content = new JSONObject(), manifest = new JSONObject(), recipes = new JSONObject();
        JSONArray blocks = new JSONArray(), items = new JSONArray(), rec = new JSONArray(), smelt = new JSONArray();
        String ns = isBedrock ? bedrockNamespace(stem) : javaNamespace(stem);
        res.dir = freeDir(projectsDir, ns);
        texDir = new File(res.dir, "textures/mod");
        texDir.mkdirs();

        if (isBedrock) { res.kind = "Bedrock add-on"; bedrock(ns, blocks, items, rec, smelt, manifest); }
        else { res.kind = "Java pack"; java(ns, blocks, items, rec, smelt, manifest); }

        if (manifest.optString("name").isEmpty()) manifest.put("name", pretty(stem));
        manifest.put("format", 1);
        manifest.put("version", manifest.optString("version", "1.0.0"));
        manifest.put("author", manifest.optString("author", ""));
        manifest.put("description", manifest.optString("description", "Converted from " + res.kind));
        content.put("namespace", ns).put("blocks", blocks).put("items", items).put("mobs", mobs);
        res.mobs = mobs.length();
        recipes.put("recipes", rec);
        if (smelt.length() > 0) recipes.put("smelting", smelt);
        Project.write(new File(res.dir, "manifest.json"), manifest);
        Project.write(new File(res.dir, "content.json"), content);
        Project.write(new File(res.dir, "recipes/" + ns + ".json"), recipes);
        res.blocks = blocks.length(); res.items = items.length(); res.recipes = rec.length() + smelt.length();
        return res;
    }

    private static File freeDir(File projects, String ns) {
        File d = new File(projects, ns);
        for (int i = 2; d.exists(); i++) d = new File(projects, ns + "_" + i);
        d.mkdirs();
        return d;
    }

    // ---------------------------------------------------------------- Bedrock
    private String bedrockNamespace(String stem) {
        for (String k : files.keySet()) {
            if (!(k.contains("items/") || k.contains("blocks/")) || !k.endsWith(".json")) continue;
            JSONObject o = json(files.get(k));
            for (String type : new String[]{"minecraft:item", "minecraft:block"}) {
                JSONObject d = o.optJSONObject(type);
                if (d == null) continue;
                String id = d.optJSONObject("description") != null ? d.optJSONObject("description").optString("identifier") : "";
                String n = nsOf(id);
                if (!n.isEmpty() && !n.equals("minecraft")) return cleanId(n);
            }
        }
        return stem;
    }

    private Map<String, String> lang(String rpRoot) {
        Map<String, String> m = new HashMap<>();
        byte[] b = rpRoot == null ? null : files.get(rpRoot + "texts/en_US.lang");
        if (b == null) { String k = find("texts/en_US.lang"); b = k == null ? null : files.get(k); }
        if (b == null) return m;
        for (String line : str(b).split("\n")) {
            int i = line.indexOf('=');
            if (i <= 0) continue;
            String v = line.substring(i + 1);
            int c = v.indexOf('#');
            if (c >= 0) v = v.substring(0, c);
            m.put(line.substring(0, i).trim(), v.trim());
        }
        return m;
    }

    /** Resolves a Bedrock texture short name via item_texture.json / terrain_texture.json. */
    private String bedrockTex(String rp, String file, String key) {
        if (key == null || key.isEmpty()) return "";
        String k = rp == null ? find("textures/" + file) : rp + "textures/" + file;
        JSONObject data = json(k == null ? null : files.get(k)).optJSONObject("texture_data");
        if (data == null || !data.has(key)) return "";
        Object t = data.optJSONObject(key) != null ? data.optJSONObject(key).opt("textures") : null;
        if (t instanceof JSONArray) t = ((JSONArray) t).opt(0);
        if (t instanceof JSONObject) t = ((JSONObject) t).opt("path");
        if (!(t instanceof String)) return "";
        String path = (rp == null ? "" : rp) + t + ".png";
        if (!files.containsKey(path)) { String f = find(t + ".png"); if (f != null) path = f; }
        return copyTexture(path);
    }

    private void bedrock(String ns, JSONArray blocks, JSONArray items, JSONArray rec, JSONArray smelt, JSONObject manifest) throws Exception {
        String rp = null;
        for (String k : files.keySet()) {
            if (!k.endsWith("manifest.json")) continue;
            JSONObject m = json(files.get(k));
            JSONArray mods = m.optJSONArray("modules");
            String type = mods != null && mods.optJSONObject(0) != null ? mods.optJSONObject(0).optString("type") : "";
            JSONObject h = m.optJSONObject("header");
            if (h != null && manifest.optString("name").isEmpty()) {
                String n = h.optString("name").replaceAll("§.", "");
                if (!n.startsWith("pack.name")) manifest.put("name", n.replaceAll("\\s*(BP|RP|\\[BP]|\\[RP])$", ""));
                String d = h.optString("description").replaceAll("§.", "");
                if (!d.isEmpty() && !d.startsWith("pack.description")) manifest.put("description", d);
                JSONArray v = h.optJSONArray("version");
                if (v != null && v.length() == 3) manifest.put("version", v.optInt(0) + "." + v.optInt(1) + "." + v.optInt(2));
            }
            if (type.equals("resources")) rp = k.substring(0, k.length() - "manifest.json".length());
        }
        Map<String, String> lang = lang(rp);
        Map<String, JSONObject> oldBlocks = new HashMap<>();
        String bj = rp == null ? find("blocks.json") : rp + "blocks.json";
        JSONObject bjs = json(bj == null ? null : files.get(bj));
        for (java.util.Iterator<String> it = bjs.keys(); it.hasNext(); ) {
            String k = it.next();
            if (bjs.optJSONObject(k) != null) oldBlocks.put(k, bjs.optJSONObject(k));
        }

        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            String k = e.getKey();
            if (!k.endsWith(".json")) continue;
            JSONObject o = json(e.getValue());
            if (o.has("minecraft:item")) {
                JSONObject d = o.optJSONObject("minecraft:item");
                String ident = d.optJSONObject("description") != null ? d.optJSONObject("description").optString("identifier") : "";
                if (ident.isEmpty() || ident.startsWith("minecraft:")) { res.skipped++; continue; }
                JSONObject c = d.optJSONObject("components");
                if (c == null) c = new JSONObject();
                JSONObject it = new JSONObject();
                String id = idOf(ident);
                it.put("id", id);
                String name = c.optJSONObject("minecraft:display_name") != null ? c.optJSONObject("minecraft:display_name").optString("value") : "";
                if (name.isEmpty() || name.contains(".")) name = lang.getOrDefault("item." + ident + ".name", lang.getOrDefault("item." + ident, pretty(id)));
                it.put("name", name);
                Object icon = c.opt("minecraft:icon");
                String key = "";
                if (icon instanceof String) key = (String) icon;
                else if (icon instanceof JSONObject) {
                    JSONObject ic = (JSONObject) icon;
                    key = ic.optString("texture", ic.optJSONObject("textures") != null ? ic.optJSONObject("textures").optString("default") : "");
                }
                String tex = bedrockTex(rp, "item_texture.json", key);
                if (!tex.isEmpty()) it.put("texture", tex);
                Object st = c.opt("minecraft:max_stack_size");
                int stack = st instanceof Number ? ((Number) st).intValue() : st instanceof JSONObject ? ((JSONObject) st).optInt("value", 64) : 64;
                it.put("stack", Math.max(1, Math.min(64, stack)));
                JSONObject food = c.optJSONObject("minecraft:food");
                if (food != null) it.put("food", Math.max(1, food.optInt("nutrition", 2)));
                items.put(it);
            } else if (o.has("minecraft:block")) {
                JSONObject d = o.optJSONObject("minecraft:block");
                String ident = d.optJSONObject("description") != null ? d.optJSONObject("description").optString("identifier") : "";
                if (ident.isEmpty() || ident.startsWith("minecraft:")) { res.skipped++; continue; }
                JSONObject c = d.optJSONObject("components");
                if (c == null) c = new JSONObject();
                JSONObject b = new JSONObject();
                String id = idOf(ident);
                b.put("id", id);
                String name = c.optJSONObject("minecraft:display_name") != null ? c.optJSONObject("minecraft:display_name").optString("value") : "";
                if (name.isEmpty() || name.contains(".")) name = lang.getOrDefault("tile." + ident + ".name", pretty(id));
                b.put("name", name);
                Object mine = c.opt("minecraft:destructible_by_mining");
                double hard = mine instanceof JSONObject ? ((JSONObject) mine).optDouble("seconds_to_destroy", 1.5) : mine instanceof Boolean && !((Boolean) mine) ? 50 : 1.5;
                b.put("hardness", Math.max(0, Math.min(50, hard)));
                b.put("tool", "pickaxe");
                Object le = c.opt("minecraft:light_emission");
                b.put("light", le instanceof Number && ((Number) le).intValue() > 0);
                JSONObject mi = c.optJSONObject("minecraft:material_instances");
                String all = "", up = "", side = "", down = "";
                if (mi != null) {
                    JSONObject star = mi.optJSONObject("*");
                    if (star != null) all = bedrockTex(rp, "terrain_texture.json", star.optString("texture"));
                    if (mi.optJSONObject("up") != null) up = bedrockTex(rp, "terrain_texture.json", mi.optJSONObject("up").optString("texture"));
                    if (mi.optJSONObject("down") != null) down = bedrockTex(rp, "terrain_texture.json", mi.optJSONObject("down").optString("texture"));
                    for (String sd : new String[]{"north", "side", "south", "east", "west"})
                        if (side.isEmpty() && mi.optJSONObject(sd) != null) side = bedrockTex(rp, "terrain_texture.json", mi.optJSONObject(sd).optString("texture"));
                    String rm = star != null ? star.optString("render_method") : "";
                    b.put("transparent", rm.equals("alpha_test") || rm.equals("blend"));
                }
                JSONObject old = oldBlocks.get(ident);
                if (all.isEmpty() && old != null) {
                    Object t = old.opt("textures");
                    if (t instanceof String) all = bedrockTex(rp, "terrain_texture.json", (String) t);
                    else if (t instanceof JSONObject) {
                        JSONObject tj = (JSONObject) t;
                        up = bedrockTex(rp, "terrain_texture.json", tj.optString("up"));
                        down = bedrockTex(rp, "terrain_texture.json", tj.optString("down"));
                        side = bedrockTex(rp, "terrain_texture.json", tj.optString("side", tj.optString("north")));
                    }
                }
                if (!up.isEmpty() || !side.isEmpty() || !down.isEmpty()) {
                    String fill = !side.isEmpty() ? side : !all.isEmpty() ? all : up;
                    b.put("textures", new JSONObject().put("top", up.isEmpty() ? fill : up).put("side", fill).put("bottom", down.isEmpty() ? fill : down));
                } else if (!all.isEmpty()) b.put("texture", all);
                blocks.put(b);
            } else if (o.has("minecraft:recipe_shaped")) {
                JSONObject r = o.optJSONObject("minecraft:recipe_shaped");
                JSONObject out = new JSONObject().put("type", "shaped");
                out.put("pattern", r.optJSONArray("pattern") != null ? r.optJSONArray("pattern") : new JSONArray());
                JSONObject key = new JSONObject(), rk = r.optJSONObject("key");
                if (rk != null) for (java.util.Iterator<String> it = rk.keys(); it.hasNext(); ) {
                    String kk = it.next();
                    Object v = rk.opt(kk);
                    key.put(kk, ref(v instanceof JSONObject ? ((JSONObject) v).optString("item") : String.valueOf(v), ns));
                }
                out.put("key", key);
                putResult(out, r.opt("result"), ns);
                rec.put(out);
            } else if (o.has("minecraft:recipe_shapeless")) {
                JSONObject r = o.optJSONObject("minecraft:recipe_shapeless");
                JSONArray ing = new JSONArray(), ri = r.optJSONArray("ingredients");
                if (ri != null) for (int i = 0; i < ri.length(); i++) {
                    Object v = ri.opt(i);
                    String item = v instanceof JSONObject ? ((JSONObject) v).optString("item") : String.valueOf(v);
                    int n = v instanceof JSONObject ? ((JSONObject) v).optInt("count", 1) : 1;
                    for (int c = 0; c < n; c++) ing.put(ref(item, ns));
                }
                JSONObject out = new JSONObject().put("type", "shapeless").put("ingredients", ing);
                putResult(out, r.opt("result"), ns);
                rec.put(out);
            } else if (o.has("minecraft:recipe_furnace")) {
                JSONObject r = o.optJSONObject("minecraft:recipe_furnace");
                Object in = r.opt("input"), outp = r.opt("output");
                smelt.put(new JSONObject()
                        .put("input", ref(in instanceof JSONObject ? ((JSONObject) in).optString("item") : String.valueOf(in), ns))
                        .put("output", ref(outp instanceof JSONObject ? ((JSONObject) outp).optString("item") : String.valueOf(outp), ns)));
            } else if (o.has("minecraft:entity")) {
                JSONObject d = o.optJSONObject("minecraft:entity");
                String ident = d.optJSONObject("description") != null ? d.optJSONObject("description").optString("identifier") : "";
                if (ident.isEmpty() || ident.startsWith("minecraft:")) { res.skipped++; continue; }
                behaviour.put(ident, d);
            } else if (o.has("minecraft:client_entity")) {
                JSONObject d = o.optJSONObject("minecraft:client_entity");
                JSONObject desc = d.optJSONObject("description");
                if (desc != null && !desc.optString("identifier").startsWith("minecraft:")) client.put(desc.optString("identifier"), desc);
            }
        }
        for (Map.Entry<String, JSONObject> e : behaviour.entrySet()) mobs.put(bedrockMob(e.getKey(), e.getValue(), client.get(e.getKey()), ns, lang));
    }

    private final Map<String, JSONObject> behaviour = new LinkedHashMap<>(), client = new HashMap<>();
    JSONArray mobs = new JSONArray();
    private static final String[] BASES = {"chicken", "spider", "zombie", "slime", "villager", "sheep", "cow", "pig"};

    private JSONObject bedrockMob(String ident, JSONObject beh, JSONObject cli, String ns, Map<String, String> lang) throws Exception {
        String id = idOf(ident);
        JSONObject c = beh.optJSONObject("components");
        if (c == null) c = new JSONObject();
        String text = (ident + " " + c.toString()).toLowerCase(Locale.ROOT);
        String base = null;
        for (String bs : BASES) if (ident.toLowerCase(Locale.ROOT).contains(bs)) { base = bs; break; }
        if (base == null) {
            boolean hostile = text.contains("\"monster\"") || c.has("minecraft:behavior.melee_attack") || c.has("minecraft:behavior.nearest_attackable_target");
            base = hostile ? (text.contains("climb") ? "spider" : "zombie") : text.contains("can_fly") || text.contains("flying") ? "chicken"
                    : text.contains("trade") ? "villager" : text.contains("shear") ? "sheep" : text.contains("milk") ? "cow" : "pig";
        }
        JSONObject mob = new JSONObject().put("id", id).put("base", base);
        mob.put("name", lang.getOrDefault("entity." + ident + ".name", pretty(id)));
        Object hp = c.opt("minecraft:health");
        int health = hp instanceof JSONObject ? ((JSONObject) hp).optInt("max", ((JSONObject) hp).optInt("value", 10)) : 10;
        mob.put("health", Math.max(1, Math.min(1024, health)));
        mob.put("spawn", 0.1);
        JSONObject loot = c.optJSONObject("minecraft:loot");
        JSONArray drops = new JSONArray();
        if (loot != null) {
            String t = loot.optString("table");
            String k = find(t);
            JSONArray pools = json(k == null ? null : files.get(k)).optJSONArray("pools");
            if (pools != null) for (int i = 0; i < pools.length(); i++) {
                JSONArray en = pools.optJSONObject(i) != null ? pools.optJSONObject(i).optJSONArray("entries") : null;
                if (en == null) continue;
                for (int j = 0; j < en.length(); j++) {
                    JSONObject e = en.optJSONObject(j);
                    if (e == null || !"item".equals(e.optString("type"))) continue;
                    int max = 1;
                    JSONArray fn = e.optJSONArray("functions");
                    if (fn != null) for (int q = 0; q < fn.length(); q++) {
                        JSONObject f = fn.optJSONObject(q);
                        if (f != null && f.optString("function").endsWith("set_count")) {
                            Object cnt = f.opt("count");
                            max = cnt instanceof JSONObject ? ((JSONObject) cnt).optInt("max", 1) : cnt instanceof Number ? ((Number) cnt).intValue() : 1;
                        }
                    }
                    drops.put(new JSONObject().put("item", ref(e.optString("name"), ns)).put("count", Math.max(1, max)));
                }
            }
        }
        mob.put("drops", drops);
        if (cli != null) {
            JSONObject tx = cli.optJSONObject("textures");
            String texPath = tx != null ? tx.optString("default", tx.keys().hasNext() ? tx.optString(tx.keys().next()) : "") : "";
            String full = texPath.isEmpty() ? null : find(texPath + ".png");
            String tex = full == null ? "" : copyTexture(full);
            if (!tex.isEmpty()) mob.put("texture", tex);
            JSONObject geo = cli.optJSONObject("geometry");
            String gid = geo != null ? geo.optString("default", geo.keys().hasNext() ? geo.optString(geo.keys().next()) : "") : "";
            if (!gid.isEmpty() && !gid.startsWith("geometry.minecraft") && full != null) {
                String model = geometryToModel(gid, files.get(full), id);
                if (model != null) mob.put("model", model);
            }
        }
        if (res.notes.indexOf("Mobs:") < 0) res.notes.append("Mobs: body and behaviour are matched to the closest VoxelCraft mob; animations are not converted.\n");
        return mob;
    }

    /** Bedrock geometry (1.8 or 1.12+) → studio box model coloured from the texture. Bone rotations are ignored. */
    private String geometryToModel(String gid, byte[] png, String name) {
        JSONArray bones = null;
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            if (!e.getKey().endsWith(".json") || !e.getKey().contains("models")) continue;
            JSONObject o = json(e.getValue());
            JSONArray g = o.optJSONArray("minecraft:geometry");
            if (g != null) for (int i = 0; i < g.length(); i++) {
                JSONObject d = g.optJSONObject(i);
                if (d != null && d.optJSONObject("description") != null && gid.equals(d.optJSONObject("description").optString("identifier"))) bones = d.optJSONArray("bones");
            }
            for (java.util.Iterator<String> k = o.keys(); k.hasNext() && bones == null; ) {
                String key = k.next();
                if (key.equals(gid) || key.startsWith(gid + ":")) bones = o.optJSONObject(key) != null ? o.optJSONObject(key).optJSONArray("bones") : null;
            }
            if (bones != null) break;
        }
        if (bones == null) return null;
        android.graphics.Bitmap tex = png == null ? null : android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length);
        java.util.List<ModelEditorActivity.Box> boxes = new java.util.ArrayList<>();
        for (int i = 0; i < bones.length(); i++) {
            JSONObject bone = bones.optJSONObject(i);
            JSONArray cubes = bone == null ? null : bone.optJSONArray("cubes");
            if (cubes == null) continue;
            for (int j = 0; j < cubes.length(); j++) {
                JSONObject c = cubes.optJSONObject(j);
                if (c == null) continue;
                JSONArray o = c.optJSONArray("origin"), sz = c.optJSONArray("size");
                if (o == null || sz == null) continue;
                ModelEditorActivity.Box b = new ModelEditorActivity.Box();
                b.name = bone.optString("name", "bone") + (cubes.length() > 1 ? "_" + j : "");
                b.x = (float) o.optDouble(0) + 8; b.y = (float) o.optDouble(1); b.z = (float) o.optDouble(2) + 8;
                b.w = (float) Math.max(0.1, sz.optDouble(0)); b.h = (float) Math.max(0.1, sz.optDouble(1)); b.d = (float) Math.max(0.1, sz.optDouble(2));
                b.color = 0xFF808080;
                if (tex != null) {
                    int u, v, w, h;
                    Object uv = c.opt("uv");
                    if (uv instanceof JSONArray) {
                        u = (int) (((JSONArray) uv).optDouble(0) + b.d); v = (int) (((JSONArray) uv).optDouble(1) + b.d); w = (int) Math.ceil(b.w); h = (int) Math.ceil(b.h);
                    } else if (uv instanceof JSONObject && ((JSONObject) uv).optJSONObject("north") != null) {
                        JSONObject n = ((JSONObject) uv).optJSONObject("north");
                        u = (int) n.optJSONArray("uv").optDouble(0); v = (int) n.optJSONArray("uv").optDouble(1);
                        JSONArray us = n.optJSONArray("uv_size");
                        w = us == null ? 1 : (int) Math.abs(us.optDouble(0)); h = us == null ? 1 : (int) Math.abs(us.optDouble(1));
                    } else { u = 0; v = 0; w = 1; h = 1; }
                    b.color = average(tex, u, v, Math.max(1, w), Math.max(1, h));
                }
                boxes.add(b);
            }
        }
        if (boxes.isEmpty()) return null;
        try {
            ModelIO.store(res.dir, name, boxes);
            res.models++;
            return name + ".obj";
        } catch (Exception e) { return null; }
    }

    static int average(android.graphics.Bitmap t, int u, int v, int w, int h) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = v; y < v + h; y++)
            for (int x = u; x < u + w; x++) {
                if (x < 0 || y < 0 || x >= t.getWidth() || y >= t.getHeight()) continue;
                int c = t.getPixel(x, y);
                if ((c >>> 24) < 128) continue;
                r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
            }
        if (n == 0) return 0xFF808080;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    private void putResult(JSONObject out, Object r, String ns) throws Exception {
        if (r instanceof JSONArray) r = ((JSONArray) r).opt(0);
        if (r instanceof JSONObject) {
            JSONObject j = (JSONObject) r;
            out.put("result", ref(j.optString("item", j.optString("id")), ns));
            out.put("count", j.optInt("count", 1));
        } else out.put("result", ref(String.valueOf(r), ns));
    }

    // ---------------------------------------------------------------- Java
    private String javaNamespace(String stem) {
        for (String k : files.keySet()) {
            String[] p = k.split("/");
            for (int i = 0; i + 1 < p.length; i++)
                if ((p[i].equals("assets") || p[i].equals("data")) && !p[i + 1].equals("minecraft") && !p[i + 1].equals("realms"))
                    return cleanId(p[i + 1]);
        }
        return stem;
    }

    private void java(String ns, JSONArray blocks, JSONArray items, JSONArray rec, JSONArray smelt, JSONObject manifest) throws Exception {
        String meta = find("pack.mcmeta");
        if (meta != null) {
            Object d = json(files.get(meta)).optJSONObject("pack") != null ? json(files.get(meta)).optJSONObject("pack").opt("description") : null;
            if (d instanceof String) manifest.put("description", ((String) d).replaceAll("§.", ""));
        }
        Map<String, String> names = new HashMap<>();
        for (String k : files.keySet()) {
            if (k.matches(".*assets/[^/]+/lang/en_us\\.json")) {
                JSONObject l = json(files.get(k));
                for (java.util.Iterator<String> it = l.keys(); it.hasNext(); ) { String kk = it.next(); names.put(kk, l.optString(kk)); }
            }
        }
        boolean vanillaSkipped = false;
        java.util.Set<String> usedTextures = new HashSet<>();
        // 1) blocks from blockstates → block models (own namespaces only)
        java.util.regex.Pattern bsP = java.util.regex.Pattern.compile("(.*)assets/([^/]+)/blockstates/([^/]+)\\.json");
        java.util.Set<String> blockIds = new HashSet<>();
        for (String k : new java.util.ArrayList<>(files.keySet())) {
            java.util.regex.Matcher m = bsP.matcher(k);
            if (!m.matches()) continue;
            if (m.group(2).equals("minecraft")) { res.skipped++; vanillaSkipped = true; continue; }
            String root = m.group(1), id = cleanId(m.group(3));
            JSONObject bs = json(files.get(k));
            String modelRef = firstModel(bs);
            JSONObject b = new JSONObject().put("id", id).put("name", names.getOrDefault("block." + m.group(2) + "." + m.group(3), pretty(id)))
                    .put("hardness", 1.5).put("tool", "pickaxe");
            Map<String, String> tex = new HashMap<>();
            JSONArray elements = resolveModel(root, modelRef, tex, 0);
            String all = tex.getOrDefault("all", tex.get("texture"));
            String top = tex.getOrDefault("top", tex.get("end")), bottom = tex.getOrDefault("bottom", tex.get("end")), side = tex.get("side");
            if (elements != null && elements.length() > 0) {
                String any = all != null ? all : side != null ? side : top != null ? top : tex.getOrDefault("particle", tex.values().isEmpty() ? null : tex.values().iterator().next());
                String model = elementsToModel(root, elements, tex, id);
                if (model != null) b.put("model", model);
                if (any != null) { String t = javaTex(root, any); if (!t.isEmpty()) { b.put("texture", t); usedTextures.add(t); } }
            } else if (side != null || top != null) {
                String fill = javaTex(root, side != null ? side : top);
                String t1 = top != null ? javaTex(root, top) : fill, t3 = bottom != null ? javaTex(root, bottom) : t1;
                b.put("textures", new JSONObject().put("top", t1).put("side", fill).put("bottom", t3));
                usedTextures.add(t1); usedTextures.add(fill); usedTextures.add(t3);
            } else {
                String any = all != null ? all : tex.get("particle");
                if (any != null) { String t = javaTex(root, any); if (!t.isEmpty()) { b.put("texture", t); usedTextures.add(t); } }
            }
            if (modelRef != null && modelRef.contains("glass") || (all != null && (all.contains("glass") || all.contains("leaves")))) b.put("transparent", true);
            String drop = javaDrop(m.group(2), m.group(3), ns);
            if (drop != null && !drop.equals(ns + ":" + id)) b.put("drop", drop);
            blocks.put(b);
            blockIds.add(id);
        }
        // 2) items from item models (layer0)
        java.util.regex.Pattern imP = java.util.regex.Pattern.compile("(.*)assets/([^/]+)/models/item/([^/]+)\\.json");
        for (String k : new java.util.ArrayList<>(files.keySet())) {
            java.util.regex.Matcher m = imP.matcher(k);
            if (!m.matches() || m.group(2).equals("minecraft")) continue;
            String id = cleanId(m.group(3));
            if (blockIds.contains(id)) continue;
            JSONObject mo = json(files.get(k));
            JSONObject t = mo.optJSONObject("textures");
            if (t == null || !t.has("layer0")) continue;
            String tx = javaTex(m.group(1), t.optString("layer0"));
            usedTextures.add(tx);
            items.put(new JSONObject().put("id", id).put("name", names.getOrDefault("item." + m.group(2) + "." + m.group(3), pretty(id))).put("texture", tx).put("stack", 64));
        }
        // 3) loose textures (resource packs without models)
        for (String k : new java.util.ArrayList<>(files.keySet())) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(".*assets/([^/]+)/textures/(block|blocks|item|items)/([^/]+)\\.png").matcher(k);
            if (!m.matches()) continue;
            if (m.group(1).equals("minecraft")) { res.skipped++; vanillaSkipped = true; continue; }
            if (copied.containsKey(k) && usedTextures.contains(copied.get(k))) continue;
            String id = cleanId(m.group(3));
            if (blockIds.contains(id)) continue;
            String tex = copyTexture(k);
            boolean block = m.group(2).startsWith("block");
            String name = names.getOrDefault((block ? "block." : "item.") + m.group(1) + "." + m.group(3), pretty(id));
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("texture", tex);
            if (block) blocks.put(o.put("hardness", 1.5).put("tool", "pickaxe"));
            else items.put(o.put("stack", 64));
        }
        // 4) Java shader packs (OptiFine / Iris): kept as originals, VoxelCraft numbers to tune
        boolean shaderPack = false;
        for (String k : files.keySet()) if (k.matches("(.*/)?shaders/.*\\.(fsh|vsh|glsl)") || k.endsWith("shaders.properties")) { shaderPack = true; break; }
        if (shaderPack) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                int i = e.getKey().indexOf("shaders/");
                if (i < 0) continue;
                File f = new File(res.dir, "shaders/original/" + e.getKey().substring(i + 8));
                f.getParentFile().mkdirs();
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(e.getValue()); }
            }
            Project.write(new File(res.dir, "shaders/shader.json"), new JSONObject().put("name", manifest.optString("name", "Imported shader"))
                    .put("saturation", 1.22).put("contrast", 1.08).put("warmth", 0.1).put("vignette", 0.3).put("glow", 0.35)
                    .put("shade", new JSONArray().put(0.84).put(0.9).put(1.06)).put("fog_tint", new JSONArray().put(1).put(1).put(1)).put("fog_strength", 1));
            res.notes.append("Java shader pack: desktop GLSL cannot run on phones. Its files are kept in shaders/original/; tune the look in Shaders.\n");
        }
        if (vanillaSkipped) res.notes.append("Vanilla texture replacements are skipped: VoxelCraft has its own textures.\n");
        for (String k : files.keySet()) {
            if (!k.matches(".*data/[^/]+/recipes?/.*\\.json")) continue;
            JSONObject r = json(files.get(k));
            String type = r.optString("type");
            if (type.endsWith("crafting_shaped")) {
                JSONObject key = new JSONObject(), rk = r.optJSONObject("key");
                if (rk != null) for (java.util.Iterator<String> it = rk.keys(); it.hasNext(); ) {
                    String kk = it.next();
                    Object v = rk.opt(kk);
                    if (v instanceof JSONArray) v = ((JSONArray) v).opt(0);
                    key.put(kk, ref(v instanceof JSONObject ? ((JSONObject) v).optString("item") : String.valueOf(v), ns));
                }
                JSONObject out = new JSONObject().put("type", "shaped").put("pattern", r.optJSONArray("pattern")).put("key", key);
                putResult(out, r.opt("result"), ns);
                rec.put(out);
            } else if (type.endsWith("crafting_shapeless")) {
                JSONArray ing = new JSONArray(), ri = r.optJSONArray("ingredients");
                if (ri != null) for (int i = 0; i < ri.length(); i++) {
                    Object v = ri.opt(i);
                    if (v instanceof JSONArray) v = ((JSONArray) v).opt(0);
                    ing.put(ref(v instanceof JSONObject ? ((JSONObject) v).optString("item") : String.valueOf(v), ns));
                }
                JSONObject out = new JSONObject().put("type", "shapeless").put("ingredients", ing);
                putResult(out, r.opt("result"), ns);
                rec.put(out);
            } else if (type.endsWith("smelting") || type.endsWith("blasting") || type.endsWith("smoking") || type.endsWith("campfire_cooking")) {
                Object in = r.opt("ingredient");
                if (in instanceof JSONArray) in = ((JSONArray) in).opt(0);
                Object outp = r.opt("result");
                smelt.put(new JSONObject()
                        .put("input", ref(in instanceof JSONObject ? ((JSONObject) in).optString("item") : String.valueOf(in), ns))
                        .put("output", ref(outp instanceof JSONObject ? ((JSONObject) outp).optString("id", ((JSONObject) outp).optString("item")) : String.valueOf(outp), ns)));
            } else res.skipped++;
        }
        if (find(".class") == null) for (String k : files.keySet()) if (k.endsWith(".class")) { res.notes.append("Java mod code (.class) cannot be converted, only its textures and recipes.\n"); break; }
    }

    // ---------------------------------------------------------------- Java helpers
    private static String firstModel(JSONObject bs) {
        JSONObject v = bs.optJSONObject("variants");
        if (v != null && v.keys().hasNext()) {
            Object x = v.opt(v.keys().next());
            if (x instanceof JSONArray) x = ((JSONArray) x).opt(0);
            if (x instanceof JSONObject) return ((JSONObject) x).optString("model", null);
        }
        JSONArray mp = bs.optJSONArray("multipart");
        if (mp != null && mp.optJSONObject(0) != null) {
            Object x = mp.optJSONObject(0).opt("apply");
            if (x instanceof JSONArray) x = ((JSONArray) x).opt(0);
            if (x instanceof JSONObject) return ((JSONObject) x).optString("model", null);
        }
        return null;
    }

    /** Follows the parent chain of a model in the pack; fills texture variables; returns the elements, if any. */
    private JSONArray resolveModel(String root, String ref, Map<String, String> tex, int depth) {
        if (ref == null || depth > 8) return null;
        String ns2 = ref.contains(":") ? ref.substring(0, ref.indexOf(':')) : "minecraft";
        String path = ref.contains(":") ? ref.substring(ref.indexOf(':') + 1) : ref;
        byte[] b = files.get(root + "assets/" + ns2 + "/models/" + path + ".json");
        if (b == null) return null;
        JSONObject m = json(b);
        JSONObject t = m.optJSONObject("textures");
        if (t != null) for (java.util.Iterator<String> k = t.keys(); k.hasNext(); ) { String key = k.next(); if (!tex.containsKey(key)) tex.put(key, t.optString(key)); }
        JSONArray el = m.optJSONArray("elements");
        JSONArray parent = resolveModel(root, m.optString("parent", null), tex, depth + 1);
        return el != null ? el : parent;
    }

    private String resolveVar(Map<String, String> tex, String v) {
        for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) v = tex.get(v.substring(1));
        return v;
    }

    /** Texture reference "ns:block/x" → copied flat file name. */
    private String javaTex(String root, String ref) {
        if (ref == null) return "";
        String ns2 = ref.contains(":") ? ref.substring(0, ref.indexOf(':')) : "minecraft";
        if (ns2.equals("minecraft")) return "";
        String path = ref.contains(":") ? ref.substring(ref.indexOf(':') + 1) : ref;
        return copyTexture(root + "assets/" + ns2 + "/textures/" + path + ".png");
    }

    private String elementsToModel(String root, JSONArray el, Map<String, String> tex, String name) {
        java.util.List<ModelEditorActivity.Box> boxes = new java.util.ArrayList<>();
        Map<String, android.graphics.Bitmap> cache = new HashMap<>();
        for (int i = 0; i < el.length(); i++) {
            JSONObject e = el.optJSONObject(i);
            if (e == null) continue;
            JSONArray f = e.optJSONArray("from"), t = e.optJSONArray("to");
            if (f == null || t == null) continue;
            ModelEditorActivity.Box b = new ModelEditorActivity.Box();
            b.name = e.optString("name", "part" + i);
            b.x = (float) f.optDouble(0); b.y = (float) f.optDouble(1); b.z = (float) f.optDouble(2);
            b.w = (float) Math.max(0.1, t.optDouble(0) - b.x); b.h = (float) Math.max(0.1, t.optDouble(1) - b.y); b.d = (float) Math.max(0.1, t.optDouble(2) - b.z);
            b.color = 0xFF808080;
            JSONObject faces = e.optJSONObject("faces");
            if (faces != null && faces.keys().hasNext()) {
                JSONObject face = faces.optJSONObject(faces.has("north") ? "north" : faces.keys().next());
                String ref = resolveVar(tex, face == null ? null : face.optString("texture"));
                if (ref != null && !ref.startsWith("minecraft:") && ref.contains(":")) {
                    android.graphics.Bitmap bm = cache.get(ref);
                    if (bm == null) {
                        byte[] png = files.get(root + "assets/" + ref.substring(0, ref.indexOf(':')) + "/textures/" + ref.substring(ref.indexOf(':') + 1) + ".png");
                        if (png != null) cache.put(ref, bm = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length));
                    }
                    if (bm != null) {
                        JSONArray uv = face.optJSONArray("uv");
                        float sx = bm.getWidth() / 16f, sy = bm.getHeight() / 16f;
                        int u0 = uv == null ? 0 : (int) (Math.min(uv.optDouble(0), uv.optDouble(2)) * sx), v0 = uv == null ? 0 : (int) (Math.min(uv.optDouble(1), uv.optDouble(3)) * sy);
                        int w = uv == null ? bm.getWidth() : Math.max(1, (int) (Math.abs(uv.optDouble(2) - uv.optDouble(0)) * sx));
                        int h = uv == null ? bm.getHeight() : Math.max(1, (int) (Math.abs(uv.optDouble(3) - uv.optDouble(1)) * sy));
                        b.color = average(bm, u0, v0, w, h);
                    }
                }
            }
            boxes.add(b);
        }
        if (boxes.isEmpty()) return null;
        try {
            ModelIO.store(res.dir, name, boxes);
            res.models++;
            return name + ".obj";
        } catch (Exception e) { return null; }
    }

    /** First item a block's loot table drops (data/<ns>/loot_table[s]/blocks/<id>.json). */
    private String javaDrop(String bns, String id, String ns) {
        String k = null;
        for (String c : files.keySet()) if (c.endsWith("data/" + bns + "/loot_table/blocks/" + id + ".json") || c.endsWith("data/" + bns + "/loot_tables/blocks/" + id + ".json")) { k = c; break; }
        if (k == null) return null;
        JSONArray pools = json(files.get(k)).optJSONArray("pools");
        if (pools == null) return null;
        for (int i = 0; i < pools.length(); i++) {
            JSONArray en = pools.optJSONObject(i) == null ? null : pools.optJSONObject(i).optJSONArray("entries");
            if (en == null) continue;
            for (int j = 0; j < en.length(); j++) {
                JSONObject e = en.optJSONObject(j);
                if (e == null) continue;
                if (e.optString("type").endsWith("alternatives") && e.optJSONArray("children") != null) e = e.optJSONArray("children").optJSONObject(e.optJSONArray("children").length() - 1);
                if (e != null && e.optString("type").endsWith("item")) return ref(e.optString("name"), ns);
            }
        }
        return null;
    }
}
