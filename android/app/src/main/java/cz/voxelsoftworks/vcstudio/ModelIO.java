package cz.voxelsoftworks.vcstudio;

import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Box models: the studio source (JSON), OBJ+MTL for VoxelCraft, and lists other converters can fill. */
final class ModelIO {
    private ModelIO() {}

    static List<ModelEditorActivity.Box> load(File src) {
        List<ModelEditorActivity.Box> boxes = new ArrayList<>();
        JSONArray a = Project.read(src).optJSONArray("boxes");
        if (a == null) return boxes;
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.optJSONObject(i);
            if (j == null) continue;
            ModelEditorActivity.Box b = new ModelEditorActivity.Box();
            b.name = j.optString("name", "box");
            b.x = (float) j.optDouble("x"); b.y = (float) j.optDouble("y"); b.z = (float) j.optDouble("z");
            b.w = (float) j.optDouble("w", 4); b.h = (float) j.optDouble("h", 4); b.d = (float) j.optDouble("d", 4);
            b.color = j.optInt("color", Color.GRAY);
            boxes.add(b);
        }
        return boxes;
    }

    static void save(File src, List<ModelEditorActivity.Box> boxes) throws Exception {
        JSONArray a = new JSONArray();
        for (ModelEditorActivity.Box b : boxes)
            a.put(new JSONObject().put("name", b.name).put("x", b.x).put("y", b.y).put("z", b.z)
                    .put("w", b.w).put("h", b.h).put("d", b.d).put("color", b.color));
        Project.write(src, new JSONObject().put("boxes", a));
    }

    /** OBJ in block units (16 px = 1.0) plus a .mtl giving every box its colour. */
    static void writeObj(File objFile, String name, List<ModelEditorActivity.Box> boxes) throws Exception {
        objFile.getParentFile().mkdirs();
        StringBuilder obj = new StringBuilder("# Made with VC Addon Studio\nmtllib " + name + ".mtl\n");
        StringBuilder mtl = new StringBuilder();
        int base = 1, k = 0;
        int[][] faces = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {0, 4, 7, 3}, {1, 2, 6, 5}};
        for (ModelEditorActivity.Box b : boxes) {
            String m = "m" + (k++);
            mtl.append("newmtl ").append(m).append("\nKd ").append(Color.red(b.color) / 255f).append(' ')
                    .append(Color.green(b.color) / 255f).append(' ').append(Color.blue(b.color) / 255f).append("\n\n");
            float x0 = b.x / 16, y0 = b.y / 16, z0 = b.z / 16, x1 = (b.x + b.w) / 16, y1 = (b.y + b.h) / 16, z1 = (b.z + b.d) / 16;
            float[][] v = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
            obj.append("o ").append(b.name.replaceAll("\\s", "_")).append("\nusemtl ").append(m).append('\n');
            for (float[] p : v) obj.append("v ").append(p[0]).append(' ').append(p[1]).append(' ').append(p[2]).append('\n');
            for (int[] fc : faces)
                obj.append("f ").append(base + fc[0]).append(' ').append(base + fc[1]).append(' ').append(base + fc[2]).append(' ').append(base + fc[3]).append('\n');
            base += 8;
        }
        try (FileOutputStream o = new FileOutputStream(objFile)) { o.write(obj.toString().getBytes(StandardCharsets.UTF_8)); }
        try (FileOutputStream o = new FileOutputStream(new File(objFile.getParentFile(), name + ".mtl"))) { o.write(mtl.toString().getBytes(StandardCharsets.UTF_8)); }
    }

    /** Saves both the editable source and the OBJ for a project model. */
    static void store(File projectDir, String name, List<ModelEditorActivity.Box> boxes) throws Exception {
        save(ModelEditorActivity.srcOf(projectDir, name), boxes);
        writeObj(new File(projectDir, "models/" + name + ".obj"), name, boxes);
    }
}
