#include "vcs/Serialize.h"

#include "vcs/Json.h"

namespace vcs {
namespace {

std::vector<uint8_t> bytes(const std::string& s) { return std::vector<uint8_t>(s.begin(), s.end()); }
std::string text(const std::vector<uint8_t>& b) { return std::string(b.begin(), b.end()); }

void putStr(Json& o, const char* key, const std::string& v) {
    if (!v.empty()) o.set(key, Json::string(v));
}

Json manifestJson(const Addon& a) {
    Json m = Json::object();
    m.set("name", Json::string(a.manifest.name));
    m.set("description", Json::string(a.manifest.description));
    m.set("version", Json::string(a.manifest.version));
    putStr(m, "author", a.manifest.author);
    m.set("generator", Json::string("VC Addon Studio"));
    return m;
}

Json contentJson(const Addon& a) {
    Json c = Json::object();
    c.set("namespace", Json::string(a.ns));
    Json blocks = Json::array();
    for (const Block& b : a.blocks) {
        Json o = Json::object();
        o.set("id", Json::string(b.id));
        putStr(o, "name", b.name);
        putStr(o, "name_cs", b.nameCs);
        if (b.textures.perFace()) {
            Json t = Json::object();
            putStr(t, "top", b.textures.top);
            putStr(t, "side", b.textures.side);
            putStr(t, "bottom", b.textures.bottom);
            o.set("textures", t);
        } else {
            putStr(o, "texture", b.textures.all);
        }
        o.set("hardness", Json::number(b.hardness));
        putStr(o, "tool", b.tool);
        if (b.transparent) o.set("transparent", Json::fromBool(true));
        if (b.light) o.set("light", Json::fromBool(true));
        putStr(o, "drop", b.drop);
        putStr(o, "model", b.model);
        blocks.push(o);
    }
    Json items = Json::array();
    for (const Item& i : a.items) {
        Json o = Json::object();
        o.set("id", Json::string(i.id));
        putStr(o, "name", i.name);
        putStr(o, "name_cs", i.nameCs);
        putStr(o, "texture", i.texture);
        if (i.food > 0) o.set("food", Json::number(i.food));
        o.set("stack", Json::number(i.stack));
        items.push(o);
    }
    Json mobs = Json::array();
    for (const Mob& m : a.mobs) {
        Json o = Json::object();
        o.set("id", Json::string(m.id));
        putStr(o, "name", m.name);
        putStr(o, "name_cs", m.nameCs);
        o.set("base", Json::string(m.base));
        putStr(o, "texture", m.texture);
        putStr(o, "face", m.face);
        putStr(o, "model", m.model);
        o.set("health", Json::number(m.health));
        o.set("spawn", Json::number(m.spawn));
        if (!m.drops.empty()) {
            Json d = Json::array();
            for (const MobDrop& dr : m.drops) {
                Json x = Json::object();
                x.set("item", Json::string(dr.item));
                x.set("count", Json::number(dr.count));
                d.push(x);
            }
            o.set("drops", d);
        }
        mobs.push(o);
    }
    c.set("blocks", blocks);
    c.set("items", items);
    c.set("mobs", mobs);
    return c;
}

Json recipesJson(const Addon& a) {
    Json r = Json::object();
    Json list = Json::array();
    for (const Recipe& rc : a.recipes) {
        Json o = Json::object();
        o.set("type", Json::string(rc.type));
        if (rc.type == "shaped") {
            Json p = Json::array();
            for (const std::string& row : rc.pattern) p.push(Json::string(row));
            o.set("pattern", p);
            Json k = Json::object();
            for (const auto& [ch, item] : rc.key) k.set(ch, Json::string(item));
            o.set("key", k);
        } else {
            Json ing = Json::array();
            for (const std::string& s : rc.ingredients) ing.push(Json::string(s));
            o.set("ingredients", ing);
        }
        o.set("result", Json::string(rc.result));
        if (rc.count != 1) o.set("count", Json::number(rc.count));
        list.push(o);
    }
    r.set("recipes", list);
    if (!a.smelting.empty()) {
        Json s = Json::array();
        for (const Smelting& sm : a.smelting) {
            Json o = Json::object();
            o.set("input", Json::string(sm.input));
            o.set("output", Json::string(sm.output));
            s.push(o);
        }
        r.set("smelting", s);
    }
    return r;
}

bool parseFile(const FileMap& files, const std::string& path, Json& out, std::string& error) {
    auto it = files.find(path);
    if (it == files.end()) return true;  // missing is fine: out stays null
    std::string err;
    if (!Json::parse(text(it->second), out, err)) {
        error = path + ": " + err;
        return false;
    }
    return true;
}

void readRecipes(const Json& r, Addon& a) {
    const Json& list = r["recipes"];
    for (size_t i = 0; i < list.size(); ++i) {
        const Json& o = list[i];
        Recipe rc;
        rc.type = o["type"].str("shaped");
        const Json& p = o["pattern"];
        for (size_t k = 0; k < p.size(); ++k) rc.pattern.push_back(p[k].str(""));
        const Json& key = o["key"];
        for (const std::string& ch : key.keys()) rc.key[ch] = key[ch].str("");
        const Json& ing = o["ingredients"];
        for (size_t k = 0; k < ing.size(); ++k) rc.ingredients.push_back(ing[k].str(""));
        rc.result = o["result"].str("");
        rc.count = (int)o["count"].num(1);
        a.recipes.push_back(rc);
    }
    const Json& sm = r["smelting"];
    for (size_t i = 0; i < sm.size(); ++i) a.smelting.push_back({sm[i]["input"].str(""), sm[i]["output"].str("")});
}

}  // namespace

FileMap toFiles(const Addon& a) {
    FileMap f;
    f["manifest.json"] = bytes(manifestJson(a).dump() + "\n");
    f["content.json"] = bytes(contentJson(a).dump() + "\n");
    if (!a.recipes.empty() || !a.smelting.empty())
        f["recipes/" + (a.ns.empty() ? std::string("addon") : a.ns) + ".json"] = bytes(recipesJson(a).dump() + "\n");
    for (const Asset& as : a.assets)
        if (f.count(as.path) == 0) f[as.path] = as.data;
    return f;
}

bool fromFiles(const FileMap& files, Addon& a, std::string& error) {
    a = Addon{};
    Json man, con;
    if (!parseFile(files, "manifest.json", man, error) || !parseFile(files, "content.json", con, error)) return false;
    a.manifest.name = man["name"].str("");
    a.manifest.description = man["description"].str("");
    a.manifest.version = man["version"].str("1.0");
    a.manifest.author = man["author"].str("");
    a.ns = con["namespace"].str("");

    const Json& bl = con["blocks"];
    for (size_t i = 0; i < bl.size(); ++i) {
        const Json& o = bl[i];
        Block b;
        b.id = o["id"].str("");
        b.name = o["name"].str("");
        b.nameCs = o["name_cs"].str("");
        b.textures.all = o["texture"].str("");
        const Json& t = o["textures"];
        b.textures.top = t["top"].str("");
        b.textures.side = t["side"].str("");
        b.textures.bottom = t["bottom"].str("");
        b.hardness = (float)o["hardness"].num(1);
        b.tool = o["tool"].str("");
        b.transparent = o["transparent"].boolean(false);
        b.light = o["light"].boolean(false);
        b.drop = o["drop"].str("");
        b.model = o["model"].str("");
        a.blocks.push_back(b);
    }
    const Json& it = con["items"];
    for (size_t i = 0; i < it.size(); ++i) {
        const Json& o = it[i];
        Item x;
        x.id = o["id"].str("");
        x.name = o["name"].str("");
        x.nameCs = o["name_cs"].str("");
        x.texture = o["texture"].str("");
        x.food = (int)o["food"].num(0);
        x.stack = (int)o["stack"].num(64);
        a.items.push_back(x);
    }
    const Json& mb = con["mobs"];
    for (size_t i = 0; i < mb.size(); ++i) {
        const Json& o = mb[i];
        Mob m;
        m.id = o["id"].str("");
        m.name = o["name"].str("");
        m.nameCs = o["name_cs"].str("");
        m.base = o["base"].str("pig");
        m.texture = o["texture"].str("");
        m.face = o["face"].str("");
        m.model = o["model"].str("");
        m.health = (int)o["health"].num(10);
        m.spawn = (float)o["spawn"].num(0.1);
        const Json& d = o["drops"];
        for (size_t k = 0; k < d.size(); ++k) m.drops.push_back({d[k]["item"].str(""), (int)d[k]["count"].num(1)});
        a.mobs.push_back(m);
    }
    for (const auto& [path, data] : files) {
        if (path == "manifest.json" || path == "content.json") continue;
        if (path.rfind("recipes/", 0) == 0 && path.size() > 5 && path.compare(path.size() - 5, 5, ".json") == 0) {
            Json r;
            if (!parseFile(files, path, r, error)) return false;
            readRecipes(r, a);
            continue;
        }
        a.assets.push_back({path, data});
    }
    return true;
}

}  // namespace vcs
