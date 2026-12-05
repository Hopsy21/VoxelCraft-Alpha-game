# VoxelCraft – `ismail/test-updates-1-5`

**The first test branch of IMGMINE's updates.** Not released: the official game is on `master`.
Newer work continues on [`imgmine/updates-1-5`](../../tree/imgmine/updates-1-5).

## Updates in this branch

| # | Update | State |
|---|---|---|
| 1 | Font style (bold / italic / thin) over the existing fonts | test |
| 2 | Menu colour presets (6 tints) | test |
| 3 | Drag and drop items between slots | test |
| 4 | Touch controls layout editor (move buttons, hotbar, map) | test |
| 5 | Smooth portals: no loading screen when the far side is ready (waits up to 3 s), otherwise the old loading screen | **off by default** |
| 6 | Control sizes in the layout editor (slider + pinch), saved, reset | test |
| + | Hold-to-pick quantity, creative drag, drag out drops to the world | test |
| + | Live portal view: the far world rendered inside the portal | **off by default** |

Translations of the new settings: English, Spanish, Russian, German.

## Test builds

- Built by `.github/workflows/test-build.yml` on every push to this branch, APKs in `test-builds/`.
- Signed with the **throwaway test key** (`test-keys/`), never the release key.

## Known things to fix

- The Settings menu overflows on small screens (new rows, no scrolling).
- Host tests need empty versions of the new Renderer functions in `tests/renderer_stub.cpp`.

## Rules

- Old worlds must never change.
- Keep the loading screen as a fallback, so travel between dimensions stays smooth.
- Changes go to `master` only through a **pull request**.

– VoxelSoftworks
