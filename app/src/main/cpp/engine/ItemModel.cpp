#include <vector>
#include "ItemModel.h"

#include <algorithm>
#include <chrono>
#include <cmath>

#include "TexturePack.h"
#include "LighterModels.inc"
#include "AxeModel.inc"
#include "ToolModels.inc"
#include "ToolModels2.inc"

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


namespace {
// A tapered box between two cross-sections along the handle axis (z): clean, closed, outward-facing.
void taperBox(std::vector<float>& o, float z0, float hx0, float hy0, float z1, float hx1, float hy1, float cx = 0, float cy = 0) {
    const float P[8][3] = {{cx - hx0, cy - hy0, z0}, {cx + hx0, cy - hy0, z0}, {cx + hx0, cy + hy0, z0}, {cx - hx0, cy + hy0, z0},
                           {cx - hx1, cy - hy1, z1}, {cx + hx1, cy - hy1, z1}, {cx + hx1, cy + hy1, z1}, {cx - hx1, cy + hy1, z1}};
    const int F[6][4] = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {0, 4, 7, 3}, {1, 2, 6, 5}};
    float c[3] = {0, 0, (z0 + z1) / 2};
    c[0] = cx; c[1] = cy;
    for (const auto& f : F) {
        int q[4] = {f[0], f[1], f[2], f[3]};
        auto nrm = [&](int a, int b, int d, float* n) {
            float u[3], v[3];
            for (int k = 0; k < 3; ++k) { u[k] = P[b][k] - P[a][k]; v[k] = P[d][k] - P[a][k]; }
            n[0] = u[1] * v[2] - u[2] * v[1]; n[1] = u[2] * v[0] - u[0] * v[2]; n[2] = u[0] * v[1] - u[1] * v[0];
            const float l = std::sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (l > 1e-9f) for (int k = 0; k < 3; ++k) n[k] /= l;
        };
        float n[3];
        nrm(q[0], q[1], q[2], n);
        const float m[3] = {(P[q[0]][0] + P[q[2]][0]) / 2 - c[0], (P[q[0]][1] + P[q[2]][1]) / 2 - c[1], (P[q[0]][2] + P[q[2]][2]) / 2 - c[2]};
        if (n[0] * m[0] + n[1] * m[1] + n[2] * m[2] < 0) { std::swap(q[1], q[3]); nrm(q[0], q[1], q[2], n); }
        const int T[6] = {0, 1, 2, 0, 2, 3};
        for (int t : T) { const float* p = P[q[t]]; o.insert(o.end(), {p[0], p[1], p[2], n[0], n[1], n[2], 1.0f, 0.0f}); }
    }
}
}  // namespace

namespace {
// 3.5.0: the lighters' animation clock and the moment of the last strike.
double g_lighterClock = -1;
double lighterNow() {
    if (g_lighterClock >= 0) return g_lighterClock;
    using namespace std::chrono;
    return duration<double>(steady_clock::now().time_since_epoch()).count();
}
double g_lighterStruck = -100;
}  // namespace

void setLighterClock(double seconds) { g_lighterClock = seconds; }
void lighterIgnite() { g_lighterStruck = lighterNow(); }

void fillLighterPalette(std::vector<uint8_t>& rgba, int atlasSize) {
    const int res = atlasSize / kAtlasCols;
    if (res <= 0 || rgba.size() < (size_t)atlasSize * atlasSize * 4) return;
    const int ox = (T_LIGHTER_PALETTE % kAtlasCols) * res, oy = (T_LIGHTER_PALETTE / kAtlasCols) * res;
    for (int y = 0; y < res; ++y)
        for (int x = 0; x < res; ++x) {
            const int i = std::min(lighters::kPaletteCount - 1, (y * 16 / res) / 2 * 8 + (x * 16 / res) / 2);
            uint8_t* p = &rgba[((size_t)(oy + y) * atlasSize + ox + x) * 4];
            p[0] = lighters::kPalette[i][0], p[1] = lighters::kPalette[i][1], p[2] = lighters::kPalette[i][2], p[3] = 255;
        }
}

namespace {
float g_bowDraw = 0;
bool g_bowArrow = false;
float g_holdRoll = -100;  // > -50: the roll about the handle in third person (the bow turns its belly forward)
float g_gripX = 0, g_gripZ = 0;
float g_holdAngle = 0;  // > 0: tilt of the handle above the forward axis (third person), else the first-person pose
// A box along a line in the model's x/z plane, y is thickness (corners ordered like taperBox).
void hexa(std::vector<float>& o, const float P[8][3]) {
    const int F[6][4] = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {0, 4, 7, 3}, {1, 2, 6, 5}};
    float c[3] = {0, 0, 0};
    for (int i = 0; i < 8; ++i) for (int k = 0; k < 3; ++k) c[k] += P[i][k] / 8;
    for (const auto& f : F) {
        int q[4] = {f[0], f[1], f[2], f[3]};
        float n[3];
        auto nrm = [&]() {
            float u[3], v[3];
            for (int k = 0; k < 3; ++k) { u[k] = P[q[1]][k] - P[q[0]][k]; v[k] = P[q[2]][k] - P[q[0]][k]; }
            n[0] = u[1] * v[2] - u[2] * v[1]; n[1] = u[2] * v[0] - u[0] * v[2]; n[2] = u[0] * v[1] - u[1] * v[0];
            const float l = std::sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (l > 1e-9f) for (int k = 0; k < 3; ++k) n[k] /= l;
        };
        nrm();
        float m[3];
        for (int k = 0; k < 3; ++k) m[k] = (P[q[0]][k] + P[q[2]][k]) / 2 - c[k];
        if (n[0] * m[0] + n[1] * m[1] + n[2] * m[2] < 0) { std::swap(q[1], q[3]); nrm(); }
        const int T[6] = {0, 1, 2, 0, 2, 3};
        for (int t : T) { const float* p = P[q[t]]; o.insert(o.end(), {p[0], p[1], p[2], n[0], n[1], n[2], 1.0f, 0.0f}); }
    }
}
void seg(std::vector<float>& o, float x0, float z0, float x1, float z1, float w, float t) {
    float dx = x1 - x0, dz = z1 - z0;
    const float l = std::sqrt(dx * dx + dz * dz);
    if (l < 1e-6f) return;
    dx /= l; dz /= l;
    const float px = -dz * w, pz = dx * w;
    const float P[8][3] = {{x0 - px, -t, z0 - pz}, {x0 + px, -t, z0 + pz}, {x0 + px, t, z0 + pz}, {x0 - px, t, z0 - pz},
                           {x1 - px, -t, z1 - pz}, {x1 + px, -t, z1 + pz}, {x1 + px, t, z1 + pz}, {x1 - px, t, z1 - pz}};
    hexa(o, P);
}
}  // namespace

void setBowDraw(float d) { g_bowDraw = d; }
void setBowArrow(bool on) { g_bowArrow = on; }
void setToolGrip(float x, float z) { g_gripX = x, g_gripZ = z; }
void setToolHoldAngle(float rad, float roll) { g_holdAngle = rad, g_holdRoll = roll; }

void appendToolModel(Tool3D which, int headTile, int handleTile, float light, const std::function<Vec3(const Vec3&)>& map,
                     std::vector<Vertex>& out) {
    // Model x/y/z (head side, thickness, handle) are turned into the tool pose of the flat sprites:
    // the handle runs up and to the right, the head sticks out to the upper left, thickness is depth.
    // The axe is held more upright and rolled about its handle so the blade points forward and away
    // from the player (the head is seen at an angle, like a real axe held out), not flat to the view.
    const bool axe = true;  // every tool is held like the axe: steeper, rolled so the head faces forward
    const float angle = g_holdAngle > 0 ? g_holdAngle : axe ? 1.0f : 0.78539816f, roll = g_holdRoll > -50 ? g_holdRoll : axe ? -0.96f : 0.0f, len = axe ? 1.0f : 1.05f;
    const float ca = std::cos(angle), sa = std::sin(angle), cr = std::cos(roll), sr = std::sin(roll);
    auto local = [&](float x, float y, float z) {
        const float xr = x * cr - y * sr, yr = x * sr + y * cr;
        return Vec3(len * (z * ca - xr * sa), len * (z * sa + xr * ca), len * yr);
    };
    auto shadeOf = [&](float nx, float ny, float nz) {
        const Vec3 n = local(nx, ny, nz) * (1 / len);
        const float d = n.x * 0.3f + n.y * 0.55f + n.z * 0.78f;
        return 0.62f + 0.38f * std::max(0.0f, d);
    };
    // idx == nullptr: the vertices are used in order (tone in slot 6); else indexed (the axe, no tone).
    auto add = [&](const float* v, const unsigned short* idx, int count, int tile) {
        int px, py;
        if (g_atlas.empty()) g_atlas = buildFallbackAtlas(g_size);
        typicalPixel(tile, px, py);
        const float pu = (tile % kAtlasCols) * kTileUv + (px + 0.5f) * kTileUv / 16;
        const float pv = (tile / kAtlasCols) * kTileUv + (py + 0.5f) * kTileUv / 16;
        for (int i = 0; i < count; ++i) {
            const float* a = v + (idx ? idx[i] : i) * 8;
            const Vec3 m = map(local(a[0] - g_gripX, a[1], a[2] - g_gripZ));
            const float tone = idx ? 1.0f : a[6];
            out.push_back({m.x, m.y, m.z, pu, pv, shadeOf(a[3], a[4], a[5]) * tone * light});
        }
    };
    switch (which) {
        case Tool3D::Axe:
            add(axe::kHandleV, axe::kHandleI, axe::kHandleCount, handleTile);
            add(axe::kHeadV, axe::kHeadI, axe::kHeadCount, headTile);
            break;
        case Tool3D::Pickaxe:
            add(tools3d::kPickaxeHandleV, nullptr, tools3d::kPickaxeHandleCount, handleTile);
            add(tools3d::kPickaxeHeadV, nullptr, tools3d::kPickaxeHeadCount, headTile);
            break;
        case Tool3D::Shovel:
        {
            // A clean hand-made shovel: shaft with a D-grip, a socket and a spade-shaped blade.
            std::vector<float> wood, metal;
            taperBox(wood, 0.14f, 0.030f, 0.030f, 0.74f, 0.030f, 0.030f);
            const float g = 0.026f;
            seg(wood, 0.0f, 0.14f, 0.09f, 0.07f, 0.024f, g);
            seg(wood, 0.09f, 0.07f, 0.0f, 0.0f, 0.024f, g);
            seg(wood, 0.0f, 0.0f, -0.09f, 0.07f, 0.024f, g);
            seg(wood, -0.09f, 0.07f, 0.0f, 0.14f, 0.024f, g);
            taperBox(metal, 0.66f, 0.048f, 0.040f, 0.76f, 0.048f, 0.040f);
            taperBox(metal, 0.76f, 0.060f, 0.018f, 0.86f, 0.100f, 0.018f);
            taperBox(metal, 0.86f, 0.100f, 0.018f, 0.95f, 0.095f, 0.018f);
            taperBox(metal, 0.95f, 0.095f, 0.018f, 1.03f, 0.020f, 0.018f);
            add(wood.data(), nullptr, (int)wood.size() / 8, handleTile);
            add(metal.data(), nullptr, (int)metal.size() / 8, headTile);
            break;
        }
        case Tool3D::Hoe:
            add(tools3d::kHoeHandleV, nullptr, tools3d::kHoeHandleCount, handleTile);
            add(tools3d::kHoeHeadV, nullptr, tools3d::kHoeHeadCount, headTile);
            break;
        case Tool3D::Sword:
        {
            // A clean hand-made sword: grip, pommel, cross guard, straight blade with a pointed tip.
            std::vector<float> grip, blade;
            taperBox(grip, 0.06f, 0.034f, 0.034f, 0.30f, 0.034f, 0.034f);
            taperBox(grip, 0.00f, 0.055f, 0.055f, 0.07f, 0.055f, 0.055f);
            taperBox(grip, 0.30f, 0.20f, 0.045f, 0.37f, 0.20f, 0.045f);
            taperBox(blade, 0.37f, 0.062f, 0.026f, 0.90f, 0.052f, 0.020f);
            taperBox(blade, 0.90f, 0.052f, 0.020f, 1.00f, 0.004f, 0.004f);
            add(grip.data(), nullptr, (int)grip.size() / 8, handleTile);
            add(blade.data(), nullptr, (int)blade.size() / 8, headTile);
            break;
        }
            break;
        case Tool3D::Bow:
        {
            // A clean hand-made bow: a curved wooden stave and a string that pulls back when drawn.
            std::vector<float> wood, str;
            const float d = g_bowDraw, bulge = 0.17f + 0.05f * d;
            const int N = 14;
            float px = 0, pz = 0.02f;
            for (int i = 1; i <= N; ++i) {
                const float t = (float)i / N, z = 0.02f + 0.96f * t, x = bulge * std::sin(3.14159265f * t);
                const bool grip = t > 0.4f && t < 0.6f;
                seg(wood, px, pz, x, z, grip ? 0.04f : 0.022f, grip ? 0.045f : 0.026f);
                px = x; pz = z;
            }
            const float pull = -(0.03f + 0.17f * d);
            seg(str, 0, 0.02f, pull, 0.50f, 0.006f, 0.006f);
            seg(str, pull, 0.50f, 0, 0.98f, 0.006f, 0.006f);
            if (g_bowArrow && d > 0.04f) {
                // The arrow is nocked on the string and pulled back with it, pointing at the target.
                seg(wood, pull, 0.50f, 0.36f, 0.50f, 0.009f, 0.009f);
                seg(str, 0.36f, 0.50f, 0.45f, 0.50f, 0.022f, 0.012f);
                seg(str, pull, 0.50f, pull + 0.08f, 0.50f, 0.028f, 0.004f);
            }
            add(wood.data(), nullptr, (int)wood.size() / 8, handleTile);
            add(str.data(), nullptr, (int)str.size() / 8, headTile);
            break;
        }
        case Tool3D::Flint:
            add(tools3d::kFlintHandleV, nullptr, tools3d::kFlintHandleCount, handleTile);
            add(tools3d::kFlintHeadV, nullptr, tools3d::kFlintHeadCount, headTile);
            break;
        case Tool3D::Lighter:
        case Tool3D::VoidLighter: {
            // 3.5.0: the low-poly lighters, in their own colours. The classic flame flickers; the void lighter's
            // shards circle around it. A strike makes the flame flare up and throws the shards out.
            const bool isVoid = which == Tool3D::VoidLighter;
            const float* v = isVoid ? lighters::kVoidV : lighters::kClassicV;
            const int count = isVoid ? lighters::kVoidCount : lighters::kClassicCount;
            const double now = lighterNow();
            const float t = (float)std::fmod(now, 1000.0), age = (float)(now - g_lighterStruck);
            const float burst = age < 0.7f ? 1 - age / 0.7f : 0;
            // The centre of every part (flame base, each shard), worked out once per model.
            static float centre[2][12][3], flameBase[2];
            static bool ready[2] = {false, false};
            if (!ready[isVoid]) {
                float sum[12][4] = {};
                flameBase[isVoid] = 9;
                for (int i = 0; i < count; ++i) {
                    const float* a = v + i * 8;
                    const int part = std::min(11, (int)a[7]);
                    for (int k = 0; k < 3; ++k) sum[part][k] += a[k];
                    sum[part][3] += 1;
                    if (part == 1) flameBase[isVoid] = std::min(flameBase[isVoid], a[2]);
                }
                for (int p = 0; p < 12; ++p)
                    for (int k = 0; k < 3; ++k) centre[isVoid][p][k] = sum[p][3] > 0 ? sum[p][k] / sum[p][3] : 0;
                ready[isVoid] = true;
            }
            const float tu = (T_LIGHTER_PALETTE % kAtlasCols) * kTileUv, tv = (T_LIGHTER_PALETTE / kAtlasCols) * kTileUv;
            const float flick = 1 + 0.13f * std::sin(t * 9.1f) + 0.07f * std::sin(t * 23.7f) + (isVoid ? 0.8f : 1.1f) * burst;
            for (int i = 0; i < count; ++i) {
                const float* a = v + i * 8;
                const int colour = (int)a[6] % 64, part = (int)a[7];
                const bool glows = a[6] >= 64;
                float x = a[0], y = a[1], z = a[2], nx = a[3], ny = a[4], nz = a[5];
                if (part == 1) {
                    // The flame grows and sways from its base.
                    const float* c = centre[isVoid][1];
                    const float h = (z - flameBase[isVoid]) * flick;
                    x = c[0] + (x - c[0]) * (1 + 0.25f * burst) + 0.05f * h * std::sin(t * 5.3f);
                    y = c[1] + (y - c[1]) * (1 + 0.25f * burst);
                    z = flameBase[isVoid] + h;
                } else if (part >= 2) {
                    // A shard turns about itself and circles the lighter; a strike throws it outwards.
                    const float* c = centre[isVoid][std::min(part, 11)];
                    const float spin = t * (1.7f + 0.3f * part), sc = std::cos(spin), ss = std::sin(spin);
                    const float lx = x - c[0], lz = z - c[2];
                    x = lx * sc - lz * ss, z = lx * ss + lz * sc, y -= c[1];
                    const float nnx = nx * sc - nz * ss; nz = nx * ss + nz * sc, nx = nnx;
                    const float orbit = t * (0.6f + 0.11f * part), oc = std::cos(orbit), os = std::sin(orbit);
                    const float r = 1 + 1.6f * burst * burst;
                    const float cx = (c[0] * oc - c[1] * os) * r, cy = (c[0] * os + c[1] * oc) * r;
                    x += cx, y += cy, z += c[2] + 0.035f * std::sin(t * 2.1f + part) + 0.12f * burst;
                }
                const Vec3 m = map(local(x - g_gripX, y, z - g_gripZ));
                const float shade = shadeOf(nx, ny, nz);
                const float u = tu + ((colour % 8) * 2 + 1) * kTileUv / 16, w = tv + ((colour / 8) * 2 + 1) * kTileUv / 16;
                out.push_back({m.x, m.y, m.z, u, w, shade * (glows ? std::max(light, 0.95f) : light), glows ? 0.95f * shade : 0.0f});
            }
            break;
        }
    }
}

}  // namespace vc
