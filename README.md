# VoxelCraft – `imgmine/updates-1-5`

**IMGMINE's working branch** (tester and developer at VoxelSoftworks). Not released: the official game is on `master`.

## What's here

### Gameplay and UI
- Font style (bold / italic / thin) and 6 menu colour presets
- Drag and drop between slots, hold to pick a quantity, creative drag, drag out to drop into the world
- Touch controls layout editor with sizes (slider + pinch), saved and resettable
- Smarter creative search

### Immersive portals (test, off by default)
- **Live portal view**: the far world is drawn inside the portal, at any distance and angle, with far mobs
- **Seamless crossing** when the far side is ready, otherwise the normal loading screen
- Exploration chunks are generated on a **worker thread**, not the frame thread
- One portal switch in the settings

### Mod engine
- Data-driven portal links, additive pack ores
- Wavefront **.obj** models for pack blocks and mobs
- Pack template in `packs/template/` with docs

## Test builds

- `.github/workflows/test-build.yml` builds the normal edition on every push to this branch.
- APKs go to `imgmine-builds/`, with app id suffix **`.imgmine`**, so they install **next to** the real game with their own worlds.
- Signed with the **throwaway test key** in `test-keys/` (public password, test only). Official releases are never signed with it.

## Rules for this branch

1. Old worlds must never change.
2. Travel between dimensions must stay smooth: **seamless only when the far side is ready, loading screen when it isn't**. Weak devices and battery saver always use the loading screen.
3. Nothing outside the game goes to `master` (test keys, workflows, test APKs).
4. Changes go to `master` only through a **pull request**.

## Known things to fix

- The Settings menu overflows on small screens.
- Host tests: empty Renderer stubs for the portal view functions in `tests/renderer_stub.cpp`.

– VoxelSoftworks
