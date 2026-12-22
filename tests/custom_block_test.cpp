// 2.2.0: a cell of small blocks picked up whole as a custom block, put back, and saved.
#include <cstdio>
#include <cmath>
#include <filesystem>
#include "engine/Blocks.h"
#include "engine/GenConfig.h"
#include "engine/Save.h"
#include "engine/Session.h"
#include "engine/World.h"
using namespace vc;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

int main() {
    namespace fs = std::filesystem;
    fs::path root = fs::temp_directory_path() / "vc_custom_block";
    fs::remove_all(root);
    Settings settings;
    settings.renderDistance = 2;
    settings.crosshair = true;
    WorldInfo info;
    info.folder = createWorldFolder(root.string());
    info.name = "custom";
    info.seed = 7;
    info.mode = GameMode::Survival;
    Session s(info, PlayerState{});
    double t = 0;
    auto run = [&](float seconds) { for (float e = 0; e < seconds; e += 1 / 60.0f) s.update(1 / 60.0f, t += 1 / 60.0, 600, 270, settings); };
    run(1.0f);
    CHECK(s.player().onGround);

    // A cell of small blocks beside the player: stone on the bottom four, planks on the top four.
    World& w = s.currentWorld();
    const int x0 = (int)std::floor(s.player().pos.x) + 2;
    const int y0 = (int)std::floor(s.player().pos.y) + 1;  // at eye level, so a level ray hits it
    const int z0 = (int)std::floor(s.player().pos.z);
    w.setBlock(x0, y0 - 1, z0, STONE);  // a pedestal to put it back onto
    w.setBlock(x0, y0, z0, AIR);
    for (int q = 0; q < 8; ++q) w.setQuarter(x0, y0, z0, q, q < 4 ? STONE : PLANKS);
    std::printf("built cell at %d %d %d\n", x0, y0, z0);

    // Break it without sneaking: one custom block, not eight cubes. A pickaxe in hand, the cell straight ahead.
    s.inventory().slots[0] = {STONE_PICKAXE, 1, 0};
    s.selectedSlot() = 0;
    s.player().yaw = 1.5708f;
    s.player().pitch = 0.0f;
    run(0.1f);
    s.player().yaw = 1.5708f;  // the +x side: this is where the cell is
    run(1 / 60.0f);
    { RayHit look = s.pick(400, 135); std::printf("looking at %d %d %d (want %d %d %d)\n", look.x, look.y, look.z, x0, y0, z0); }
    s.touchDown(1, 400, 135, t);
    run(2.0f);
    s.touchUp(1, 400, 135, t);
    run(0.2f);
    int found = -1;
    for (int i = 0; i < kInventorySize; ++i)
        if (s.inventory().slots[i].id == CUSTOM_BLOCK) found = i;
    CHECK(found >= 0);
    std::printf("after break: slot %d holds id %d count %d damage %d; cell now %d\n", found,
                s.inventory().slots[found].id, s.inventory().slots[found].count,
                s.inventory().slots[found].damage, (int)w.getBlock(x0, y0, z0));
    CHECK(found >= 0 && s.inventory().slots[found].count == 1);
    CHECK(w.getBlock(x0, y0, z0) == AIR && !w.hasQuarters(x0, y0, z0));

    // Put it back: the same arrangement returns in one go, filling all eight cells.
    {
        ItemStack custom{};
        for (int i = 0; i < kInventorySize; ++i)
            if (s.inventory().slots[i].id == CUSTOM_BLOCK) { custom = s.inventory().slots[i]; s.inventory().slots[i] = {}; break; }
        s.inventory().slots[s.selectedSlot()] = custom;
        RayHit placeAt;
        placeAt.hit = true, placeAt.x = x0, placeAt.y = y0 - 1, placeAt.z = z0, placeAt.nx = 0, placeAt.ny = 1, placeAt.nz = 0;  // the pedestal's top face: the block goes into the empty cell above it
        s.useItem(placeAt);
    }
    {
        int still = 0;
        for (int i = 0; i < kInventorySize; ++i) if (s.inventory().slots[i].id == CUSTOM_BLOCK) still += s.inventory().slots[i].count;
        std::printf("after place: cell %d quarters %d, %d custom items left, %zu arrangements\n",
                    (int)w.getBlock(x0, y0, z0), (int)w.hasQuarters(x0, y0, z0), still, s.stats().customs.size());
        CHECK(w.hasQuarters(x0, y0, z0));  // the cell's base block is its lowest quarter, so the quarters are the check
        int stone = 0, planks = 0;
        for (int q = 0; q < 8; ++q) { int id = w.quarterAt(x0, y0, z0, q); if (id == STONE) ++stone; else if (id == PLANKS) ++planks; }
        std::printf("  cells back: %d stone, %d planks\n", stone, planks);
        CHECK(stone == 4 && planks == 4);
        CHECK(still == 0);
    }
    // Save and reload: the arrangement has to come back with the item.
    std::printf("before save: %zu arrangements, slot0 id %d\n", s.stats().customs.size(), s.inventory().slots[0].id);
    s.save();
    WorldInfo info2 = info;
    PlayerState reloaded;
    CHECK(loadLevel(info.folder, info2, reloaded));
    std::printf("after reload: %zu arrangements, slot0 id %d damage %d\n", reloaded.customs.size(),
                (int)reloaded.inventory.slots[0].id, (int)reloaded.inventory.slots[0].damage);
    CHECK(reloaded.customs.size() == 1);
    if (!reloaded.customs.empty()) {
        CHECK(reloaded.customs[0].first == 255);
        CHECK(reloaded.customs[0].second[0] == STONE && reloaded.customs[0].second[4] == PLANKS);
    }
    fs::remove_all(root);
    std::printf(failures ? "custom block: %d FAILURES\n" : "custom block: all checks passed\n", failures);
    return failures ? 1 : 0;
}
