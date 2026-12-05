# ui/ – the studio screens (planned)

Platform-free screen logic, drawn by the Android app (and later a desktop preview):

| Screen | What it does |
|---|---|
| **Projects** | list of add-on projects, New, Import `.vcaddon`, Duplicate, Delete |
| **Overview** | name, namespace, version, author, description; live problem list from `validate()` |
| **Blocks** | list + editor: name, textures (all / top-side-bottom), hardness, tool, light, transparent, drop |
| **Items** | list + editor: name, texture, food, stack |
| **Mobs** | list + editor: base body, texture, face, health, spawn, drops |
| **Recipes** | 3×3 crafting grid editor (shaped / shapeless), smelting list |
| **Pixel editor** | 16×16 painter: brush, fill, picker, mirror, 32-colour palette, undo |
| **3D preview** | the block or mob turning in 3D with its textures |
| **Build** | validate → pack → share the `.vcaddon` (to VoxelCraft or other apps) |

Every screen edits a `vcs::Addon` in memory; nothing here touches files directly.
