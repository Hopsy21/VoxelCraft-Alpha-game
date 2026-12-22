// 2.2.0: footsteps follow the player's real movement - a run steps faster than a walk, a sneak slower and
// quieter, and nothing plays while the feet are off the ground.
#include <cmath>
#include <cstdio>
#include <filesystem>
#include <vector>
#include "engine/Blocks.h"
#include "engine/Save.h"
#include "engine/Session.h"
#include "engine/World.h"
using namespace vc;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

static bool isStep(Sound s) {
    switch (s) {
        case Sound::Step: case Sound::StepWood: case Sound::StepWet: case Sound::StepSand: case Sound::StepGravel:
        case Sound::StepStone: case Sound::StepSnow: case Sound::StepIce: case Sound::StepGrass: case Sound::StepDirt:
        case Sound::StepLeaves: case Sound::StepGlass: return true;
        default: return false;
    }
}

struct Run {
    int steps = 0;
    std::vector<float> volume, rate, at;  // at: the simulated time of each step
};

int main() {
    namespace fs = std::filesystem;
    fs::path root = fs::temp_directory_path() / "vc_footsteps";
    fs::remove_all(root);
    Settings settings;
    settings.renderDistance = 2;
    WorldInfo info;
    info.folder = createWorldFolder(root.string());
    info.name = "steps";
    info.seed = 7;
    info.mode = GameMode::Creative;  // no hunger, no damage: just the walking
    Session s(info, PlayerState{});
    double t = 0;
    auto run = [&](float seconds) { for (float e = 0; e < seconds; e += 1 / 60.0f) s.update(1 / 60.0f, t += 1 / 60.0, 600, 270, settings); };
    run(1.0f);
    CHECK(s.player().onGround);

    // A flat stone floor to walk on, with the air above it cleared, so nothing in the way can stop a stride.
    World& w = s.currentWorld();
    const int gy = (int)std::floor(s.player().pos.y);
    const int cx = (int)std::floor(s.player().pos.x), cz = (int)std::floor(s.player().pos.z);
    for (int x = cx - 40; x <= cx + 40; ++x)
        for (int z = cz - 40; z <= cz + 40; ++z) {  // wide enough that a 5 s run never reaches the edge
            w.setBlock(x, gy - 1, z, STONE);
            for (int y = gy; y < gy + 4; ++y) w.setBlock(x, y, z, AIR);
        }
    s.player().pos = Vec3(cx + 0.5f, (float)gy, cz + 0.5f);
    s.player().vel = {};
    s.player().yaw = 0;
    run(0.2f);

    Run walk, sprint, sneak;
    float measuredSpeed = 0;
    auto measure = [&](Run& out, float seconds) {
        s.onSoundStyled = [&](Sound snd, float volume, float rate) {
            if (!isStep(snd)) return;
            ++out.steps;
            out.volume.push_back(volume);
            out.rate.push_back(rate);
            out.at.push_back((float)t);
        };
        const Vec3 from = s.player().pos;
        float sumWalked = 0;
        for (float e = 0; e < seconds; e += 1 / 60.0f) {
            s.update(1 / 60.0f, t += 1 / 60.0, 600, 270, settings);
            sumWalked += s.player().walked;
        }
        std::printf("  sum(walked)/s %.2f m/s\n", sumWalked / seconds);
        measuredSpeed = std::hypot(s.player().pos.x - from.x, s.player().pos.z - from.z) / seconds;
        s.onSoundStyled = nullptr;
    };

    // Walk: forward held for three seconds.
    s.autopilot.moveZ = 1;
    run(0.3f);  // get up to speed
    measure(walk, 5.0f);
    const float walkSpeed = measuredSpeed;

    // Sprint: release and press forward again quickly, which is the game's own double tap.
    s.autopilot.moveZ = 0;
    run(0.05f);
    s.autopilot.moveZ = 1;  // tap one
    run(0.05f);
    s.autopilot.moveZ = 0;
    run(0.05f);
    s.autopilot.moveZ = 1;  // tap two, within the game's double tap window
    run(0.05f);
    std::printf("double tap: oldMode %d, sprinting %d, moveZ %.2f\n", (int)s.oldMode(), (int)s.player().sprinting, s.autopilot.moveZ);
    CHECK(s.player().sprinting);
    run(0.3f);
    measure(sprint, 5.0f);
    const float sprintSpeed = measuredSpeed;
    s.autopilot.moveZ = 0;
    run(0.3f);

    // Sneak: the sneak flag held, forward still.
    s.autopilot.moveZ = 1;
    for (int i = 0; i < 20; ++i) { s.player().sneaking = true; run(1 / 60.0f); }
    CHECK(s.player().sneaking);
    measure(sneak, 6.0f);
    const float sneakSpeed = measuredSpeed;
    s.autopilot.moveZ = 0;
    s.player().sneaking = false;
    run(0.3f);

    auto mean = [](const std::vector<float>& v) { float m = 0; for (float x : v) m += x; return v.empty() ? 0.0f : m / (float)v.size(); };
    auto meanGap = [](const Run& r) {
        if (r.at.size() < 3) return 0.0f;
        return (r.at.back() - r.at[1]) / (float)(r.at.size() - 2);  // steady state, past the first step
    };
    std::printf("walk:   %d steps, gap %.3f s, volume %.2f, rate %.2f (speed %.2f m/s)\n", walk.steps, meanGap(walk), mean(walk.volume), mean(walk.rate), walkSpeed);
    std::printf("sprint: %d steps, gap %.3f s, volume %.2f, rate %.2f (speed %.2f m/s)\n", sprint.steps, meanGap(sprint), mean(sprint.volume), mean(sprint.rate), sprintSpeed);
    std::printf("sneak:  %d steps, gap %.3f s, volume %.2f, rate %.2f (speed %.2f m/s)\n", sneak.steps, meanGap(sneak), mean(sneak.volume), mean(sneak.rate), sneakSpeed);

    CHECK(walk.steps >= 4 && sprint.steps >= 4 && sneak.steps >= 2);
    CHECK(sprint.steps > walk.steps);          // a run steps more often than a walk
    CHECK(walk.steps > sneak.steps);           // and a sneak less often than a walk
    CHECK(meanGap(sprint) < meanGap(walk) && meanGap(walk) < meanGap(sneak));
    CHECK(mean(sneak.volume) < mean(walk.volume));      // light steps
    CHECK(mean(sprint.volume) > mean(walk.volume));     // heavy ones
    CHECK(mean(sprint.rate) > mean(walk.rate) && mean(walk.rate) > mean(sneak.rate));

    // In the air: jump and hold forward; no step may play while the feet are off the ground.
    {
        int airSteps = 0, groundSteps = 0;
        bool wasAir = false;
        s.onSoundStyled = [&](Sound snd, float, float) {
            if (!isStep(snd)) return;
            if (wasAir) ++airSteps; else ++groundSteps;
        };
        s.autopilot.moveZ = 1;
        s.autopilot.jump = true;
        for (int i = 0; i < 120; ++i) {
            s.update(1 / 60.0f, t += 1 / 60.0, 600, 270, settings);
            wasAir = !s.player().onGround;
        }
        s.autopilot.jump = false;
        s.autopilot.moveZ = 0;
        s.onSoundStyled = nullptr;
        std::printf("jumping: %d steps in the air, %d on the ground\n", airSteps, groundSteps);
        CHECK(airSteps == 0);
    }

    if (failures == 0) std::printf("footsteps: all checks passed\n");
    return failures ? 1 : 0;
}
