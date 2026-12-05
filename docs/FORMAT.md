# The .vcaddon format

A `.vcaddon` is a plain **zip** with this layout (the same as a studio project folder):

```
manifest.json            {"name", "description", "version", "author"}
content.json             namespace + blocks, items, mobs
recipes/<namespace>.json recipes and smelting
textures/mod/*.png       16×16 pictures (32×32 and 64×64 work too)
models/*.glb | *.obj     optional 3D models
```

## content.json

```json
{
  "namespace": "ruby",
  "blocks": [
    {"id": "ruby_bricks", "name": "Ruby Bricks", "texture": "ruby_bricks.png",
     "hardness": 2, "tool": "pickaxe", "transparent": false, "light": false, "drop": "ruby:ruby_gem"},
    {"id": "ruby_log", "name": "Ruby Log",
     "textures": {"top": "ruby_log_top.png", "side": "ruby_log.png", "bottom": "ruby_log_top.png"}}
  ],
  "items": [
    {"id": "ruby_gem", "name": "Ruby Gem", "texture": "ruby_gem.png", "food": 0, "stack": 64}
  ],
  "mobs": [
    {"id": "ruby_pig", "name": "Ruby Pig", "base": "pig", "texture": "ruby_pig.png",
     "health": 12, "spawn": 0.2, "drops": [{"item": "ruby:ruby_gem", "count": 1}]}
  ]
}
```

| Field | Rule (checked by `vcstudio check`) |
|---|---|
| `namespace`, `id` | 1–48 characters: `a-z`, `0-9`, `_`; blocks and items share one id space |
| `texture` | a `.png` that exists in `textures/mod/` |
| `hardness` | 0–50 |
| `tool` | `pickaxe`, `axe`, `shovel` or empty |
| `stack` | 1–64 |
| `food` | 0–20 |
| `base` (mobs) | `pig`, `sheep`, `cow`, `chicken`, `spider`, `zombie`, `slime`, `villager` |
| `health` | 1–1000 |
| `spawn` | 0–1 |

Our own blocks and items are written as `namespace:id` (for example `ruby:ruby_gem`) in recipes and drops.
Plain keys (`stone`, `stick`) are the game's own blocks and items.

## recipes/<namespace>.json

```json
{
  "recipes": [
    {"type": "shaped", "pattern": ["GG", "GG"], "key": {"G": "ruby:ruby_gem"}, "result": "ruby:ruby_bricks"},
    {"type": "shapeless", "ingredients": ["ruby:ruby_gem", "stick"], "result": "ruby:ruby_wand", "count": 1}
  ],
  "smelting": [{"input": "ruby:ruby_ore", "output": "ruby:ruby_gem"}]
}
```

## Old worlds

The game gives every new block and item a number from 2000 up and remembers it in `mod_ids.txt`,
so worlds never lose their blocks when an add-on is switched off and on again.
