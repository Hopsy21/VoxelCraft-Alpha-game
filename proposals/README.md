# VoxelCraft – pre-proposals (testing branch)

Ideas for the game, shown as pictures first. **Nothing here is in the game yet.**
Old worlds must never change: every proposal keeps old portals, blocks and saves working.

## 1. Main menu logo – `logo/`

The winner: **No. 6 “Dark deepstone”** – blocky stone letters with grass on top and a 3D depth.

| File | What |
|---|---|
| `logo.png` | logo, transparent background |
| `logo_2x.png` | the same, twice as big (sharp pixels) |
| `logo_glow.gif` | a band of light sweeps across the logo, then a short pause |
| `menu_preview.png` | how it looks in the main menu |
| `other_stone_grass_variants.png` | the other 9 stone-and-grass variants |

In the game the light would be drawn live (not 36 pictures).

## 2. Block cracking while mining – `mining/`

Today a block only gets darker while you mine it. Proposal: **10 crack stages**, from a tiny crack
in the middle to a block full of cracks.

| Style | Look |
|---|---|
| `style_A/` | thin dark cracks + slight darkening |
| `style_B/` | cracks with a light edge (look deep) |
| `style_C/` | like B, and small chips fall out in the last stages |

Each folder has `destroy_0.png` … `destroy_9.png` (16×16, transparent). Preview: `destroy_proposal_en.png`.

## 3. Portals and travel between dimensions – `portals/`

The old portals copy the Nether (rectangle + flint and steel) and the End (12 heads in a ring).
New ideas, all with **their own colours** and **the loading screen kept** (no lag when you arrive):

| File | What |
|---|---|
| `gates_proposal_en.png` | “Gates”: one arch shape for every portal, lit by a **core** in the keystone |
| `travel_table_en.png` | which gate leads from which dimension to which (+ Crossroads, + falling from a Celestial island) |
| `cornerstone_6.png` | 6 prototypes of the Cornerstone portal (Great Fortress Gate, Temple, Diamond, Obelisks, Hexagon, Golem Guard) |
| `celestial_6.png` | 6 prototypes of the Celestial portal (Sky Ring, Light Beam, Cloud Door, Star, Feather Arch, Crescent Moon) |
| `crimson_void_portal.png` | **Crimson Void portal stays as it is**, but only **one size**: 9 × 11 frame, 7 × 9 inside, like in the fortress |
| `portal_proposals_big.png` | first draft: 2 + 2 portals, new portal colours, themed loading screens |

## 4. Textures – how they work

The game **draws its textures with code** when it starts; they are not pictures inside the APK.
To change them without code, make a texture pack:

```
MyPack/
├── manifest.json        {"name": "My Pack", "description": "...", "version": "1.0"}
└── textures/
    ├── blocks/          16×16 PNG (same names as the exported ones)
    └── items/
```

Zip it and turn it on in **Settings → Global resources** or **Add-on Manager → + Import**.
Missing pictures keep the generated look. All textures as PNG: `tests/tools/export_textures.cpp`.

## How to give feedback

Write which variant you like (for example “logo 6, cracks B, Cornerstone 1, Celestial 1”),
or open a pull request with your own drawings in this folder.

– VoxelSoftworks
