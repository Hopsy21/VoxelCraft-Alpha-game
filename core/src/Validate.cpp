#include "vcs/Validate.h"

#include <set>

namespace vcs {
namespace {

const std::set<std::string> kTools = {"", "pickaxe", "axe", "shovel"};
const std::set<std::string> kBases = {"pig", "sheep", "cow", "chicken", "spider", "zombie", "slime", "villager"};

struct Checker {
    const Addon& a;
    std::vector<Issue> out;

    void err(const std::string& where, const std::string& msg) { out.push_back({Issue::Level::Error, where, msg}); }
    void warn(const std::string& where, const std::string& msg) { out.push_back({Issue::Level::Warning, where, msg}); }

    // A texture name ("ruby.png") must exist as textures/mod/<name>.
    void texture(const std::string& where, const std::string& name, bool required) {
        if (name.empty()) {
            if (required) warn(where, "has no texture: the game shows a placeholder");
            return;
        }
        if (name.size() < 5 || name.compare(name.size() - 4, 4, ".png") != 0) {
            err(where, "texture \"" + name + "\" must be a .png file");
            return;
        }
        if (!a.asset("textures/mod/" + name)) err(where, "texture textures/mod/" + name + " is missing");
    }

    void model(const std::string& where, const std::string& name) {
        if (name.empty()) return;
        if (!a.asset("models/" + name)) err(where, "model models/" + name + " is missing");
    }

    // A key used in recipes or drops: our own "ns:id" must exist; plain keys are the game's.
    void key(const std::string& where, const std::string& k) {
        if (k.empty()) {
            err(where, "uses an empty item key");
            return;
        }
        const auto colon = k.find(':');
        if (colon != std::string::npos && k.substr(0, colon) == a.ns && !a.ownsKey(k))
            err(where, "\"" + k + "\" is not a block or item of this add-on");
    }

    void id(const std::string& where, const std::string& v, std::set<std::string>& seen) {
        if (!validId(v)) err(where, "id \"" + v + "\" must be 1-48 characters of a-z, 0-9 and _");
        else if (!seen.insert(v).second) err(where, "id \"" + v + "\" is used twice");
    }

    void run() {
        if (a.manifest.name.empty()) err("manifest", "the add-on needs a name");
        if (a.manifest.version.empty()) warn("manifest", "no version: \"1.0\" is a good start");
        if (!validId(a.ns)) err("content", "namespace \"" + a.ns + "\" must be 1-48 characters of a-z, 0-9 and _");
        if (a.blocks.empty() && a.items.empty() && a.mobs.empty() && a.recipes.empty() && a.smelting.empty())
            warn("content", "the add-on is empty");

        std::set<std::string> ids;  // blocks and items share one key space
        for (size_t i = 0; i < a.blocks.size(); ++i) {
            const Block& b = a.blocks[i];
            const std::string w = "blocks[" + std::to_string(i) + "] " + b.id;
            id(w, b.id, ids);
            if (b.name.empty()) warn(w, "has no name: the game shows its id");
            if (b.textures.perFace()) {
                texture(w + " top", b.textures.top, true);
                texture(w + " side", b.textures.side, true);
                texture(w + " bottom", b.textures.bottom, true);
            } else {
                texture(w, b.textures.all, b.model.empty());
            }
            if (b.hardness < 0 || b.hardness > 50) err(w, "hardness must be between 0 and 50");
            if (!kTools.count(b.tool)) err(w, "tool must be pickaxe, axe, shovel or empty");
            if (!b.drop.empty()) key(w + " drop", b.drop);
            model(w, b.model);
        }
        for (size_t i = 0; i < a.items.size(); ++i) {
            const Item& it = a.items[i];
            const std::string w = "items[" + std::to_string(i) + "] " + it.id;
            id(w, it.id, ids);
            if (it.name.empty()) warn(w, "has no name: the game shows its id");
            texture(w, it.texture, true);
            if (it.stack < 1 || it.stack > 64) err(w, "stack must be between 1 and 64");
            if (it.food < 0 || it.food > 20) err(w, "food must be between 0 and 20");
        }
        std::set<std::string> mobIds;
        for (size_t i = 0; i < a.mobs.size(); ++i) {
            const Mob& m = a.mobs[i];
            const std::string w = "mobs[" + std::to_string(i) + "] " + m.id;
            id(w, m.id, mobIds);
            if (!kBases.count(m.base)) err(w, "base must be one of pig, sheep, cow, chicken, spider, zombie, slime, villager");
            texture(w, m.texture, m.model.empty());
            if (!m.face.empty()) texture(w + " face", m.face, false);
            model(w, m.model);
            if (m.health < 1 || m.health > 1000) err(w, "health must be between 1 and 1000");
            if (m.spawn < 0 || m.spawn > 1) err(w, "spawn must be between 0 and 1");
            for (size_t k = 0; k < m.drops.size(); ++k) {
                key(w + " drops[" + std::to_string(k) + "]", m.drops[k].item);
                if (m.drops[k].count < 1 || m.drops[k].count > 64) err(w, "drop count must be between 1 and 64");
            }
        }
        for (size_t i = 0; i < a.recipes.size(); ++i) {
            const Recipe& r = a.recipes[i];
            const std::string w = "recipes[" + std::to_string(i) + "]";
            key(w + " result", r.result);
            if (r.count < 1 || r.count > 64) err(w, "count must be between 1 and 64");
            if (r.type == "shaped") {
                if (r.pattern.empty() || r.pattern.size() > 3) err(w, "pattern needs 1 to 3 rows");
                for (const std::string& row : r.pattern) {
                    if (row.empty() || row.size() > 3) err(w, "every pattern row needs 1 to 3 characters");
                    for (char c : row)
                        if (c != ' ' && !r.key.count(std::string(1, c)))
                            err(w, std::string("pattern uses '") + c + "' but the key does not define it");
                }
                for (const auto& [ch, item] : r.key) key(w + " key " + ch, item);
            } else if (r.type == "shapeless") {
                if (r.ingredients.empty() || r.ingredients.size() > 9) err(w, "shapeless recipes need 1 to 9 ingredients");
                for (const std::string& s : r.ingredients) key(w + " ingredient", s);
            } else {
                err(w, "type must be shaped or shapeless");
            }
        }
        for (size_t i = 0; i < a.smelting.size(); ++i) {
            const std::string w = "smelting[" + std::to_string(i) + "]";
            key(w + " input", a.smelting[i].input);
            key(w + " output", a.smelting[i].output);
        }
    }
};

}  // namespace

bool validId(const std::string& id) {
    if (id.empty() || id.size() > 48) return false;
    for (char c : id)
        if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_')) return false;
    return true;
}

std::vector<Issue> validate(const Addon& addon) {
    Checker c{addon, {}};
    c.run();
    return c.out;
}

bool hasErrors(const std::vector<Issue>& issues) {
    for (const Issue& i : issues)
        if (i.level == Issue::Level::Error) return true;
    return false;
}

std::string format(const Issue& i) {
    return std::string(i.level == Issue::Level::Error ? "error: " : "warning: ") + i.where + ": " + i.message;
}

}  // namespace vcs
