// 2.2.0: renders the rain as it now looks - fine, thin, sparse drops - next to the ground it falls on.
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

#include "engine/Blocks.h"
#include "engine/GenConfig.h"
#include "engine/Player.h"
#include "engine/Sky.h"
#include "engine/TexturePack.h"
#include "engine/World.h"

using namespace vc;

void writePng(const std::string& path, int w, int h, const std::vector<uint8_t>& rgba);
#include "soft_render.h"

int main(int argc, char** argv) {
    World w(4242, Dimension::Overworld);
    w.ensureChunksAround(0, 0, 3, 1000);
    Scene scene = meshWorld(w, 0, 0, 3);

    Player cam;
    const int gx = 8, gz = 8;
    cam.pos = Vec3(gx + 0.5f, (float)w.skyHeight(gx, gz) + 1.0f, gz + 0.5f);
    cam.yaw = 0.7f;
    cam.pitch = 0.12f;

    // Overcast, like rain: a grey sky and a dimmer world.
    gSky[0] = 0.55f, gSky[1] = 0.58f, gSky[2] = 0.62f;
    gBrightness = 0.62f;

    buildPrecipitation(w, cam.eye(), Precipitation::Rain, 2.5f, 0.85f, 0.75f, scene.particles);
    std::printf("rain: %zu vertices (%zu quads) around the camera\n", scene.particles.size(), scene.particles.size() / 6);

    int size = 0;
    std::vector<uint8_t> atlas = buildFallbackAtlas(size);
    std::vector<uint8_t> img = renderRgba(scene, cam, atlas, size, 72);
    writePng(argv[1], gImageW, gImageH, img);
    std::printf("wrote %s (%dx%d)\n", argv[1], gImageW, gImageH);
    return 0;
}
