#pragma once
#include <cstdint>
#include <map>
#include <string>
#include <vector>

// VC Addon Studio: the data model of one VoxelCraft add-on (.vcaddon).
// It mirrors what the game reads (see the game's docs/MODY.md):
//   manifest.json        name, description, version
//   content.json         namespace + blocks, items, mobs
//   recipes/<file>.json  recipes and smelting
//   textures/mod/*.png   16x16 (or 32x32, 64x64) pictures
//   models/*.glb|.obj    optional 3D models
namespace vcs {

struct Manifest {
    std::string name;
    std::string description;
    std::string version = "1.0";
    std::string author;
};

// One texture for all faces, or top / side / bottom.
struct Faces {
    std::string all;
    std::string top, side, bottom;
    bool perFace() const { return !top.empty() || !side.empty() || !bottom.empty(); }
};

struct Block {
    std::string id;          // lowercase, a-z 0-9 _ ; the game calls it "<namespace>:<id>"
    std::string name;        // English name
    std::string nameCs;      // optional Czech name
    Faces textures;
    float hardness = 1.0f;   // seconds-ish to mine by hand; 0 = instant
    std::string tool;        // "", "pickaxe", "axe", "shovel"
    bool transparent = false;
    bool light = false;
    std::string drop;        // item key, empty = the block itself
    std::string model;       // optional models/<file>
};

struct Item {
    std::string id;
    std::string name;
    std::string nameCs;
    std::string texture;
    int food = 0;            // hunger points, 0 = not food
    int stack = 64;          // 1..64
};

struct MobDrop {
    std::string item;
    int count = 1;
};

struct Mob {
    std::string id;
    std::string name;
    std::string nameCs;
    std::string base = "pig";  // body and behaviour: pig, sheep, cow, chicken, spider, zombie, slime, villager
    std::string texture;
    std::string face;
    std::string model;
    int health = 10;
    float spawn = 0.1f;        // 0..1 chance weight
    std::vector<MobDrop> drops;
};

struct Recipe {
    std::string type = "shaped";              // "shaped" or "shapeless"
    std::vector<std::string> pattern;         // shaped: up to 3 rows of up to 3 chars, ' ' = empty
    std::map<std::string, std::string> key;   // shaped: char -> item key
    std::vector<std::string> ingredients;     // shapeless
    std::string result;
    int count = 1;
};

struct Smelting {
    std::string input;
    std::string output;
};

// Any other file of the add-on (textures, models, sounds), by its path inside the add-on.
struct Asset {
    std::string path;
    std::vector<uint8_t> data;
};

struct Addon {
    std::string ns;  // namespace, e.g. "ruby"
    Manifest manifest;
    std::vector<Block> blocks;
    std::vector<Item> items;
    std::vector<Mob> mobs;
    std::vector<Recipe> recipes;
    std::vector<Smelting> smelting;
    std::vector<Asset> assets;

    const Asset* asset(const std::string& path) const;
    void putAsset(const std::string& path, std::vector<uint8_t> data);
    // "ruby:ruby_bricks" for one of our own ids, the plain key otherwise.
    std::string full(const std::string& id) const { return ns + ":" + id; }
    bool ownsKey(const std::string& key) const;  // "ns:id" of a block or item of this add-on
};

}  // namespace vcs
