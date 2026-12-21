// Renders the two quarter-block variants (A: full height, B: half height cubes) for a side-by-side decision.
// The B picture is a mock-up drawn straight into the scene (the engine has no half-height quarter yet).
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "engine/Blocks.h"
#include "engine/Mesher.h"
#include "engine/Player.h"
#include "engine/TexturePack.h"
#include "engine/World.h"
#include "engine/GenConfig.h"

using namespace vc;

void writePng(const std::string& path, int w, int h, const std::vector<uint8_t>& rgba);
#include "soft_render.h"

namespace {

struct FaceDef2 {
    int dx, dy, dz;
    float shade;
    float corners[4][3];
};
const FaceDef2 kF[6] = {
    {0, 1, 0, 1.0f, {{0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}}},
    {0, -1, 0, 0.5f, {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}}},
    {0, 0, -1, 0.8f, {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}},
    {0, 0, 1, 0.8f, {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}}},
    {1, 0, 0, 0.6f, {{1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}}},
    {-1, 0, 0, 0.6f, {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}}},
};

// One textured box inside a cell, drawn like the mesher draws a quarter.
void box(Scene& scene, int wx, int wy, int wz, float x0, float y0, float z0, float x1, float y1, float z1, ItemId id, float light) {
    const float lo[3] = {x0, y0, z0}, hi[3] = {x1, y1, z1};
    for (int f = 0; f < 6; ++f) {
        const FaceDef2& fd = kF[f];
        const int axis = fd.dx ? 0 : fd.dy ? 1 : 2;
        const int tile = tileFor(id, (Face)f);
        const float tu = (tile % kAtlasCols) * kTileUv, tv = (tile / kAtlasCols) * kTileUv;
        Vertex vq[4];
        for (int i = 0; i < 4; ++i) {
            const float* c = fd.corners[i];
            float p[3];
            for (int k = 0; k < 3; ++k) p[k] = c[k] > 0.5f ? hi[k] : lo[k];
            float u = axis == 0 ? p[2] : p[0], v = axis == 1 ? p[2] : 1 - std::min(p[1], 1.0f);
            if (f == 2 || f == 5) u = 1 - u;
            vq[i] = {wx + p[0], wy + p[1], wz + p[2], tu + u * kTileUv, tv + v * kTileUv, light * fd.shade, 0.0f};
        }
        scene.opaque.insert(scene.opaque.end(), {vq[0], vq[1], vq[2], vq[0], vq[2], vq[3]});
    }
}

// A 5 x 7 pixel glyph, scaled up, white with a dark outline, for the A / B label.
void letter(std::vector<uint8_t>& img, int w, int h, int ox, int oy, int scale, char c) {
    static const char* A[7] = {"01110", "10001", "10001", "11111", "10001", "10001", "10001"};
    static const char* B[7] = {"11110", "10001", "10001", "11110", "10001", "10001", "11110"};
    const char** g = c == 'A' ? A : B;
    auto px = [&](int x, int y, uint8_t r, uint8_t gr, uint8_t b) {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        uint8_t* p = &img[((size_t)y * w + x) * 4];
        p[0] = r, p[1] = gr, p[2] = b, p[3] = 255;
    };
    for (int pass = 0; pass < 2; ++pass) {
        const int grow = pass == 0 ? 2 : 0;
        for (int gy = 0; gy < 7; ++gy)
            for (int gx = 0; gx < 5; ++gx) {
                if (g[gy][gx] != '1') continue;
                for (int y = -grow; y < scale + grow; ++y)
                    for (int x = -grow; x < scale + grow; ++x)
                        pass == 0 ? px(ox + gx * scale + x, oy + gy * scale + y, 20, 20, 20) : px(ox + gx * scale + x, oy + gy * scale + y, 255, 255, 255);
            }
    }
}


// Renders one scene from one camera.
void renderOne(const std::string& path, World& w, Vec3 eye, float yaw, float pitch, const std::vector<uint8_t>& atlas, int atlasSize) {
    Scene scene = meshWorld(w, 0, 0, 3);
    Player cam;
    cam.pos = eye;
    cam.yaw = yaw;
    cam.pitch = pitch;
    std::vector<uint8_t> img = renderRgba(scene, cam, atlas, atlasSize);
    writePng(path, gImageW, gImageH, img);
    std::printf("wrote %s (opaque %zu verts)\n", path.c_str(), scene.opaque.size());
}

}  // namespace

int main() {
    int atlasSize = 0;
    std::vector<uint8_t> atlas = buildFallbackAtlas(atlasSize);
    GenConfig flat = GenConfig::defaults();
    flat.flat = true;
    const int gy = 4, zr = 2;

    // 1) One single cube, close up, from three sides.
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        w.setQuarter(0, gy, zr, 0, STONE);
        w.setBlock(3, gy, zr, STONE);  // a normal block to compare the texture with
        renderOne("/downloads/q1_cube_front.png", w, Vec3(0.25f, (float)gy - 0.75f, (float)zr + 2.0f), 0.0f, -0.12f, atlas, atlasSize);
        renderOne("/downloads/q1_cube_side.png", w, Vec3(2.2f, (float)gy - 0.75f, (float)zr + 0.25f), -1.57f, -0.12f, atlas, atlasSize);
        renderOne("/downloads/q1_cube_above.png", w, Vec3(0.9f, (float)gy + 0.6f, (float)zr + 1.3f), 0.6f, -0.85f, atlas, atlasSize);
    }
    // 2) A half cell (four on the bottom) next to a normal block.
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        for (int q = 0; q < 4; ++q) w.setQuarter(0, gy, zr, q, STONE);
        w.setBlock(2, gy, zr, STONE);
        renderOne("/downloads/q2_half_cell.png", w, Vec3(1.0f, (float)gy - 0.75f, (float)zr + 3.2f), 0.0f, -0.1f, atlas, atlasSize);
    }
    // 3) A full cell (all eight) next to a normal block: the two must look the same.
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        for (int q = 0; q < 8; ++q) w.setQuarter(0, gy, zr, q, STONE);
        w.setBlock(3, gy, zr, STONE);  // same distance and angle from the camera as the small-block cell
        renderOne("/downloads/q3_full_cell.png", w, Vec3(1.5f, (float)gy - 0.75f, (float)zr + 3.6f), 0.0f, -0.1f, atlas, atlasSize);
    }
    // 4) A wall of cells, each with a different set of cubes: the worst case for culling between cells.
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        const int masks[5] = {255, 15, 240, 85, 170};
        for (int x = 0; x < 5; ++x)
            for (int y = 0; y < 2; ++y) {
                const int m = masks[(x + y) % 5];
                for (int q = 0; q < 8; ++q)
                    if ((m >> q) & 1) w.setQuarter(x, gy + y, zr, q, STONE);
            }
        renderOne("/downloads/q4_wall.png", w, Vec3(2.0f, (float)gy - 1.0f, (float)zr + 4.6f), 0.0f, -0.05f, atlas, atlasSize);
    }
    // 5) A cube placed on the side of another one, in the air: the placement geometry, looked at from below.
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        w.setQuarter(0, gy + 2, zr, 4, STONE);      // one cube in the upper half of a cell
        w.setQuarter(1, gy + 2, zr, 5, STONE);      // and one in the cell beside it, mirrored
        renderOne("/downloads/q5_side_placed.png", w, Vec3(0.9f, (float)gy + 1.25f, (float)zr + 2.6f), 0.0f, -0.08f, atlas, atlasSize);
    }
    return 0;
}
