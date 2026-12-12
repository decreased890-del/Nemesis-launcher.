# Why capes weren't showing in game

There were three separate breaks, one in each half of the cape chain. All three are fixed.

## Rust edition (Starling engine)

`nemesis-cape.png` that the launcher drops beside `options.txt` was never the picture the
game draws. It is only a **marker** that two engine patches read:

- `status_client.rs` turns `show_cape` on when the file exists;
- `wardrobe.rs` overrides the profile's remembered cape choice with `Local("nemesis-cape")`.

But a cape is drawn from the texture atlas, and the local player's cape only reaches the atlas
through the engine's wardrobe: `wardrobe.rs::cape_image` resolves
`CapeChoice::Local(id)` to `<player dir>/game-wardrobe/images/<id>.png`. The launcher never wrote
that file, so `cape_image` failed and nothing was uploaded — hence "capes aren't showing".

Worse, the engine's own `Library::image` only accepts a 64-hex id or a `wardrobe-` name, so
`nemesis-cape` was rejected before the file was even looked at.

**Fix**

- `SkinApplier` now writes `<player dir>/game-wardrobe/images/nemesis-cape.png` (atomically, for
  every folder the engine may use as its player directory, profiles included).
- It names that cape as the choice of **every** profile in `nemesis-skins.json`. This matters
  because `CapeChoice::load` reads one exact key and has no fallback — the launcher does not know
  in advance which profile the engine will play as.
- Unequipping deletes the image and resets each choice to `{"account": null}`, so a choice can
  never point at a missing file (which makes the wardrobe preview show a warning).
- `apply_rust_patches.py` now has `cape_image` read the wardrobe image by name first, then the
  old marker file, then the library.

The existing `normalizeCapeForRust` scaling is what the engine requires: `read_cape` rejects
anything that is not 64×32 (or the legacy 22×17).

## Java edition (CustomSkinLoader)

The mod reads local textures from `CustomSkinLoader/LocalSkin/{skins,capes}/<name>.png`, through
its `LocalSkin` loadlist entry. The launcher wrote to `CustomSkinLoader/capes/` — a path no
configuration pointed at. It also wrote a `CustomSkinLoader.json` with

- an `"enable"` key the mod cannot deserialize, and
- a `"type": "Legacy"` entry whose paths did not exist.

CustomSkinLoader treats a config it cannot read as missing and replaces it, so the equipped cape
never reached the Java game (and any sources the player had configured were lost).

**Fix**

- The texture is written to `CustomSkinLoader/LocalSkin/capes/<name>.png`.
- The `LocalSkin` entry is merged using the mod's real schema
  (`loadlist` / `priority` / `checkPNG` / `model`), replacing the entry an older build wrote and
  preserving every other source the player has.
- A stale `CustomSkinLoader/capes/` copy is cleaned up, and cape loading is enabled explicitly
  (`enableCape`).

## Checking it on a device

`capeReport` (appended to the launcher's diagnostics, `MainMenuFragment`) now prints, per player
directory:

```
<dir>/nemesis-cape.png  - <bytes>, 64x32  wardrobe image ok  chosen in nemesis-skins.json
Java (CustomSkinLoader): config ok, N cape file(s)
```

If a cape still fails to appear, that line says which link of the chain is missing.

## Notes / limits

- No JVM or Rust toolchain was obtainable in the build sandbox (no `javac`, apt is locked,
  crates.io is unreachable), so the changes were validated by: full parse of the Java
  (`javalang`), a check that every called method exists with a matching signature in this repo,
  and a full run of `apply_rust_patches.py` against the pinned upstream commit
  (`7a34d592…`) — the same command CI runs — which succeeded with no missed replacements.
- Capes served by the libraries as stacked animated sheets are still reduced to their first
  frame for the Rust engine, which only understands a single 64×32 cape.
