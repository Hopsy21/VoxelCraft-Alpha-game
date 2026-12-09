// 4.0 VoxelSoftworks Skyblock: a server world in the void. The HUB stands at the spawn; every player who
// joins gets a small island of their own (grass, an oak tree, a chest with a start), which only they and the
// friends they invite may change. Falling into the void sends a player home instead of killing them.
// The host keeps the islands in <world>/skyblock.txt (owner x z level members...).
#include <cmath>
#include <fstream>
#include <sstream>

#include "Loot.h"
#include "Multiplayer.h"
#include "Session.h"
#include "World.h"

namespace vc {

void Multiplayer::islandSpot(int k, int& x, int& z) {
    // Rows of nine to the south of the HUB (whose row is z = 0).
    x = ((k % 9) - 4) * kIslandSpacing;
    z = (k / 9 + 1) * kIslandSpacing;
}

void Multiplayer::buildIsland(Session& session, int x, int z) {
    World& w = session.worldAt(0);
    const int y = kIslandY;
    // The classic L: a 6 x 3 strip and a 3 x 3 arm, three blocks deep, grass on top.
    for (int dx = 0; dx < 6; ++dx)
        for (int dz = 0; dz < 6; ++dz) {
            if (dz >= 3 && dx >= 3) continue;
            for (int dy = -2; dy <= 0; ++dy) w.setBlockLoading(x + dx, y + dy, z + dz, dy == 0 ? GRASS : DIRT);
        }
    // An oak on the arm.
    const int tx = x + 1, tz = z + 4;
    for (int dy = 1; dy <= 5; ++dy) w.setBlockLoading(tx, y + dy, tz, LOG);
    for (int dy = 3; dy <= 6; ++dy) {
        const int r = dy >= 5 ? 1 : 2;
        for (int dx = -r; dx <= r; ++dx)
            for (int dz = -r; dz <= r; ++dz) {
                if ((dx == 0 && dz == 0 && dy <= 5) || (std::abs(dx) == r && std::abs(dz) == r && dy != 6 && r == 2)) continue;
                if (w.getBlock(tx + dx, y + dy, tz + dz) == AIR) w.setBlockLoading(tx + dx, y + dy, tz + dz, LEAVES);
            }
    }
    // The chest: lava and ice make the endless stone (and water), seeds of life.
    w.setBlockLoading(x + 4, y + 1, z + 1, CHEST);
    ChestContents c{};
    const std::pair<ItemId, int> start[] = {{LAVA_BUCKET, 1}, {ICE, 2}, {OAK_SAPLING, 1}, {CACTUS, 1}, {TALL_GRASS, 1}, {DIRT, 4}};
    int slot = 0;
    for (auto [id, n] : start) c[(size_t)slot++] = ItemStack{id, (uint8_t)n, 0};
    session.setChest(FurnaceKey{0, x + 4, y + 1, z + 1}, c);
}

void Multiplayer::buildHub(Session& session, int cx, int cz) {
    World& w = session.worldAt(0);
    const int y = kIslandY;
    // A round stone platform eleven blocks across with a grass middle and lights at the edge.
    for (int dx = -7; dx <= 7; ++dx)
        for (int dz = -7; dz <= 7; ++dz) {
            const int d2 = dx * dx + dz * dz;
            if (d2 > 50) continue;
            for (int dy = -3; dy <= 0; ++dy) {
                if (dy < 0 && d2 > 50 + dy * 14) continue;  // narrower underneath
                w.setBlockLoading(cx + dx, y + dy, cz + dz, dy == 0 ? (d2 <= 8 ? GRASS : STONE_BRICKS) : dy == -1 ? STONE : COBBLESTONE);
            }
            if (d2 >= 40 && d2 <= 50 && (dx + dz) % 4 == 0) w.setBlockLoading(cx + dx, y + 1, cz + dz, TORCH);
        }
}

void Multiplayer::skyStart(Session& session) {
    skyblock_ = true;
    islandFile_ = session.info().folder + "/skyblock.txt";
    islands_.clear();
    std::ifstream in(islandFile_);
    for (std::string line; std::getline(in, line);) {
        std::istringstream ls(line);
        Island is;
        if (!(ls >> is.owner >> is.x >> is.z >> is.level)) continue;
        for (std::string m; ls >> m;) is.members.push_back(m);
        islands_.push_back(is);
    }
    rules_.protectSpawn = true;
    rules_.radius = 12;
    const int cx = (int)std::floor(rules_.spawnX), cz = (int)std::floor(rules_.spawnZ);
    if (session.worldAt(0).getBlock(cx, kIslandY, cz) == AIR) {
        session.worldAt(0).ensureChunksAround(cx >> 4, cz >> 4, 1, 9);
        if (session.worldAt(0).getBlock(cx, kIslandY, cz) == AIR) buildHub(session, cx, cz);
    }
    session.teleport(Vec3(cx + 0.5f, kIslandY + 1.0f, cz + 0.5f));  // the server's own figure waits on the HUB
    // The island's stone generator gets better with its level: ores among the cobblestone.
    session.generatorBlock = [this](int x, int z) -> ItemId {
        int tier = 0;
        for (const Island& is : islands_)
            if (std::abs(x - (is.x + 2)) <= is.radius() && std::abs(z - (is.z + 2)) <= is.radius()) tier = generatorTier(is.level);
        static uint32_t rng = 0x9e3779b9u;
        rng = rng * 1664525u + 1013904223u;
        const int roll = (int)((rng >> 8) % 1000);
        // per mille: coal, iron, bronze, steel, ruby (tier 0 makes only cobblestone and a little coal)
        static const int kOdds[6][5] = {{30, 0, 0, 0, 0}, {60, 30, 0, 0, 0}, {70, 50, 25, 0, 0},
                                        {70, 60, 40, 20, 0}, {70, 70, 50, 35, 8}, {80, 80, 60, 50, 20}};
        static const ItemId kOre[5] = {COAL_ORE, IRON_ORE, BRONZE_ORE, STEEL_ORE, RUBY_ORE};
        int acc = 0;
        for (int k = 0; k < 5; ++k)
            if (roll < (acc += kOdds[tier][k])) return kOre[k];
        return tier >= 2 && roll >= 990 ? (ItemId)STONE : (ItemId)COBBLESTONE;
    };
}

void Multiplayer::skySave() const {
    std::ofstream out(islandFile_);
    for (const Island& is : islands_) {
        out << is.owner << ' ' << is.x << ' ' << is.z << ' ' << is.level;
        for (const std::string& m : is.members) out << ' ' << m;
        out << '\n';
    }
}

Multiplayer::Island* Multiplayer::islandOf(const std::string& name) {
    for (Island& is : islands_)
        if (is.owner == name) return &is;
    for (Island& is : islands_)
        if (is.has(name)) return &is;
    return nullptr;
}

Multiplayer::Island& Multiplayer::islandFor(Session& session, const std::string& name) {
    if (Island* is = islandOf(name)) return *is;
    Island is;
    is.owner = name;
    islandSpot((int)islands_.size(), is.x, is.z);
    buildIsland(session, is.x, is.z);
    islands_.push_back(is);
    skySave();
    return islands_.back();
}

bool Multiplayer::skyMayEdit(const std::string& name, int x, int z) const {
    for (const Island& is : islands_) {
        const int r = is.radius();
        if (std::abs(x - (is.x + 2)) <= r && std::abs(z - (is.z + 2)) <= r) return is.has(name);
    }
    return false;  // the void between the islands and the HUB belong to nobody
}

void Multiplayer::skySendIslands(int id, const std::string& name) {
    net::Writer w;
    std::vector<const Island*> mine;
    for (const Island& is : islands_)
        if (is.has(name)) mine.push_back(&is);
    w.u8((uint8_t)std::min<size_t>(mine.size(), 32));
    for (size_t i = 0; i < mine.size() && i < 32; ++i) w.i32(mine[i]->x + 2).i32(mine[i]->z + 2).u16((uint16_t)mine[i]->radius());
    sendTo(id, IslandMsg, w);
}

void Multiplayer::skyHome(int id, const std::string& name) {
    const Island* is = islandOf(name);
    if (!is) return;
    sendTo(id, TeleportMsg, net::Writer().f32(is->x + 2.5f).f32(kIslandY + 1.0f).f32(is->z + 1.5f));
}

bool Multiplayer::skyCommand(Session& session, int id, const std::string& name, const std::string& text) {
    std::istringstream in(text);
    std::string cmd, sub, arg;
    in >> cmd >> sub >> arg;
    auto say = [&](const std::string& line) { sendTo(id, ChatMsg, net::Writer().str("[Skyblock] " + line)); };
    if (cmd == "/hub" || cmd == "/spawn") {
        sendTo(id, TeleportMsg, net::Writer().f32(rules_.spawnX).f32(kIslandY + 1.0f).f32(rules_.spawnZ));
        say("Vítej v HUBu");
        return true;
    }
    if (cmd != "/is" && cmd != "/island") return false;
    if (sub.empty() || sub == "home" || sub == "domu") {
        islandFor(session, name);
        skyHome(id, name);
        return true;
    }
    if (sub == "invite" || sub == "pozvat") {
        Island* is = nullptr;
        for (Island& i : islands_)
            if (i.owner == name) is = &i;
        if (!is) return say("Nemáš vlastní ostrov"), true;
        if (arg.empty() || arg == name) return say("Použití: /is invite <hráč>"), true;
        if (!is->has(arg)) is->members.push_back(arg);
        skySave();
        say(arg + " může stavět na tvém ostrově");
        for (const Player& p : players_)
            if (p.name == arg) {
                skySendIslands(p.id, arg);
                sendTo(p.id, ChatMsg, net::Writer().str("[Skyblock] " + name + " tě pozval na ostrov: /is visit " + name));
            }
        return true;
    }
    if (sub == "kick" || sub == "odebrat") {
        for (Island& i : islands_)
            if (i.owner == name) {
                i.members.erase(std::remove(i.members.begin(), i.members.end(), arg), i.members.end());
                skySave();
                for (const Player& p : players_)
                    if (p.name == arg) skySendIslands(p.id, arg);
                return say(arg + " už na tvém ostrově nestaví"), true;
            }
        return say("Nemáš vlastní ostrov"), true;
    }
    if (sub == "visit" || sub == "navstivit") {
        for (const Island& i : islands_)
            if (i.owner == arg) {
                sendTo(id, TeleportMsg, net::Writer().f32(i.x + 2.5f).f32(kIslandY + 1.0f).f32(i.z + 1.5f));
                return say("Ostrov hráče " + arg), true;
            }
        return say("Takový ostrov tu není"), true;
    }
    if (sub == "level" || sub == "uroven") {
        Island* is = islandOf(name);
        if (!is) return say("Nemáš ostrov"), true;
        // One level for every 100 blocks built (stone and the like count, dirt and leaves less).
        World& w = session.worldAt(0);
        const int r = is->radius(), mx = is->x + 2, mz = is->z + 2;
        w.ensureChunksAround(mx >> 4, mz >> 4, r / 16 + 1, 999);
        long points = 0;
        for (int x = mx - r; x <= mx + r; ++x)
            for (int z = mz - r; z <= mz + r; ++z)
                for (int y = 1; y < kChunkHeight; ++y) {
                    const ItemId b = w.getBlock(x, y, z);
                    if (b == AIR || isLiquid(b)) continue;
                    points += (b == DIRT || b == GRASS || b == LEAVES) ? 1 : 3;
                }
        const int old = is->level;
        is->level = std::max(0, (int)(points / 300) - 1);
        skySave();
        say("Úroveň ostrova: " + std::to_string(is->level) + " (velikost " + std::to_string(2 * is->radius() + 1) + " bloků)");
        if (is->level > old)
            for (const Player& p : players_)
                if (is->has(p.name)) skySendIslands(p.id, p.name);
        return true;
    }
    if (sub == "generator" || sub == "generatory" || sub == "upgrade") {
        const Island* is = islandOf(name);
        if (!is) return say("Nemáš ostrov"), true;
        static const char* kTier[6] = {"kámen + uhlí", "+ železo", "+ bronz", "+ ocel", "+ rubíny", "víc všech rud"};
        const int t = generatorTier(is->level);
        say("Generátor: stupeň " + std::to_string(t + 1) + "/6 (" + kTier[t] + "). Láva + voda = generátor.");
        if (t < 5) say("Další vylepšení na úrovni ostrova " + std::to_string(t + 1) + " (" + kTier[t + 1] + "): /is level");
        return true;
    }
    if (sub == "top" || sub == "zebricek") {
        std::vector<const Island*> all;
        for (const Island& i : islands_) all.push_back(&i);
        std::sort(all.begin(), all.end(), [](const Island* a, const Island* b) { return a->level > b->level; });
        for (size_t i = 0; i < all.size() && i < 5; ++i)
            say(std::to_string(i + 1) + ". " + all[i]->owner + " - úroveň " + std::to_string(all[i]->level));
        return true;
    }
    say("/is · /is invite <hráč> · /is kick <hráč> · /is visit <hráč> · /is level · /is generator · /is top · /hub");
    return true;
}

void Multiplayer::skyVoid(double now) {
    for (const Player& p : players_) {
        if (!p.posed || p.dim != 0 || p.pos.y > 8) continue;
        auto it = std::find_if(voidCooldown_.begin(), voidCooldown_.end(), [&](auto& c) { return c.first == p.id; });
        if (it != voidCooldown_.end() && now - it->second < 3) continue;
        if (it == voidCooldown_.end()) voidCooldown_.emplace_back(p.id, now);
        else it->second = now;
        skyHome(p.id, p.name);
        sendTo(p.id, ChatMsg, net::Writer().str("[Skyblock] Spadl jsi do prázdna - zpátky na ostrov"));
    }
}

}  // namespace vc
