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

void shot(const std::string& path, bool halfHeight, const std::vector<uint8_t>& atlas, int atlasSize) {
    GenConfig flat = GenConfig::defaults();
    flat.flat = true;
    World w(4242, Dimension::Overworld, flat);
    w.ensureChunksAround(0, 0, 4, 1000);
    const int gy = 4;  // flat ground, its top face at y = 4
    // Three things in a row: one single piece, a full cell of four, and a normal block for scale.
    const int zRow = 2;
    if (!halfHeight) {
        // A: what the build does now - quarters of full block height.
        w.setQuarter(0, gy, zRow, 0, PLANKS);
        for (int q = 0; q < 4; ++q) w.setQuarter(3, gy, zRow, q, PLANKS);
    } else {
        // B: four small cubes, half height, sitting in the bottom half of the cell (a picture only).
        w.setBlock(0, gy, zRow, AIR);
        w.setBlock(3, gy, zRow, AIR);
    }
    w.setBlock(6, gy, zRow, PLANKS);  // the normal block for scale
    Scene scene = meshWorld(w, 0, 0, 2);
    if (halfHeight) {
        const float light = 1.0f;
        box(scene, 0, gy, zRow, 0.0f, 0.0f, 0.0f, 0.5f, 0.5f, 0.5f, PLANKS, light);  // one small cube
        for (int q = 0; q < 4; ++q) {
            const float x0 = (q & 1) ? 0.5f : 0.0f, z0 = (q & 2) ? 0.5f : 0.0f;
            box(scene, 3, gy, zRow, x0, 0.0f, z0, x0 + 0.5f, 0.5f, z0 + 0.5f, PLANKS, light);
        }
    }
    Player cam;
    cam.pos = Vec3(3.0f, (float)gy + 1.7f, (float)zRow + 5.2f);
    cam.yaw = 0.0f;
    cam.pitch = -0.22f;
    std::vector<uint8_t> img = renderRgba(scene, cam, atlas, atlasSize);
    letter(img, gImageW, gImageH, 24, 24, 12, halfHeight ? 'B' : 'A');
    writePng(path, gImageW, gImageH, img);
    std::printf("wrote %s\n", path.c_str());
}

}  // namespace

int main() {
    int atlasSize = 0;
    std::vector<uint8_t> atlas = buildFallbackAtlas(atlasSize);
    shot("/downloads/quarters_A_fullheight.png", false, atlas, atlasSize);
    shot("/downloads/quarters_B_halfheight.png", true, atlas, atlasSize);
    return 0;
}
