#include "vcs/Project.h"

#include <filesystem>
#include <fstream>

#include "vcs/Png.h"
#include "vcs/Zip.h"

namespace fs = std::filesystem;

namespace vcs {
namespace {

bool readFile(const fs::path& p, std::vector<uint8_t>& out) {
    std::ifstream f(p, std::ios::binary);
    if (!f) return false;
    out.assign(std::istreambuf_iterator<char>(f), {});
    return true;
}

bool writeFile(const fs::path& p, const std::vector<uint8_t>& data) {
    std::error_code ec;
    fs::create_directories(p.parent_path(), ec);
    std::ofstream f(p, std::ios::binary);
    if (!f) return false;
    f.write(reinterpret_cast<const char*>(data.data()), (std::streamsize)data.size());
    return (bool)f;
}

// A 16x16 picture with a small pattern, so a new add-on has real textures from the start.
std::vector<uint8_t> starterTexture(uint8_t r, uint8_t g, uint8_t b, bool gem) {
    Image img;
    img.resize(16, 16);
    for (int y = 0; y < 16; ++y)
        for (int x = 0; x < 16; ++x) {
            const int n = ((x * 7 + y * 13) ^ (x * y)) % 5;  // fixed noise
            float f = 0.82f + n * 0.06f;
            bool on = true;
            if (gem) {
                const int dx = x < 8 ? 7 - x : x - 8, dy = y < 8 ? 7 - y : y - 8;
                on = dx + dy <= 7;
                if (dx + dy <= 2) f = 1.25f;
            } else if (x == 0 || y == 0 || x == 15 || y == 15 || (y % 5 == 4) || ((x + (y / 5) * 4) % 8 == 0)) {
                f = 0.62f;  // brick lines
            }
            uint8_t* p = img.at(x, y);
            auto c = [&](uint8_t v) { return (uint8_t)std::min(255.0f, v * f); };
            p[0] = c(r), p[1] = c(g), p[2] = c(b), p[3] = on ? 255 : 0;
        }
    return encodePng(img);
}

}  // namespace

bool loadFolder(const std::string& dir, FileMap& out, std::string& error) {
    out.clear();
    std::error_code ec;
    if (!fs::is_directory(dir, ec)) return error = "not a folder: " + dir, false;
    for (auto it = fs::recursive_directory_iterator(dir, ec); it != fs::recursive_directory_iterator(); it.increment(ec)) {
        if (ec) return error = "cannot read " + dir, false;
        if (!it->is_regular_file()) continue;
        const std::string rel = fs::relative(it->path(), dir).generic_string();
        if (rel.empty() || rel[0] == '.') continue;  // .git, .DS_Store
        std::vector<uint8_t> data;
        if (!readFile(it->path(), data)) return error = "cannot read " + rel, false;
        out[rel] = std::move(data);
    }
    return true;
}

bool saveFolder(const std::string& dir, const FileMap& files, std::string& error) {
    for (const auto& [rel, data] : files)
        if (!writeFile(fs::path(dir) / rel, data)) return error = "cannot write " + rel, false;
    return true;
}

bool loadProject(const std::string& path, Addon& out, std::string& error) {
    FileMap files;
    std::error_code ec;
    if (fs::is_directory(path, ec)) {
        if (!loadFolder(path, files, error)) return false;
    } else {
        std::vector<uint8_t> zip;
        if (!readFile(path, zip)) return error = "cannot open " + path, false;
        if (!readZip(zip, files, error)) return false;
    }
    return fromFiles(files, out, error);
}

bool saveProject(const std::string& dir, const Addon& addon, std::string& error) {
    return saveFolder(dir, toFiles(addon), error);
}

bool buildVcaddon(const Addon& addon, const std::string& file, std::string& error) {
    if (!writeFile(file, writeZip(toFiles(addon)))) return error = "cannot write " + file, false;
    return true;
}

Addon starterAddon(const std::string& ns, const std::string& name) {
    Addon a;
    a.ns = ns;
    a.manifest.name = name;
    a.manifest.description = "Made with VC Addon Studio";
    Block b;
    b.id = ns + "_bricks";
    b.name = name + " Bricks";
    b.textures.all = ns + "_bricks.png";
    b.hardness = 2;
    b.tool = "pickaxe";
    a.blocks.push_back(b);
    Item it;
    it.id = ns + "_gem";
    it.name = name + " Gem";
    it.texture = ns + "_gem.png";
    a.items.push_back(it);
    Recipe r;
    r.pattern = {"GG", "GG"};
    r.key["G"] = a.full(it.id);
    r.result = a.full(b.id);
    a.recipes.push_back(r);
    a.putAsset("textures/mod/" + b.textures.all, starterTexture(170, 60, 70, false));
    a.putAsset("textures/mod/" + it.texture, starterTexture(230, 50, 80, true));
    return a;
}

}  // namespace vcs
