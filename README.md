<div align="center">

<img src="docs/img/icon.png" width="160" alt="VoxelCraft">

# VoxelCraft

**A block-building game for Android with its own C++ engine**
*by Hoppy_Hopsy21 · VoxelSoftworks*

![Version](https://img.shields.io/badge/version-4.0.0-2ea44f?style=for-the-badge)
![Preview](https://img.shields.io/badge/preview-3.1.0-orange?style=for-the-badge)
![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![C++](https://img.shields.io/badge/C%2B%2B-17-00599C?style=for-the-badge&logo=cplusplus&logoColor=white)
![OpenGL ES](https://img.shields.io/badge/OpenGL%20ES-3.0-5586A4?style=for-the-badge&logo=opengl&logoColor=white)

[⬇️ Download 4.0.0](release/VoxelCraft-4.0.0.apk) · [📦 All versions](release/) · [❓ FAQ](docs/FAQ.md) · [🎬 Trailer 3.0.0](trailers/t14_3.0.0.mp4) · [📜 History (Czech)](docs/HISTORIE.md) · [🇨🇿 Česky](docs/README_cs.md)

</div>

---

## 🎮 What is VoxelCraft?

An endless world of blocks: build, mine, explore **four dimensions**, survive the night and fight the bosses.
Everything is our own: the engine, the textures (drawn by the game's code), the models and the music.
**No textures, sounds, music or code from Mojang.** VoxelCraft is an independent game, not connected with Mojang or Microsoft.

- 🌍 Endless worlds, 192 blocks tall, 8 biomes, villages, metro lines and 22 structures
- 🔥 Four dimensions: Overworld, Cornerstone, Crimson Void and Celestial Reach
- 👹 Bosses: the Crimson Man and the Sky Guardian
- ⛏️ Survival, Creative and Retro (the old world generation)
- 🚇 Trains and a speaking metro
- 🎃 Seasons and holidays that follow the real calendar
- 📶 LAN multiplayer with room codes and chat
- 🧩 Mods and add-ons: JSON, GLB models and a built-in creator with 3D preview
- 🌐 English, Čeština, Español, Русский, Deutsch

## 📥 Editions

| Edition | Version | For |
|---|---|---|
| **Normal** | 4.0.0 | everyone, stable |
| **Preview** | 3.1.0 build 11 | new things first (Voxel font, tester mode, spooky days, fireworks, sprint) |

Updates never change your old worlds: new content appears only in newly generated land.

## 🆕 Latest

**4.0.0**
- Multiplayer in the normal edition: LAN host/join and relay rooms with codes, chat (both players on the same version)
- Large chests side by side stay separate pairs; the large chest reads as one block
- Cornerstone is the fiery dimension's name

**3.1.0 Preview (build 11)**
- New **Voxel** font: bold pixel letters with lowercase
- **Tester mode**: test checklist, “Works / Broken” buttons and bug reports with coordinates
- Spooky days (31 Oct – 2 Nov), fireworks, sprint, the powerstone apple, a clear death screen

**3.0.2**
- `READ_ME_GAME_CONTENTS` inside the APK in five languages: every block, recipe and creature

**3.0.0**
- Iron became **steel** (iron + coal in the furnace), steel doors and rusty steel
- The Cornerstone became wholly its own, VoxelSoftworks HQ

## 📱 Performance

The game checks the graphics chip and memory on the first start and picks a level
(**Settings → Graphics → Device power**):

| Level | What it does | Tested on |
|---|---|---|
| **Full** | everything on | strong phones |
| **Smoother+** | view up to 5 chunks, no swaying leaves, shaders while the phone keeps up | Redmi Note 13 5G, Galaxy A14 |
| **Weak** | 30 FPS, view up to 4 chunks, no shaders | Teclast P30T tablet |

The **battery saver** turns on at 35 % or less when not charging.

## 🌿 Branches

| Branch | What |
|---|---|
| `master` | the game: what gets released |
| `app` | the VC add-on maker app (studio for mods), work in progress |
| `testing` | proposals for the game, shown as pictures first |
| `imgmine/updates-1-5` | IMGMINE's test updates (test builds) |
| `ismail/test-updates-1-5` | the same updates, first branch |

Contributions come as **pull requests** into `master`.

## 🔧 Build

```bash
./gradlew assembleNormalRelease assemblePreviewRelease
./tests/run_tests.sh             # engine, menu and game logic tests on a PC (no phone)
SNAPSHOTS=1 ./tests/run_tests.sh # also saves pictures of every screen to build/snapshots/
```
Needs: JDK 17+, Android SDK 36, NDK 27.2, CMake 3.22.

## 📁 Structure

```text
app/src/main/cpp/
  main.cpp             Android entry: EGL, loop, touches
  engine/World.*       chunks and world generation
  engine/Mesher.*      chunk to triangles (hidden faces skipped)
  engine/Renderer.*    OpenGL ES 3: shaders, fog, UI, texture atlas
  engine/Player.*      physics, collisions, raycast
  engine/Portal.*      lighting, collapsing and finding portals
  engine/Game.*        menus and screens
  engine/Session.*     playing one world: modes, health, hunger, mining, HUD
  engine/Ui.*, Font.*  GUI and the pixel fonts
  engine/Save.*        saving worlds and settings
  engine/Items.*       items, inventory, tools, block hardness and drops
  engine/Crafting.*    recipes, smelting and the furnace (from JSON)
  engine/FallbackAtlas.* every texture, drawn by code
  engine/Packs.*       packs and add-ons
  engine/Lang.*        languages and the translation table (LangTable.inc)
tests/                 engine tests for a PC
docs/                  FAQ, history, website
```

## 👥 Team

- **Hoppy_Hopsy21**: creator and lead developer
- **IMGMINE**: tester and developer

---

<div align="center">

© 2026 Hoppy_Hopsy21 and VoxelSoftworks · VoxelCraft is not connected with Mojang or Microsoft.

</div>
