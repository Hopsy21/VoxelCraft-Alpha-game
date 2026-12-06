#include "ItemModel.h"

#include <algorithm>

#include "TexturePack.h"
#include "AxeModel.inc"

namespace vc {

namespace {

std::vector<uint8_t> g_atlas;
int g_size = 0;

bool opaque(int tile, int px, int py) {
    if (px < 0 || py < 0 || px > 15 || py > 15) return false;
    const int ts = g_size / kAtlasCols;
    // Sample the middle of the pixel at any atlas resolution (16 px or HD packs).
    int x = (tile % kAtlasCols) * ts + px * ts / 16 + ts / 32, y = (tile / kAtlasCols) * ts + py * ts / 16 + ts / 32;
    return g_atlas[(y * g_size + x) * 4 + 3] > 127;
}

// The solid pixel of a tile closest to the tile's average colour: the axe is drawn flat in that colour.
void typicalPixel(int tile, int& bx, int& by) {
    bx = by = 8;
    if (g_atlas.empty()) return;
    const int ts = g_size / kAtlasCols;
    auto at = [&](int px, int py, int c) {
        int x = (tile % kAtlasCols) * ts + px * ts / 16 + ts / 32, y = (tile / kAtlasCols) * ts + py * ts / 16 + ts / 32;
        return (int)g_atlas[(y * g_size + x) * 4 + c];
    };
    long sum[3] = {0, 0, 0};
    int n = 0;
    for (int py = 0; py < 16; ++py)
        for (int px = 0; px < 16; ++px)
            if (opaque(tile, px, py)) {
                for (int c = 0; c < 3; ++c) sum[c] += at(px, py, c);
                ++n;
            }
    if (!n) return;
    long best = 1L << 40;
    for (int py = 0; py < 16; ++py)
        for (int px = 0; px < 16; ++px) {
            if (!opaque(tile, px, py)) continue;
            long d = 0;
            for (int c = 0; c < 3; ++c) {
                const long e = at(px, py, c) * (long)n - sum[c];
                d += e * e;
            }
            if (d < best) best = d, bx = px, by = py;
        }
}

}  // namespace

void setItemModelAtlas(const std::vector<uint8_t>& rgba, int size) {
    g_atlas = rgba;
    g_size = size;
}

void appendItemModel(int tile, float light, float depth, const std::function<Vec3(const Vec3&)>& map,
                     std::vector<Vertex>& out) {
    if (g_atlas.empty()) g_atlas = buildFallbackAtlas(g_size);
    const float tileUv = kTileUv, pixUv = tileUv / 16, h = depth / 2;
    const float u0 = (tile % kAtlasCols) * tileUv, v0 = (tile / kAtlasCols) * tileUv;
    auto quad = [&](Vec3 a, Vec3 b, Vec3 c, Vec3 d, float ua, float va, float ub, float vb, float shade) {
        Vec3 ma = map(a), mb = map(b), mc = map(c), md = map(d);
        Vertex A{ma.x, ma.y, ma.z, ua, vb, shade * light}, B{mb.x, mb.y, mb.z, ub, vb, shade * light};
        Vertex C{mc.x, mc.y, mc.z, ub, va, shade * light}, D{md.x, md.y, md.z, ua, va, shade * light};
        out.insert(out.end(), {A, B, C, A, C, D});
    };
    // Front and back: the whole sprite, transparent pixels are cut by the alpha test.
    quad({-0.5f, -0.5f, h}, {0.5f, -0.5f, h}, {0.5f, 0.5f, h}, {-0.5f, 0.5f, h}, u0, v0, u0 + tileUv, v0 + tileUv, 1.0f);
    quad({0.5f, -0.5f, -h}, {-0.5f, -0.5f, -h}, {-0.5f, 0.5f, -h}, {0.5f, 0.5f, -h}, u0 + tileUv, v0, u0, v0 + tileUv, 0.7f);
    // Side walls where an opaque pixel meets a transparent one, textured with that pixel.
    for (int py = 0; py < 16; ++py)
        for (int px = 0; px < 16; ++px) {
            if (!opaque(tile, px, py)) continue;
            const float x0 = px / 16.0f - 0.5f, x1 = x0 + 1 / 16.0f;
            const float y1 = 0.5f - py / 16.0f, y0 = y1 - 1 / 16.0f;  // sprite rows go down
            const float pu = u0 + (px + 0.25f) * pixUv, pv = v0 + (py + 0.25f) * pixUv;
            const float pu1 = pu + pixUv * 0.5f, pv1 = pv + pixUv * 0.5f;
            if (!opaque(tile, px, py - 1)) quad({x0, y1, h}, {x1, y1, h}, {x1, y1, -h}, {x0, y1, -h}, pu, pv, pu1, pv1, 1.0f);
            if (!opaque(tile, px, py + 1)) quad({x0, y0, -h}, {x1, y0, -h}, {x1, y0, h}, {x0, y0, h}, pu, pv, pu1, pv1, 0.5f);
            if (!opaque(tile, px - 1, py)) quad({x0, y0, -h}, {x0, y0, h}, {x0, y1, h}, {x0, y1, -h}, pu, pv, pu1, pv1, 0.75f);
            if (!opaque(tile, px + 1, py)) quad({x1, y0, h}, {x1, y0, -h}, {x1, y1, -h}, {x1, y1, h}, pu, pv, pu1, pv1, 0.75f);
        }
}


void appendAxeModel(int headTile, int handleTile, float light, const std::function<Vec3(const Vec3&)>& map,
                    std::vector<Vertex>& out) {
    // Model x/y/z (head side, thickness, handle) are turned into the tool pose of the flat sprites:
    // the handle runs up and to the right, the head sticks out to the upper left, thickness is depth.
    const float s2 = 0.70710678f, len = 1.05f;
    auto local = [&](float x, float y, float z) { return Vec3(len * (z * s2 - x * s2), len * (z * s2 + x * s2), len * y); };
    auto shadeOf = [&](float nx, float ny, float nz) {
        const Vec3 n = local(nx, ny, nz) * (1 / len);
        const float d = n.x * 0.3f + n.y * 0.55f + n.z * 0.78f;
        return 0.62f + 0.38f * std::max(0.0f, d);
    };
    auto add = [&](const float* v, const unsigned short* idx, int count, int tile) {
        int px, py;
        if (g_atlas.empty()) g_atlas = buildFallbackAtlas(g_size);
        typicalPixel(tile, px, py);
        const float pu = (tile % kAtlasCols) * kTileUv + (px + 0.5f) * kTileUv / 16;
        const float pv = (tile / kAtlasCols) * kTileUv + (py + 0.5f) * kTileUv / 16;
        for (int i = 0; i < count; ++i) {
            const float* a = v + idx[i] * 8;
            const Vec3 m = map(local(a[0], a[1], a[2]));
            out.push_back({m.x, m.y, m.z, pu, pv,
                           shadeOf(a[3], a[4], a[5]) * light});
        }
    };
    add(axe::kHandleV, axe::kHandleI, axe::kHandleCount, handleTile);
    add(axe::kHeadV, axe::kHeadI, axe::kHeadCount, headTile);
}

}  // namespace vc
