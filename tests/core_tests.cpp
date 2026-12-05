// Tests of the studio core. Build and run: see README.md (cmake) or tests/run_tests.sh.
#include <cstdio>
#include <cstdlib>
#include <string>

#include "vcs/Json.h"
#include "vcs/Png.h"
#include "vcs/Project.h"
#include "vcs/Validate.h"
#include "vcs/Zip.h"

using namespace vcs;

static int failures = 0;
#define CHECK(c)                                                          \
    do {                                                                  \
        if (!(c)) std::printf("FAIL %s:%d  %s\n", __FILE__, __LINE__, #c), ++failures; \
    } while (0)

static bool hasIssue(const std::vector<Issue>& v, const std::string& part) {
    for (const Issue& i : v)
        if (format(i).find(part) != std::string::npos) return true;
    return false;
}

static void testStarterIsValid() {
    Addon a = starterAddon("ruby", "Ruby");
    const auto issues = validate(a);
    for (const Issue& i : issues) std::printf("  %s\n", format(i).c_str());
    CHECK(!hasErrors(issues));
    CHECK(a.blocks.size() == 1 && a.items.size() == 1 && a.recipes.size() == 1);
    CHECK(a.ownsKey("ruby:ruby_gem"));
    CHECK(!a.ownsKey("ruby:nothing"));
    int w = 0, h = 0;
    CHECK(pngSize(a.asset("textures/mod/ruby_gem.png")->data, w, h) && w == 16 && h == 16);
}

static void testRoundTrip() {
    Addon a = starterAddon("ruby", "Ruby");
    Mob m;
    m.id = "ruby_pig";
    m.name = "Ruby Pig";
    m.texture = "ruby_gem.png";
    m.health = 12;
    m.drops.push_back({"ruby:ruby_gem", 2});
    a.mobs.push_back(m);
    a.smelting.push_back({"ruby:ruby_gem", "ruby:ruby_bricks"});
    Block per;
    per.id = "ruby_log";
    per.textures.top = per.textures.bottom = "ruby_gem.png";
    per.textures.side = "ruby_bricks.png";
    a.blocks.push_back(per);

    Addon b;
    std::string err;
    CHECK(fromFiles(toFiles(a), b, err));
    CHECK(err.empty());
    CHECK(b.ns == "ruby" && b.manifest.name == "Ruby");
    CHECK(b.blocks.size() == 2 && b.blocks[0].tool == "pickaxe" && b.blocks[0].hardness == 2);
    CHECK(b.blocks[1].textures.perFace() && b.blocks[1].textures.side == "ruby_bricks.png");
    CHECK(b.mobs.size() == 1 && b.mobs[0].health == 12 && b.mobs[0].drops[0].count == 2);
    CHECK(b.recipes.size() == 1 && b.recipes[0].pattern.size() == 2 && b.recipes[0].key["G"] == "ruby:ruby_gem");
    CHECK(b.smelting.size() == 1);
    CHECK(b.asset("textures/mod/ruby_bricks.png") != nullptr);
    CHECK(toFiles(a) == toFiles(b));  // stable output
}

static void testZip() {
    Addon a = starterAddon("moon", "Moon");
    const FileMap files = toFiles(a);
    FileMap back;
    std::string err;
    CHECK(readZip(writeZip(files), back, err));
    CHECK(back == files);
    CHECK(!readZip(std::vector<uint8_t>(10, 0), back, err));
}

static void testValidation() {
    Addon a = starterAddon("ruby", "Ruby");
    a.ns = "Ruby!";
    a.blocks[0].tool = "spoon";
    a.blocks[0].textures.all = "missing.png";
    a.items[0].stack = 99;
    a.recipes[0].pattern = {"GX"};
    a.recipes[0].result = "ruby:nothing";
    Item dup;
    dup.id = a.blocks[0].id;
    dup.texture = "x.png";
    a.items.push_back(dup);
    const auto v = validate(a);
    CHECK(hasErrors(v));
    CHECK(hasIssue(v, "namespace"));
    CHECK(hasIssue(v, "tool must be"));
    CHECK(hasIssue(v, "textures/mod/missing.png is missing"));
    CHECK(hasIssue(v, "stack must be"));
    CHECK(hasIssue(v, "'X'"));
    CHECK(hasIssue(v, "used twice"));
}

static void testBrokenJson() {
    FileMap f;
    const std::string bad = "{\"namespace\": \"x\",, }";
    f["content.json"] = std::vector<uint8_t>(bad.begin(), bad.end());
    Addon a;
    std::string err;
    CHECK(!fromFiles(f, a, err));
    CHECK(err.find("content.json: line 1") == 0);
}

int main() {
    testStarterIsValid();
    testRoundTrip();
    testZip();
    testValidation();
    testBrokenJson();
    if (failures) return std::printf("%d check(s) failed\n", failures), 1;
    std::puts("all studio tests passed");
    return 0;
}
