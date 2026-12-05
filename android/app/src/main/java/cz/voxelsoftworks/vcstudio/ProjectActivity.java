package cz.voxelsoftworks.vcstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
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

/** One add-on: overview, blocks, items, recipes and build. */
public class ProjectActivity extends Activity {
    private Project p;
    private LinearLayout body;
    private String tab = "Overview";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Project.open(new File(getIntent().getStringExtra("dir")));
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.title(this, p.name()));
        LinearLayout tabs = Ui.row(this);
        for (String t : new String[]{"Overview", "Blocks", "Items", "Recipes", "Build"}) {
            TextView tv = Ui.text(this, t, 14, Ui.TEXT);
            tv.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            tv.setOnClickListener(v -> { tab = t; show(); });
            tabs.addView(tv);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.addView(tabs);
        root.addView(hs);
        ScrollView sv = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        body.removeAllViews();
        body.addView(Ui.text(this, tab, 18, Ui.GOLD));
        switch (tab) {
            case "Overview": overview(); break;
            case "Blocks": entries(p.blocks(), true); break;
            case "Items": entries(p.items(), false); break;
            case "Recipes": recipes(); break;
            default: build();
        }
    }

    private void save() {
        try { p.save(); } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
    }

    // ---- Overview ----
    private void overview() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText name = Ui.field(this, f, "Name", p.manifest.optString("name"), false);
        EditText ver = Ui.field(this, f, "Version", p.manifest.optString("version", "1.0.0"), false);
        EditText author = Ui.field(this, f, "Author", p.manifest.optString("author"), false);
        EditText desc = Ui.field(this, f, "Description", p.manifest.optString("description"), false);
        f.addView(Ui.text(this, "Namespace: " + p.namespace(), 13, Ui.DIM));
        f.addView(Ui.button(this, "Save", Ui.GREEN, v -> {
            try {
                p.manifest.put("name", name.getText().toString());
                p.manifest.put("version", ver.getText().toString());
                p.manifest.put("author", author.getText().toString());
                p.manifest.put("description", desc.getText().toString());
            } catch (JSONException ignored) {}
            save();
            toast("Saved");
        }));
        body.addView(Ui.card(this, f));
    }

    // ---- Blocks & items ----
    private void entries(JSONArray arr, boolean block) {
        body.addView(Ui.button(this, block ? "+ Add block" : "+ Add item", Ui.GREEN, v -> edit(arr, -1, block)));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            int idx = i;
            LinearLayout r = Ui.row(this);
            ImageView img = new ImageView(this);
            Bitmap bm = loadTex(texOf(o));
            if (bm != null) img.setImageBitmap(Bitmap.createScaledBitmap(bm, 64, 64, false));
            r.addView(img, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(Ui.dp(this, 12), 0, 0, 0);
            c.addView(Ui.text(this, o.optString("name", "?"), 16, Ui.TEXT));
            c.addView(Ui.text(this, p.namespace() + ":" + o.optString("id"), 12, Ui.DIM));
            r.addView(c);
            android.view.View card = Ui.card(this, r);
            card.setOnClickListener(v -> edit(arr, idx, block));
            card.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Delete " + o.optString("name") + "?")
                        .setPositiveButton("Delete", (x, y) -> { arr.remove(idx); save(); show(); })
                        .setNegativeButton("Cancel", null).show();
                return true;
            });
            body.addView(card);
        }
    }

    private String texOf(JSONObject o) {
        Object t = o.opt("texture");
        if (t instanceof String) return (String) t;
        if (t instanceof JSONObject) return ((JSONObject) t).optString("all", ((JSONObject) t).optString("side"));
        return o.optString("id") + ".png";
    }

    private Bitmap loadTex(String name) {
        if (name == null || name.isEmpty()) return null;
        File f = p.texture(name.endsWith(".png") ? name : name + ".png");
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    private void edit(JSONArray arr, int idx, boolean block) {
        JSONObject o = idx >= 0 ? arr.optJSONObject(idx) : new JSONObject();
        LinearLayout f = Ui.column(this);
        EditText name = Ui.field(this, f, "Name", o.optString("name", block ? "New Block" : "New Item"), false);
        EditText id = Ui.field(this, f, "Id (a-z, 0-9, _)", o.optString("id", block ? "new_block" : "new_item"), false);
        EditText tex = Ui.field(this, f, "Texture file", texOf(o).isEmpty() ? "" : texOf(o), false);
        EditText a, bfield, c;
        CheckBox transparent = null;
        if (block) {
            a = Ui.field(this, f, "Hardness", String.valueOf(o.optDouble("hardness", 1.5)), true);
            bfield = Ui.field(this, f, "Tool (pickaxe, axe, shovel, none)", o.optString("tool", "pickaxe"), false);
            c = Ui.field(this, f, "Light (0-15)", String.valueOf(o.optInt("light", 0)), true);
            transparent = Ui.check(this, f, "Transparent", o.optBoolean("transparent", false));
        } else {
            a = Ui.field(this, f, "Max stack", String.valueOf(o.optInt("stack", 64)), true);
            bfield = Ui.field(this, f, "Food (hunger restored, 0 = not food)", String.valueOf(o.optInt("food", 0)), true);
            c = null;
        }
        CheckBox tr = transparent;
        AlertDialog d = new AlertDialog.Builder(this).setTitle(idx >= 0 ? "Edit" : "New")
                .setView(wrap(f))
                .setPositiveButton("Save", (x, y) -> {
                    try {
                        o.put("name", name.getText().toString().trim());
                        o.put("id", id.getText().toString().trim());
                        String t = tex.getText().toString().trim();
                        if (t.isEmpty()) t = id.getText().toString().trim() + ".png";
                        if (!t.endsWith(".png")) t += ".png";
                        o.put("texture", t);
                        if (block) {
                            o.put("hardness", num(a, 1.5));
                            o.put("tool", bfield.getText().toString().trim());
                            o.put("light", (int) num(c, 0));
                            o.put("transparent", tr.isChecked());
                        } else {
                            o.put("stack", (int) num(a, 64));
                            int food = (int) num(bfield, 0);
                            if (food > 0) o.put("food", food); else o.remove("food");
                        }
                        if (idx < 0) arr.put(o);
                    } catch (JSONException ignored) {}
                    save();
                    show();
                })
                .setNeutralButton("Paint texture", null)
                .setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            String t = tex.getText().toString().trim();
            if (t.isEmpty()) t = id.getText().toString().trim() + ".png";
            if (!t.endsWith(".png")) t += ".png";
            tex.setText(t);
            startActivity(new Intent(this, PixelEditorActivity.class).putExtra("file", p.texture(t).getAbsolutePath()));
        }));
        d.show();
    }

    private static double num(EditText e, double def) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return def; }
    }

    private ScrollView wrap(android.view.View v) {
        ScrollView s = new ScrollView(this);
        s.addView(v);
        return s;
    }

    // ---- Recipes ----
    private void recipes() {
        JSONArray arr = p.recipeList();
        body.addView(Ui.button(this, "+ Add shaped recipe", Ui.GREEN, v -> editRecipe(arr, -1)));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r == null) continue;
            int idx = i;
            JSONObject res = r.optJSONObject("result");
            String out = res != null ? res.optString("item") + " ×" + res.optInt("count", 1) : "?";
            JSONArray pat = r.optJSONArray("pattern");
            StringBuilder sb = new StringBuilder();
            if (pat != null) for (int k = 0; k < pat.length(); k++) sb.append(pat.optString(k)).append('\n');
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.addView(Ui.text(this, "→ " + out, 16, Ui.TEXT));
            TextView pt = Ui.text(this, sb.toString().trim(), 14, Ui.DIM);
            pt.setTypeface(android.graphics.Typeface.MONOSPACE);
            c.addView(pt);
            android.view.View card = Ui.card(this, c);
            card.setOnClickListener(v -> editRecipe(arr, idx));
            card.setOnLongClickListener(v -> { arr.remove(idx); save(); show(); toast("Recipe deleted"); return true; });
            body.addView(card);
        }
    }

    private void editRecipe(JSONArray arr, int idx) {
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
        JSONObject res = r.optJSONObject("result");
        LinearLayout f = Ui.column(this);
        f.addView(Ui.text(this, "Pattern: up to 3 rows of 3 letters, space = empty", 13, Ui.DIM));
        EditText r1 = Ui.field(this, f, "Row 1", rows[0], false);
        EditText r2 = Ui.field(this, f, "Row 2", rows[1], false);
        EditText r3 = Ui.field(this, f, "Row 3", rows[2], false);
        EditText keys = Ui.field(this, f, "Keys (G=" + p.namespace() + ":gem, S=stick)", ks.toString(), false);
        EditText item = Ui.field(this, f, "Result item", res != null ? res.optString("item") : p.namespace() + ":", false);
        EditText count = Ui.field(this, f, "Count", String.valueOf(res != null ? res.optInt("count", 1) : 1), true);
        new AlertDialog.Builder(this).setTitle("Shaped recipe").setView(wrap(f))
                .setPositiveButton("Save", (x, y) -> {
                    try {
                        JSONArray np = new JSONArray();
                        for (EditText e : new EditText[]{r1, r2, r3}) {
                            String s = e.getText().toString();
                            if (!s.trim().isEmpty()) np.put(s);
                        }
                        JSONObject nk = new JSONObject();
                        for (String part : keys.getText().toString().split(",")) {
                            String[] kv = part.split("=", 2);
                            if (kv.length == 2 && kv[0].trim().length() == 1) nk.put(kv[0].trim(), kv[1].trim());
                        }
                        JSONObject nr = new JSONObject();
                        nr.put("item", item.getText().toString().trim());
                        nr.put("count", (int) num(count, 1));
                        r.put("type", "shaped");
                        r.put("pattern", np);
                        r.put("key", nk);
                        r.put("result", nr);
                        if (idx < 0) arr.put(r);
                    } catch (JSONException ignored) {}
                    save();
                    show();
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---- Build ----
    private void build() {
        TextView out = Ui.text(this, "", 14, Ui.TEXT);
        body.addView(Ui.button(this, "Check", Ui.CARD, v -> {
            String r = Core.check(p.dir.getAbsolutePath());
            out.setText(r.isEmpty() ? "✓ No problems found." : r);
            out.setTextColor(r.contains("E ") ? Ui.RED : r.isEmpty() ? Ui.GREEN : Ui.GOLD);
        }));
        body.addView(Ui.button(this, "Build .vcaddon", Ui.GREEN, v -> {
            save();
            File tmp = new File(getCacheDir(), p.namespace() + ".vcaddon");
            String err = Core.build(p.dir.getAbsolutePath(), tmp.getAbsolutePath());
            if (!err.isEmpty()) { out.setText(err); out.setTextColor(Ui.RED); return; }
            try {
                String where = export(tmp);
                out.setText("✓ Built: " + where + "\n\nOpen VoxelCraft → Mods → Import, and pick this file.");
                out.setTextColor(Ui.GREEN);
            } catch (Exception e) {
                out.setText("Export failed: " + e.getMessage());
                out.setTextColor(Ui.RED);
            }
        }));
        body.addView(Ui.card(this, out));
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
            try (InputStream in = new FileInputStream(src); OutputStream o = getContentResolver().openOutputStream(u)) {
                copy(in, o);
            }
            return "Download/VoxelCraft/" + name;
        }
        File dst = new File(getExternalFilesDir(null), name);
        try (InputStream in = new FileInputStream(src); OutputStream o = new FileOutputStream(dst)) {
            copy(in, o);
        }
        return dst.getAbsolutePath();
    }

    private static void copy(InputStream in, OutputStream o) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
