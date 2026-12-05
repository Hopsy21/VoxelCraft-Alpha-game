package cz.voxelsoftworks.vcstudio;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** A project folder: manifest.json, content.json, recipes/<ns>.json, textures/mod/*.png. */
final class Project {
    final File dir;
    JSONObject manifest, content, recipes;

    private Project(File dir) { this.dir = dir; }

    static Project open(File dir) {
        Project p = new Project(dir);
        p.manifest = read(new File(dir, "manifest.json"));
        p.content = read(new File(dir, "content.json"));
        p.recipes = read(p.recipesFile());
        return p;
    }

    String name() { return manifest.optString("name", dir.getName()); }
    String namespace() { return content.optString("namespace", dir.getName()); }
    JSONArray blocks() { return arr(content, "blocks"); }
    JSONArray items() { return arr(content, "items"); }
    JSONArray mobs() { return arr(content, "mobs"); }
    JSONArray recipeList() { return arr(recipes, "recipes"); }
    JSONArray smelting() { return arr(recipes, "smelting"); }
    File texture(String name) { return new File(dir, "textures/mod/" + name); }
    File recipesFile() { return new File(dir, "recipes/" + (content != null ? namespace() : dir.getName()) + ".json"); }

    void save() throws IOException {
        write(new File(dir, "manifest.json"), manifest);
        write(new File(dir, "content.json"), content);
        write(recipesFile(), recipes);
    }

    private static JSONArray arr(JSONObject o, String key) {
        JSONArray a = o.optJSONArray(key);
        if (a == null) {
            a = new JSONArray();
            try { o.put(key, a); } catch (JSONException ignored) {}
        }
        return a;
    }

    static JSONObject read(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            return new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }

    static void write(File f, JSONObject o) throws IOException {
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(o.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
