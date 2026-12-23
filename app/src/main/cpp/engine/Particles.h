#pragma once
#include <cstdint>
#include <vector>

#include "Math.h"
#include "Mesher.h"
#include "World.h"
#include "Blocks.h"

namespace vc {

// Small textured cubes-as-sprites that fly off a block while it is mined
// and when it breaks. Each particle shows a 4x4 pixel piece of the block's
// own texture, so the colours always match the block (and texture packs).
class ParticleSystem {
public:
    static constexpr int kMaxParticles = 240;  // keeps phones smooth
    // 3.1.0: the pieces a broken block comes apart into. Their own budget, so a break never silently
    // loses its pieces to weather or leaves, and weather never loses its own to a break.
    static constexpr int kMaxDebris = 120;

    // While mining: a few chips flying off the face that is being hit.
    void spawnChips(const World& world, int x, int y, int z, int nx, int ny, int nz, ItemId block, int count);
    // When a block breaks: a burst filling the whole block.
    void spawnBurst(const World& world, int x, int y, int z, ItemId block);
    // 3.1.0: the block shatters into solid fragments that fall, bounce, settle and disappear on their own.
    // count is the number of pieces (24 normal, 12 on a weak device); they live 0.9 to 1.6 s, never longer
    // than 2.5 s, and never more than kMaxDebris are alive at once.
    void spawnFragments(const World& world, int x, int y, int z, ItemId block, int count);
    // Anniversary confetti falling around `centre`.
    void spawnConfetti(const World& world, const Vec3& centre, int count);
    // 3.0.0: a firework burst: glowing sparks flying out in a ball from `centre`, slowly falling.
    // 3.5.0: `colour` 0..8 picks the colour (one of the confetti tile's squares); -1 picks one at random.
    void spawnFirework(const World& world, const Vec3& centre, int count, int colour = -1);
    // 1.9.0 New Year's Eve: a firework bursting into a glowing ball of one colour.
    void spawnFirework(const World& world, const Vec3& centre, int count, float glow);
    // 1.9.0 build 2: one ambient particle: a leaf drifting down, a flame or a puff of smoke.
    // `fall` scales gravity (negative rises), `light` is fixed (glow for flames).
    void spawnAmbient(const World& world, const Vec3& pos, const Vec3& vel, ItemId block, float life, float size, float fall, float light,
                      bool wholeTile = false);  // wholeTile: the whole texture, not a small piece of it
    void update(const World& world, float dt);
    // Camera-facing quads for the renderer (atlas texture).
    void buildVertices(const Vec3& cameraRight, const Vec3& cameraUp, std::vector<Vertex>& out) const;
    size_t count() const { return particles_.size(); }
    void clear() { particles_.clear(); }

private:
    struct Particle {
        Vec3 pos, vel;
        float life, maxLife, size;
        float u0, v0, u1, v1;
        float light;
        float fall = 1;  // gravity multiplier (confetti flutters down)
        // 3.1.0: a fragment of a broken block, drawn as a small textured cube (or a flat shard for glass
        // and ice), tumbling, then lying still until its life runs out.
        bool debris = false, flat = false, settled = false;
        float yaw = 0, pitch = 0, spinY = 0, spinP = 0;
        uint8_t bounces = 0;
    };
    void add(const World& world, Vec3 pos, Vec3 vel, ItemId block, float life);
    float random();  // [0, 1)

    std::vector<Particle> particles_;
    uint32_t rng_ = 0x2468ACE1u;
};

}  // namespace vc
