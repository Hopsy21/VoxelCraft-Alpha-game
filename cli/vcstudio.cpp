// vcstudio: the command-line face of VC Addon Studio.
//   vcstudio new <folder> <namespace> [name]   start a new add-on project
//   vcstudio check <folder|file.vcaddon>        validate it the way the game reads it
//   vcstudio build <folder> <out.vcaddon>       validate and pack it
//   vcstudio info <folder|file.vcaddon>         list what is inside
#include <cstdio>
#include <string>

#include "vcs/Project.h"
#include "vcs/Validate.h"

using namespace vcs;

namespace {

int usage() {
    std::puts("VC Addon Studio for VoxelCraft\n"
              "  vcstudio new <folder> <namespace> [name]\n"
              "  vcstudio check <folder|file.vcaddon>\n"
              "  vcstudio build <folder> <out.vcaddon>\n"
              "  vcstudio info <folder|file.vcaddon>");
    return 2;
}

bool load(const std::string& path, Addon& a) {
    std::string err;
    if (!loadProject(path, a, err)) {
        std::fprintf(stderr, "error: %s\n", err.c_str());
        return false;
    }
    return true;
}

bool report(const Addon& a) {
    const auto issues = validate(a);
    for (const Issue& i : issues) std::printf("%s\n", format(i).c_str());
    if (issues.empty()) std::puts("ok: no problems found");
    return !hasErrors(issues);
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 3) return usage();
    const std::string cmd = argv[1], path = argv[2];
    std::string err;
    if (cmd == "new") {
        if (argc < 4) return usage();
        const std::string ns = argv[3], name = argc > 4 ? argv[4] : ns;
        if (!validId(ns)) return std::fprintf(stderr, "error: namespace must be a-z, 0-9 and _\n"), 1;
        if (!saveProject(path, starterAddon(ns, name), err)) return std::fprintf(stderr, "error: %s\n", err.c_str()), 1;
        std::printf("created %s (namespace %s)\n", path.c_str(), ns.c_str());
        return 0;
    }
    Addon a;
    if (!load(path, a)) return 1;
    if (cmd == "check") return report(a) ? 0 : 1;
    if (cmd == "build") {
        if (argc < 4) return usage();
        if (!report(a)) return std::fputs("build stopped: fix the errors first\n", stderr), 1;
        if (!buildVcaddon(a, argv[3], err)) return std::fprintf(stderr, "error: %s\n", err.c_str()), 1;
        std::printf("built %s\n", argv[3]);
        return 0;
    }
    if (cmd == "info") {
        std::printf("%s %s (namespace %s)\n", a.manifest.name.c_str(), a.manifest.version.c_str(), a.ns.c_str());
        std::printf("blocks %zu, items %zu, mobs %zu, recipes %zu, smelting %zu, files %zu\n", a.blocks.size(), a.items.size(),
                    a.mobs.size(), a.recipes.size(), a.smelting.size(), a.assets.size());
        for (const Block& b : a.blocks) std::printf("  block %s  %s\n", a.full(b.id).c_str(), b.name.c_str());
        for (const Item& i : a.items) std::printf("  item  %s  %s\n", a.full(i.id).c_str(), i.name.c_str());
        for (const Mob& m : a.mobs) std::printf("  mob   %s  %s (%s)\n", a.full(m.id).c_str(), m.name.c_str(), m.base.c_str());
        return 0;
    }
    return usage();
}
