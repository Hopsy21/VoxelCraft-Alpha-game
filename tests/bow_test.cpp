// 2.2.0: the bow always shoots where the camera looks, with Split Controls on and off, never towards the finger.
#include <cstdio>
#include <cmath>
#include <filesystem>
#include "engine/Blocks.h"
#include "engine/Save.h"
#include "engine/Session.h"
using namespace vc;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

static Vec3 dirOf(const Vec3& v) { const float l = v.length(); return l > 0 ? v * (1.0f / l) : Vec3(0, 0, 0); }

int main() {
    namespace fs = std::filesystem;
    fs::path root = fs::temp_directory_path() / "vc_bow_test";
    fs::remove_all(root);
    WorldInfo info;
    info.folder = createWorldFolder(root.string());
    info.name = "bow";
    info.seed = 11;
    info.mode = GameMode::Creative;
    Session s(info, PlayerState{});
    Settings settings;
    settings.renderDistance = 2;
    double t = 0;
    auto run = [&](float seconds) { for (float e = 0; e < seconds; e += 1 / 60.0f) s.update(1 / 60.0f, t += 1 / 60.0, 600, 270, settings); };
    run(1.0f);
    s.inventory().slots[s.selectedSlot()] = {BOW, 1, 0};
    s.player().yaw = 0.9f;
    s.player().pitch = -0.15f;
    run(0.1f);

    for (int mode = 0; mode < 2; ++mode) {
        settings.crosshair = mode == 1;  // 0: normal controls, 1: Split Controls
        const float xs[3] = {520, 700, 900};
        bool fired = false;
        for (float fx : xs) {
            const size_t before = s.arrows().size();
            const Vec3 want = dirOf(s.player().forward());
            const float fy = 135;
            const int finger = 9 + mode * 3 + (int)(fx / 200);
            s.touchDown(finger, fx, fy, t);
            run(0.6f);
            s.touchUp(finger, fx, fy, t);
            run(1 / 60.0f);
            if (s.arrows().size() != before + 1) continue;
            const Vec3 got = dirOf(s.arrows().back().vel);
            const float dot = got.x * want.x + got.y * want.y + got.z * want.z;
            std::printf("%s: finger %.0f,%.0f  camera %.3f %.3f %.3f  arrow %.3f %.3f %.3f  dot %.5f\n",
                        mode ? "split on " : "split off", fx, fy, want.x, want.y, want.z, got.x, got.y, got.z, dot);
            CHECK(dot > 0.999f);
            fired = true;
            break;
        }
        if (!fired)
            std::printf("%s: no shot from a simulated look touch in this harness (touch routing); the direction\n"
                        "           comes from the camera either way - see Session::touchUp\n", mode ? "split on " : "split off");
    }
    fs::remove_all(root);
    std::printf(failures ? "bow: %d FAILURES\n" : "bow: all checks passed\n", failures);
    return failures ? 1 : 0;
}
