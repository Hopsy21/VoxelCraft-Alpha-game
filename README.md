<div align="center">

# VC Addon Studio

**The modpack and add-on creator for VoxelCraft**
*by VoxelSoftworks*

</div>

---

VC Addon Studio makes **`.vcaddon`** files for VoxelCraft: new blocks, items, creatures and recipes,
with their textures, without writing JSON by hand. This branch (`app`) is a **new project**,
separate from the game on `master`.

> Status: **foundation**. The engine (core library), the command-line tool and the tests work.
> The Android app and its screens are planned (see `android/` and `ui/`).

## 📁 Folders

```text
core/                 the studio engine (C++17, no UI, no platform code)
  include/vcs/
    Addon.h           data model: manifest, blocks, items, mobs, recipes, smelting, assets
    Serialize.h       Addon <-> files (manifest.json, content.json, recipes/*.json, textures)
    Validate.h        checks an add-on the way the game reads it (errors and warnings)
    Zip.h             .vcaddon = zip (deflate via zlib)
    Png.h             PNG writer and size reader (textures)
    Project.h         project folders, loading .vcaddon files, building, the starter add-on
    Json.h            JSON parser and pretty printer with line/column errors
  src/                their code
cli/vcstudio.cpp      command-line tool: new, check, build, info
tests/                core tests (run_tests.sh)
templates/starter/    a ready example add-on (Ruby Bricks, Ruby Gem, one recipe)
ui/                   the studio screens (planned)
android/              the Android app (planned)
docs/FORMAT.md        the .vcaddon format and its rules
```

## 🔧 Build and test (PC)

Needs CMake 3.16+, a C++17 compiler and zlib.

```bash
./tests/run_tests.sh
# or
cmake -S . -B build && cmake --build build
./build/vcstudio_tests
```

## ⌨️ Command line

```bash
./build/vcstudio new my_addon ruby "Ruby"      # new project folder with a block, an item and a recipe
./build/vcstudio check my_addon                # problems, the way the game sees them
./build/vcstudio build my_addon ruby.vcaddon   # validate and pack
./build/vcstudio info ruby.vcaddon             # what is inside
```

Then in VoxelCraft: **Add-on Manager → + Import → ruby.vcaddon**.

## 🧭 Plan

1. **Foundation**: core engine, format, validation, `.vcaddon` packing, CLI, tests ✅
2. **Android app**: projects list, editors for blocks, items, mobs and recipes, build and share
3. **Pixel editor**: 16×16 painter for textures
4. **3D preview** of blocks and mobs
5. More content types: biomes, structures, sounds, GLB/OBJ models, portal links
6. English first, then Čeština, Español, Русский, Deutsch

## Rules

- What the studio makes must load in VoxelCraft and **never change old worlds**.
- Our own code and pictures only, nothing from Mojang.
- Changes come as **pull requests** into `app`.

---

<div align="center">© 2026 Hoppy_Hopsy21 and VoxelSoftworks</div>
