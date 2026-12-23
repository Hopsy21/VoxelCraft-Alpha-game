// 2.2.0: the ambience bed has to change with the place - biome, depth, time of day - or it is just noise
// that never ends. This drives the choice over real ground and checks that every case gives its own bed.
#include <cmath>
#include <cstdio>
#include <set>
#include <string>

#include "engine/Blocks.h"
#include "engine/Game.h"
#include "engine/GenConfig.h"
#include "engine/World.h"

using namespace vc;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

int main() {
    World w(4242, Dimension::Overworld);
    w.ensureChunksAround(0, 0, 6, 100000);

    // The surface somewhere near the origin, and the bed there in the day and at night.
    const int gx = 8, gz = 8;
    const int gy = w.skyHeight(gx, gz);
    const Vec3 surface(gx + 0.5f, (float)gy + 0.1f, gz + 0.5f);
    const std::string day = ambienceTrackFor(w, surface, 6000, "overworld");
    const std::string night = ambienceTrackFor(w, surface, 16000, "overworld");
    std::printf("surface %d %d %d: day %s, night %s\n", gx, gy, gz, day.c_str(), night.c_str());
    CHECK(day.find("_day.ogg") != std::string::npos);
    CHECK(night.find("_night.ogg") != std::string::npos);
    CHECK(day != night);

    // Under a roof of stone: the cave bed, whatever the time.
    const Vec3 deep(gx + 0.5f, (float)gy - 30.0f, gz + 0.5f);
    for (int y = gy - 34; y <= gy - 28; ++y) w.setBlock(gx, y, gz, STONE);
    const std::string caveDay = ambienceTrackFor(w, deep, 6000, "overworld");
    const std::string caveNight = ambienceTrackFor(w, deep, 16000, "overworld");
    std::printf("underground: %s (night %s)\n", caveDay.c_str(), caveNight.c_str());
    CHECK(caveDay == "amb_cave.ogg" && caveNight == "amb_cave.ogg");

    // The music's own cave contexts agree with it.
    CHECK(ambienceTrackFor(w, surface, 6000, "caves") == "amb_cave.ogg");
    CHECK(ambienceTrackFor(w, surface, 6000, "deepstone") == "amb_cave.ogg");

    // Different biomes give different beds: walk a long way and collect what comes up.
    std::set<std::string> seen;
    for (int x = -3000; x <= 3000; x += 137) {
        for (int z = -3000; z <= 3000; z += 311) {
            const int h = w.skyHeight(x, z);
            seen.insert(ambienceTrackFor(w, Vec3(x + 0.5f, (float)h + 0.1f, z + 0.5f), 6000, "overworld"));
        }
    }
    std::printf("biomes found on a long walk:");
    for (const auto& s : seen) std::printf(" %s", s.c_str());
    std::printf("\n");
    CHECK(seen.size() >= 3);

    // Other dimensions are not silent and not the overworld bed.
    World nether(4242, Dimension::Nether);
    CHECK(ambienceTrackFor(nether, Vec3(0.5f, 60.5f, 0.5f), 6000, "nether") == "amb_cave.ogg");

    if (failures == 0) std::printf("ambience: all checks passed\n");
    return failures ? 1 : 0;
}
