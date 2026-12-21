// Dumps the vertex light of a normal block's front face against a filled small-block cell's front face.
#include <cstdio>
#include <vector>
#include "engine/Blocks.h"
#include "engine/Mesher.h"
#include "engine/World.h"
#include "engine/GenConfig.h"
using namespace vc;

static void dump(World& w, const char* tag, int x0, int x1, int y, int z0, int z1) {
    Chunk* c = w.getChunk(0, 0);
    ChunkMesh m;
    buildChunkMesh(w, *c, m);
    std::printf("-- %s\n", tag);
    for (const Vertex& v : m.opaque) {
        if (v.x < x0 - 0.01f || v.x > x1 + 0.01f) continue;
        if (v.z < z0 - 0.01f || v.z > z1 + 0.01f) continue;
        if (v.y < y - 0.01f || v.y > y + 1.01f) continue;
        std::printf("   (%.2f,%.2f,%.2f) uv=(%.3f,%.3f) light=%.3f block=%.3f\n", v.x, v.y, v.z, v.u, v.v, v.light, v.block);
    }
}

int main() {
    GenConfig flat = GenConfig::defaults();
    flat.flat = true;
    const int gy = 4, zr = 2;
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        w.setBlock(2, gy, zr, STONE);
        dump(w, "normal block at (2,gy,zr)", 2, 3, gy, zr + 1, zr + 1);
    }
    {
        World w(4242, Dimension::Overworld, flat);
        w.ensureChunksAround(0, 0, 4, 1000);
        for (int q = 0; q < 8; ++q) w.setQuarter(0, gy, zr, q, STONE);
        dump(w, "filled small-block cell at (0,gy,zr)", 0, 1, gy, zr + 1, zr + 1);
    }
    return 0;
}
