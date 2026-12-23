// 2.2.0: a tunnel with no torch in it, to see that the cave floor light is dim rather than black.
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

#include "engine/Blocks.h"
#include "engine/GenConfig.h"
#include "engine/Player.h"
#include "engine/TexturePack.h"
#include "engine/World.h"

using namespace vc;

void writePng(const std::string& path, int w, int h, const std::vector<uint8_t>& rgba);
#include "soft_render.h"

int main(int argc, char** argv) {
    World w(4242, Dimension::Overworld);
    w.ensureChunksAround(0, 0, 3, 1000);
    const int y0 = 60, zc = 8;
    for (int x = 0; x < 26; ++x)
        for (int y = y0; y < y0 + 3; ++y)
            for (int dz = -1; dz <= 1; ++dz) w.setBlock(x, y, zc + dz, AIR);
    for (int x = 22; x < 28; ++x)
        for (int y = y0; y < y0 + 4; ++y)
            for (int dz = -2; dz <= 2; ++dz) w.setBlock(x, y, zc + dz, AIR);
    Scene scene = meshWorld(w, 0, 0, 3);

    Player cam;
    cam.pos = Vec3(2.5f, (float)y0 + 0.1f, zc + 0.5f);
    cam.yaw = 1.5708f;
    cam.pitch = 0.0f;
    gSky[0] = 0.02f, gSky[1] = 0.02f, gSky[2] = 0.03f;
    gBrightness = 1.0f;

    int size = 0;
    std::vector<uint8_t> atlas = buildFallbackAtlas(size);
    std::vector<uint8_t> img = renderRgba(scene, cam, atlas, size, 72);
    writePng(argv[1], gImageW, gImageH, img);
    std::printf("wrote %s (tunnel at y=%d, no light source)\n", argv[1], y0);
    return 0;
}
