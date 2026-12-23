#include "Particles.h"

#include <algorithm>
#include <cmath>

#include "Blocks.h"

namespace vc {

namespace {
constexpr float kTile = kTileUv;
constexpr float kGravity = 16.0f;
}  // namespace

float ParticleSystem::random() {
    rng_ ^= rng_ << 13;
    rng_ ^= rng_ >> 17;
    rng_ ^= rng_ << 5;
    return (rng_ & 0xFFFFFF) / 16777216.0f;
}

void ParticleSystem::add(const World& world, Vec3 pos, Vec3 vel, ItemId block, float life) {
    if (particles_.size() >= (size_t)kMaxParticles) particles_.erase(particles_.begin());  // drop the oldest
    Particle p;
    p.pos = pos;
    p.vel = vel;
    p.life = p.maxLife = life;
    p.size = 0.07f + random() * 0.06f;
    // A random 4x4 pixel piece of the block's texture; plants use their middle part,
    // where the stem and petals are, so the piece is rarely fully transparent.
    int tile = tileFor(block, block == GRASS ? F_NORTH : F_SOUTH);
    int px = isPlant(block) ? 5 + (int)(random() * 3) : (int)(random() * 12);
    int py = isPlant(block) ? 6 + (int)(random() * 6) : (int)(random() * 12);
    p.u0 = (tile % kAtlasCols) * kTile + px / 16.0f * kTile;
    p.v0 = (tile / kAtlasCols) * kTile + py / 16.0f * kTile;
    p.u1 = p.u0 + 4 / 16.0f * kTile;
    p.v1 = p.v0 + 4 / 16.0f * kTile;
    bool lit = world.dimension() == Dimension::Nether ||
               (int)std::floor(pos.y) >= world.skyHeight((int)std::floor(pos.x), (int)std::floor(pos.z));
    p.light = isEmissive(block) ? 1.0f : lit ? 0.9f : 0.5f;
    particles_.push_back(p);
}

void ParticleSystem::spawnChips(const World& world, int x, int y, int z, int nx, int ny, int nz, ItemId block, int count) {
    if (block == AIR) return;
    Vec3 center(x + 0.5f, y + 0.5f, z + 0.5f), n((float)nx, (float)ny, (float)nz);
    for (int i = 0; i < count; ++i) {
        // A random point on the hit face, nudged just outside it.
        Vec3 offset((random() - 0.5f) * 0.9f, (random() - 0.5f) * 0.9f, (random() - 0.5f) * 0.9f);
        if (nx) offset.x = nx * 0.52f;
        if (ny) offset.y = ny * 0.52f;
        if (nz) offset.z = nz * 0.52f;
        Vec3 vel = n * (1.0f + random() * 1.5f) + Vec3((random() - 0.5f) * 1.6f, 1.2f + random() * 1.5f, (random() - 0.5f) * 1.6f);
        add(world, center + offset, vel, block, 0.35f + random() * 0.35f);
    }
}

void ParticleSystem::spawnBurst(const World& world, int x, int y, int z, ItemId block) {
    if (block == AIR) return;
    // 4x4x4 grid of pieces, like the block falling apart.
    for (int i = 0; i < 4; ++i)
        for (int j = 0; j < 4; ++j)
            for (int k = 0; k < 4; ++k) {
                if (random() < 0.55f) continue;  // about 29 pieces
                Vec3 local((i + 0.5f) / 4, (j + 0.5f) / 4, (k + 0.5f) / 4);
                Vec3 out = (local - Vec3(0.5f, 0.5f, 0.5f)) * 4.0f;
                Vec3 vel(out.x + (random() - 0.5f), 1.5f + out.y + random() * 2, out.z + (random() - 0.5f));
                add(world, Vec3((float)x, (float)y, (float)z) + local, vel, block, 0.5f + random() * 0.6f);
            }
}

void ParticleSystem::spawnFragments(const World& world, int x, int y, int z, ItemId block, int count) {
    // Every block takes part: the piece's colour comes from tileFor(), the same lookup the mesher uses,
    // so a block added later needs nothing here. Only what cannot be held as a piece is left out.
    if (block == AIR || block == BARRIER || count <= 0 || isLiquid(block) || isPortal(block)) return;
    // 3.1.0: the block comes apart into thirds. Each piece is a small textured cube (a flat shard for glass
    // and ice, which is both cheaper and more convincing), thrown out from the middle, tumbling.
    const bool shards = block == GLASS || block == POWERSTONE_GLASS || block == THIN_ICE || block == ICE ||
                        isStainedGlass(block) || isPlant(block);
    int alive = 0;
    for (const Particle& p : particles_) alive += p.debris ? 1 : 0;
    for (int n = 0; n < count; ++n) {
        // A cell of the 3x3x3 grid, so pieces start spread through the block's volume, never all at its centre.
        const int cell = (int)(random() * 27.0f) % 27;
        const float cx = (cell % 3 + 0.5f) / 3.0f, cy = (cell / 3 % 3 + 0.5f) / 3.0f, cz = (cell / 9 + 0.5f) / 3.0f;
        const Vec3 centre((float)x + cx, (float)y + cy, (float)z + cz);
        const Vec3 out = (centre - Vec3((float)x + 0.5f, (float)y + 0.5f, (float)z + 0.5f)) * 3.2f;
        const Vec3 vel(out.x + (random() - 0.5f) * 1.2f, 1.4f + out.y + random() * 1.8f, out.z + (random() - 0.5f) * 1.2f);
        // Drop the oldest fragment when the budget is full: nothing accumulates.
        if (alive >= kMaxDebris) {
            for (size_t i = 0; i < particles_.size(); ++i)
                if (particles_[i].debris) { particles_.erase(particles_.begin() + i); --alive; break; }
        }
        add(world, centre, vel, block, 0.9f + random() * 0.7f);
        Particle& p = particles_.back();
        p.debris = true;
        p.flat = shards;
        p.size = shards ? 0.16f + random() * 0.12f : 0.18f + random() * 0.15f;
        p.fall = 1.0f;
        p.yaw = random() * 6.2831853f;
        p.pitch = (random() - 0.5f) * 1.2f;
        p.spinY = (random() - 0.5f) * 9.0f;
        p.spinP = (random() - 0.5f) * 7.0f;
        ++alive;
    }
}

void ParticleSystem::spawnFirework(const World& world, const Vec3& centre, int count, int colour) {
    // One colour of the confetti tile per burst; the sparks fly out evenly in a ball.
    if (colour < 0 || colour > 8) colour = (int)(random() * 9) % 9;
    const int px = (colour % 3) * 4, py = (colour / 3) * 4;
    for (int i = 0; i < count; ++i) {
        const float a = random() * 6.2831853f, b = std::acos(1 - 2 * random()), sp = 5 + random() * 2;
        const Vec3 v(std::sin(b) * std::cos(a) * sp, std::cos(b) * sp, std::sin(b) * std::sin(a) * sp);
        add(world, centre, v, AIR, 1.4f + random() * 0.6f);
        Particle& p = particles_.back();
        p.u0 = (T_CONFETTI % kAtlasCols) * kTile + px / 16.0f * kTile;
        p.v0 = (T_CONFETTI / kAtlasCols) * kTile + py / 16.0f * kTile;
        p.u1 = p.u0 + 4 / 16.0f * kTile;
        p.v1 = p.v0 + 4 / 16.0f * kTile;
        p.size = 0.3f;
        p.light = 1.0f;
        p.fall = 0.02f;
    }
}

void ParticleSystem::spawnConfetti(const World& world, const Vec3& centre, int count) {
    for (int i = 0; i < count; ++i) {
        Vec3 pos = centre + Vec3((random() - 0.5f) * 10, 3 + random() * 3, (random() - 0.5f) * 10);
        add(world, pos, Vec3((random() - 0.5f) * 1.5f, 1 + random() * 2, (random() - 0.5f) * 1.5f), AIR, 2.5f + random());
        // A coloured 4x4 square of the confetti tile, glowing a little.
        Particle& p = particles_.back();
        int px = (int)(random() * 3) * 4, py = (int)(random() * 3) * 4;
        p.u0 = (T_CONFETTI % kAtlasCols) * kTile + px / 16.0f * kTile;
        p.v0 = (T_CONFETTI / kAtlasCols) * kTile + py / 16.0f * kTile;
        p.u1 = p.u0 + 4 / 16.0f * kTile;
        p.v1 = p.v0 + 4 / 16.0f * kTile;
        p.size = 0.06f;
        p.light = 1.0f;
        p.fall = 0.06f;
    }
}

void ParticleSystem::spawnFirework(const World& world, const Vec3& centre, int count, float glow) {
    const int px = (int)(random() * 3) * 4, py = (int)(random() * 3) * 4;  // one colour per burst
    for (int i = 0; i < count; ++i) {
        // An even ball of sparks flying out from the centre.
        Vec3 d((random() - 0.5f) * 2, (random() - 0.5f) * 2, (random() - 0.5f) * 2);
        if (d.length() < 0.05f) d = Vec3(0, 1, 0);
        d = d.normalized() * (5 + random() * 2.5f);
        add(world, centre, d, AIR, 1.2f + random() * 0.6f);
        Particle& p = particles_.back();
        p.u0 = (T_CONFETTI % kAtlasCols) * kTile + px / 16.0f * kTile;
        p.v0 = (T_CONFETTI / kAtlasCols) * kTile + py / 16.0f * kTile;
        p.u1 = p.u0 + 4 / 16.0f * kTile;
        p.v1 = p.v0 + 4 / 16.0f * kTile;
        p.size = 0.4f;
        p.light = glow;  // bright against the night sky
        p.fall = 0.12f;
    }
}

void ParticleSystem::spawnAmbient(const World& world, const Vec3& pos, const Vec3& vel, ItemId block, float life, float size, float fall,
                                  float light, bool wholeTile) {
    add(world, pos, vel, block, life);
    Particle& p = particles_.back();
    if (wholeTile) {
        const int tile = tileFor(block, F_SOUTH);
        p.u0 = (tile % kAtlasCols) * kTile, p.v0 = (tile / kAtlasCols) * kTile;
        p.u1 = p.u0 + kTile, p.v1 = p.v0 + kTile;
    }
    p.size = size;
    p.fall = fall;
    p.light = light;
}

void ParticleSystem::update(const World& world, float dt) {
    for (Particle& p : particles_) {
        p.life -= dt;
        if (p.debris) {
            // 3.1.0: a fragment tumbles, hits the ground once, bounces a little, then lies still and
            // shrinks away. The absolute cap keeps a piece that never finds a floor from staying for ever.
            if (p.maxLife - p.life > 2.5f) p.life = 0;
            if (!p.settled) {
                p.yaw += p.spinY * dt;
                p.pitch += p.spinP * dt;
                p.vel.y -= kGravity * dt;
                Vec3 next = p.pos + p.vel * dt;
                if (isSolid(world.getBlock((int)std::floor(next.x), (int)std::floor(next.y), (int)std::floor(next.z)))) {
                    if (isSolid(world.getBlock((int)std::floor(p.pos.x), (int)std::floor(next.y), (int)std::floor(p.pos.z)))) {
                        if (p.bounces < 2 && p.vel.y < -0.6f) {
                            p.vel.y = -p.vel.y * 0.3f;  // one small bounce, then it settles
                            ++p.bounces;
                            next = p.pos + p.vel * dt;
                        } else {
                            p.vel.y = 0;
                            next.y = p.pos.y;
                        }
                    }
                    p.vel.x *= 0.4f;
                    p.vel.z *= 0.4f;
                    p.spinY *= 0.4f;
                    p.spinP *= 0.4f;
                }
                p.pos = next;
                if (p.bounces >= 1 && std::fabs(p.vel.x) + std::fabs(p.vel.z) + std::fabs(p.vel.y) < 0.3f) {
                    p.settled = true;
                    p.vel = Vec3(0, 0, 0);
                    p.spinY = p.spinP = 0;
                }
            }
            continue;
        }
        p.vel.y -= kGravity * p.fall * dt;
        if (p.fall < 1) p.vel.y = std::max(p.vel.y, -1.2f);
        Vec3 next = p.pos + p.vel * dt;
        if (isSolid(world.getBlock((int)std::floor(next.x), (int)std::floor(next.y), (int)std::floor(next.z)))) {
            // Landed or hit a wall: stop and slide a little.
            if (isSolid(world.getBlock((int)std::floor(p.pos.x), (int)std::floor(next.y), (int)std::floor(p.pos.z)))) p.vel.y = 0;
            p.vel.x *= 0.3f;
            p.vel.z *= 0.3f;
            next = p.pos + Vec3(p.vel.x, 0, p.vel.z) * dt;
            if (isSolid(world.getBlock((int)std::floor(next.x), (int)std::floor(next.y), (int)std::floor(next.z)))) next = p.pos;
        }
        p.pos = next;
    }
    particles_.erase(std::remove_if(particles_.begin(), particles_.end(), [](const Particle& p) { return p.life <= 0; }),
                     particles_.end());
}

void ParticleSystem::buildVertices(const Vec3& right, const Vec3& up, std::vector<Vertex>& out) const {
    out.clear();
    out.reserve(particles_.size() * 6);
    for (const Particle& p : particles_) {
        if (p.debris && !p.flat) {
            // 3.1.0: a small textured cube, rotated on the CPU so the shader and the draw calls stay as
            // they are: 6 faces, 36 vertices, one atlas texture, no state change.
            const float s = p.size * std::min(1.0f, p.life / (p.maxLife * 0.33f)) * 0.5f;
            if (s <= 0.0005f) continue;
            const float cy = std::cos(p.yaw), sy = std::sin(p.yaw);
            const float cp = std::cos(p.pitch), sp = std::sin(p.pitch);
            Vec3 c[8];
            for (int i = 0; i < 8; ++i) {
                Vec3 v((i & 1) ? s : -s, (i & 2) ? s : -s, (i & 4) ? s : -s);
                Vec3 r1(v.x * cy + v.z * sy, v.y, -v.x * sy + v.z * cy);       // yaw
                Vec3 r2(r1.x, r1.y * cp - r1.z * sp, r1.y * sp + r1.z * cp);   // pitch
                c[i] = p.pos + r2;
            }
            // The six faces, each from its four corners, with the piece's own patch of the block's tile.
            static const int faces[6][4] = {{4, 6, 7, 5}, {0, 1, 3, 2}, {0, 4, 5, 1}, {3, 7, 6, 2}, {1, 5, 7, 3}, {0, 2, 6, 4}};
            for (const auto& f : faces) {
                const Vec3& a = c[f[0]];
                const Vec3& b = c[f[1]];
                const Vec3& cc = c[f[2]];
                const Vec3& d = c[f[3]];
                Vertex va{a.x, a.y, a.z, p.u0, p.v1, p.light}, vb{b.x, b.y, b.z, p.u1, p.v1, p.light};
                Vertex vc{cc.x, cc.y, cc.z, p.u1, p.v0, p.light}, vd{d.x, d.y, d.z, p.u0, p.v0, p.light};
                out.insert(out.end(), {va, vb, vc, va, vc, vd});
            }
            continue;
        }
        // Shrink during the last third of the life instead of fading (alpha-tested texture).
        float s = p.size * std::min(1.0f, p.life / (p.maxLife * 0.33f));
        Vec3 r = right * s, u = up * s;
        Vec3 a = p.pos - r - u, b = p.pos + r - u, c = p.pos + r + u, d = p.pos - r + u;
        Vertex va{a.x, a.y, a.z, p.u0, p.v1, p.light}, vb{b.x, b.y, b.z, p.u1, p.v1, p.light};
        Vertex vc{c.x, c.y, c.z, p.u1, p.v0, p.light}, vd{d.x, d.y, d.z, p.u0, p.v0, p.light};
        out.insert(out.end(), {va, vb, vc, va, vc, vd});
    }
}

}  // namespace vc
