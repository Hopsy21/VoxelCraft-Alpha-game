// Renders a scene with quarter blocks (4.1.0) so the result can be looked at as a picture.
#include <cstdio>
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

int main() {
    int atlasSize = 0;
    std::vector<uint8_t> atlas = buildFallbackAtlas(atlasSize);
    GenConfig flat = GenConfig::defaults();
    flat.flat = true;
    World w(4242, Dimension::Overworld, flat);
    w.ensureChunksAround(0, 0, 4, 1000);
    const int gy = 4;  // flat world ground
    // A wall of quarter blocks: 3 cells wide, two high, all four quarters of stone in each.
    for (int x = 0; x < 3; ++x)
        for (int y = gy; y < gy + 2; ++y)
            for (int q = 0; q < 4; ++q) w.setQuarter(x, y, 2, q, STONE);
    // One cell with only two quarters (a half wall, to see the gap), planks.
    w.setQuarter(4, gy, 2, 0, PLANKS);
    w.setQuarter(4, gy, 2, 3, PLANKS);
    w.setQuarter(4, gy + 1, 2, 1, LOG);
    // A normal block beside it, for comparison of the texture and the light.
    w.setBlock(6, gy, 2, STONE);
    w.setBlock(6, gy + 1, 2, PLANKS);

    Scene scene = meshWorld(w, 0, 0, 2);
    std::printf("opaque vertices: %zu\n", scene.opaque.size());
    Player cam;
    cam.pos = Vec3(3.0f, (float)gy + 1.6f, 6.5f);
    cam.yaw = 0.0f;   // looking towards -z
    cam.pitch = -0.05f;
    render(scene, cam, "/downloads/quarters_1.png", atlas, atlasSize);
    cam.pos = Vec3(1.0f, (float)gy + 1.2f, 4.2f);
    cam.yaw = 0.35f;
    cam.pitch = -0.15f;
    render(scene, cam, "/downloads/quarters_2.png", atlas, atlasSize);
    return 0;
}
