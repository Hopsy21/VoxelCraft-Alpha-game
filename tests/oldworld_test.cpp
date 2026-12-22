// 2.2.0: worlds saved before the quarter support still load, save and reload unchanged.
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <vector>
#include "engine/Blocks.h"
#include "engine/World.h"
using namespace vc;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

int main() {
    namespace fs = std::filesystem;

    // 1. A 1.3.0 world: VCC1 chunks, where 88 is glowstone and 153 is soul sand.
    {
        fs::path dir = fs::temp_directory_path() / "vc_old_1";
        fs::remove_all(dir);
        fs::create_directories(dir);
        std::vector<uint8_t> file = {'V', 'C', 'C', '1'};
        for (int i = 0; i < 128; ++i) file.insert(file.end(), {255, (uint8_t)(i % 2 ? 88 : 153)});
        std::ofstream((dir / "c.0.0.bin").string(), std::ios::binary).write((const char*)file.data(), (std::streamsize)file.size());
        World w(1, Dimension::Nether);
        w.setStorageDir(dir.string());
        w.ensureChunksAround(0, 0, 0, 1);
        int glow = 0, soul = 0;
        for (ItemId b : w.getChunk(0, 0)->blocks) soul += b == NETHERRACK, glow += b == POWERSTONE_ORE;
        std::printf("old VCC1 world: netherrack %d, powerstone ore %d\n", soul, glow);
        CHECK(glow > 0 && soul > 0);
        CHECK(w.getChunk(0, 0)->sub.empty());  // an old world has no quarter cells
        // Save it again and reload: the world has to come back the same.
        w.saveModifiedChunks();
        World again(1, Dimension::Nether);
        again.setStorageDir(dir.string());
        again.ensureChunksAround(0, 0, 0, 1);
        CHECK(again.getBlock(0, 0, 0) == w.getBlock(0, 0, 0));
        int glow2 = 0;
        for (ItemId b : again.getChunk(0, 0)->blocks) glow2 += b == POWERSTONE_ORE;
        std::printf("  after save+reload: powerstone ore %d\n", glow2);
        CHECK(glow2 == glow);
        CHECK(again.getChunk(0, 0)->sub.empty());
    }

    // 2. A world generated now, no quarters anywhere: save, reload, same blocks, still no quarter cells.
    {
        fs::path dir = fs::temp_directory_path() / "vc_old_2";
        fs::remove_all(dir);
        fs::create_directories(dir);
        World w(4242, Dimension::Overworld);
        w.setStorageDir(dir.string());
        w.ensureChunksAround(0, 0, 2, 100000);
        w.setBlock(3, 100, 3, STONE);
        w.setBlock(4, 100, 3, GLASS);
        w.saveModifiedChunks();
        World r(4242, Dimension::Overworld);
        r.setStorageDir(dir.string());
        r.ensureChunksAround(0, 0, 2, 100000);
        CHECK(r.getBlock(3, 100, 3) == STONE && r.getBlock(4, 100, 3) == GLASS);
        bool anyQuarters = false;
        for (auto& [k, c] : r.chunks()) anyQuarters |= !c->sub.empty();
        std::printf("plain world reloaded: stone %d glass %d, quarter cells %d\n", (int)r.getBlock(3, 100, 3),
                    (int)r.getBlock(4, 100, 3), (int)anyQuarters);
        CHECK(!anyQuarters);
    }

    // 3. The 0.3 generator flag still round-trips through the world config.
    {
        GenConfig oc = GenConfig::defaults();
        oc.oldWorld = true;
        GenConfig back = GenConfig::fromJson(oc.toJson());
        CHECK(back.oldWorld && !GenConfig::fromJson(GenConfig::defaults().toJson()).oldWorld);
        std::printf("old-world generator flag: %d\n", (int)back.oldWorld);
    }

    if (failures == 0) std::printf("old worlds: all checks passed\n");
    return failures ? 1 : 0;
}
