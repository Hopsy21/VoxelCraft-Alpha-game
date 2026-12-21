// 2.2.0: glass must be usable as small blocks - check that it can be placed and that it meshes.
#include <cstdio>
#include "engine/Blocks.h"
#include "engine/Mesher.h"
#include "engine/World.h"
#include "engine/GenConfig.h"
using namespace vc;
int main() {
    GenConfig flat = GenConfig::defaults();
    flat.flat = true;
    World w(4242, Dimension::Overworld, flat);
    w.ensureChunksAround(0, 0, 4, 1000);
    const int gy = 4, zr = 2;
    std::printf("glass quarterable: %d, stone: %d, door: %d, water: %d\n",
                (int)isQuarterable(GLASS), (int)isQuarterable(STONE), (int)isQuarterable(OAK_DOOR), (int)isQuarterable(WATER));
    std::printf("stained glass: %d, leaves: %d, slab: %d, fence: %d, torch: %d, rail: %d, snow layer: %d\n",
                (int)isQuarterable(STAINED_GLASS), (int)isQuarterable(LEAVES), (int)isQuarterable(SLAB),
                (int)isQuarterable(FENCE), (int)isQuarterable(TORCH), (int)isQuarterable(RAIL_NS), (int)isQuarterable(SNOW_LAYER));
    int placed = 0;
    for (int q = 0; q < 8; ++q) if (w.setQuarter(0, gy, zr, q, GLASS)) ++placed;
    std::printf("glass quarters placed: %d\n", placed);
    Chunk* c = w.getChunk(0, 0);
    ChunkMesh m;
    buildChunkMesh(w, *c, m);
    int front = 0;
    for (const Vertex& v : m.opaque)
        if (v.z > zr + 0.99f && v.z < zr + 1.01f && v.x >= -0.01f && v.x <= 1.01f && v.y >= gy - 0.01f && v.y <= gy + 1.01f) ++front;
    std::printf("glass front-face vertices: %d (48 = four small faces, 12 = one face)\n", front);
    w.setBlock(1, gy, zr, GLASS);
    std::printf("glass block targetable: %d\n", (int)isTargetable(GLASS));
    return 0;
}
