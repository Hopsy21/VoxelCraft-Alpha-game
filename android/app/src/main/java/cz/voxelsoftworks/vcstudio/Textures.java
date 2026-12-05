package cz.voxelsoftworks.vcstudio;

import android.graphics.Bitmap;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Procedural 16×16 starter textures (no outside art) and texture usage lookups. */
final class Textures {
    static final int ORE = 0, GEM = 1, BRICKS = 2, BERRIES = 3, PIE = 4, SANDWICH = 5, LAMP = 6, TILES = 7, PILLAR = 8, PLAIN = 9;

    private Textures() {}

    private static int shade(int c, float f) {
        return Color.argb(Color.alpha(c), Math.min(255, (int) (Color.red(c) * f)), Math.min(255, (int) (Color.green(c) * f)), Math.min(255, (int) (Color.blue(c) * f)));
    }

    private static int noise(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 982451653;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0xFF;
    }

    static int[] make(int pattern, int c) {
        int[] px = new int[256];
        int stone = Color.rgb(120, 120, 124);
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                int n = noise(x, y, pattern);
                float v = 0.85f + n / 255f * 0.25f;
                int o;
                switch (pattern) {
                    case ORE: {
                        o = shade(stone, v);
                        boolean spot = ((x / 3 + y / 3) % 3 == 0) && n > 110 && x > 1 && x < 14 && y > 1 && y < 14;
                        if (spot) o = shade(c, v + 0.1f);
                        break;
                    }
                    case GEM: {
                        int dx = Math.abs(x * 2 - 15), dy = Math.abs(y * 2 - 15);
                        if (dx + dy < 14) o = shade(c, (x < 8 && y < 8 ? 1.25f : 0.95f) * (dx + dy < 5 ? 1.15f : 1f));
                        else if (dx + dy < 16) o = shade(c, 0.55f);
                        else o = 0;
                        break;
                    }
                    case BRICKS: {
                        int row = y / 4, off = (row % 2) * 4;
                        boolean mortar = y % 4 == 3 || (x + off) % 8 == 7;
                        o = mortar ? shade(c, 0.6f) : shade(c, v);
                        break;
                    }
                    case TILES: {
                        boolean edge = x % 8 == 0 || y % 8 == 0;
                        o = edge ? shade(c, 0.65f) : shade(c, v + ((x % 8 == 1 || y % 8 == 1) ? 0.15f : 0));
                        break;
                    }
                    case PILLAR: {
                        boolean groove = x % 4 == 0 || y < 2 || y > 13;
                        o = groove ? shade(c, 0.75f) : shade(c, v);
                        break;
                    }
                    case LAMP: {
                        boolean frame = x == 0 || y == 0 || x == 15 || y == 15 || x == 7 || y == 7 || x == 8 || y == 8;
                        o = frame ? Color.rgb(70, 60, 50) : shade(c, 0.9f + (16 - Math.abs(x - 7) - Math.abs(y - 7)) / 40f);
                        break;
                    }
                    case BERRIES: {
                        int[][] b = {{5, 6}, {10, 5}, {8, 10}, {4, 11}, {11, 11}};
                        o = 0;
                        for (int[] q : b) {
                            int d = (x - q[0]) * (x - q[0]) + (y - q[1]) * (y - q[1]);
                            if (d <= 5) o = shade(c, d <= 1 && x < q[0] ? 1.4f : v);
                        }
                        if (o == 0 && y >= 1 && y <= 4 && Math.abs(x - 8) <= (4 - y)) o = Color.rgb(70, 140, 50);
                        break;
                    }
                    case PIE: {
                        boolean in = y > 6 && y < 14 && x > 0 && x < 15;
                        o = !in ? 0 : y == 7 ? shade(c, 1.15f) : y > 11 ? shade(c, 0.75f) : ((x + y) % 4 == 0 ? Color.rgb(180, 40, 70) : shade(c, v));
                        break;
                    }
                    case SANDWICH: {
                        if (y < 4 || y > 12 || x < 1 || x > 14) o = 0;
                        else if (y < 6 || y > 10) o = shade(Color.rgb(220, 170, 100), v);
                        else if (y == 6) o = shade(c, v);
                        else if (y < 9) o = shade(Color.rgb(200, 70, 60), v);
                        else o = shade(Color.rgb(250, 220, 90), v);
                        break;
                    }
                    default: o = shade(c, v);
                }
                px[y * 16 + x] = o;
            }
        return px;
    }

    static void paint(Project p, String file, int pattern, int color) throws Exception {
        File f = p.texture(file);
        f.getParentFile().mkdirs();
        Bitmap b = Bitmap.createBitmap(make(pattern, color), 16, 16, Bitmap.Config.ARGB_8888);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    /** Names of blocks/items/mobs that use this texture file. */
    static List<String> usedBy(Project p, String file) {
        List<String> r = new ArrayList<>();
        JSONArray[] all = {p.blocks(), p.items(), p.mobs()};
        for (JSONArray a : all)
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                boolean uses = file.equals(o.optString("texture")) || file.equals(o.optString("face"));
                JSONObject t = o.optJSONObject("textures");
                if (t != null) uses |= file.equals(t.optString("top")) || file.equals(t.optString("side")) || file.equals(t.optString("bottom"));
                if (uses) r.add(o.optString("name", o.optString("id")));
            }
        return r;
    }
}
