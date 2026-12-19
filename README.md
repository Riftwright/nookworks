# Nookworks

A vanilla-style decoration and tech mod for Minecraft Java Edition on NeoForge: Thin Rope and Thin Chain with café
lights, posters from a Printing Press, furniture and a kitchen, Storage Barrels, Forge Energy machines, tree felling and
vein mining, and more.

- Download: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/nookworks)
- Player guide (English, 日本語, 简体中文, 繁體中文, 한국어, Español, Русский, Português): <https://riftwright.github.io/nookworks-guide/>
- Changes: [CHANGELOG.md](CHANGELOG.md)

This repository is the mod's source, updated at each release. Nookworks is a personal project:
bug reports are welcome (Issues, or the comments on CurseForge), but pull requests are not accepted.

## For modpack makers

Nookworks is MIT-licensed, so you can include it in any modpack. Everything below is done with config files and data
packs that ship with your pack. No scripting mod is needed.

### Switching parts off

`config/nookworks-startup.toml` has a `[features]` section with one switch for each of the mod's 58 parts:

```toml
[features]
kitchen = false
laser = false
keepItems = ["nookworks:brass_ingot"]
```

When a part is off, its advancements are removed and players cannot get its items in any world:
- no recipe makes them;
- they are hidden from the creative tabs and JEI;
- the Sifter, the machines and the Wandering Trader no longer give them.

Anything that can no longer be made without the part is switched off with it. For example, with `electrolytic_cell`
off there is no caustic soda, so the paper, posters and soap made from it are switched off too. Blocks already placed
in a world stay and keep working.

- If another mod in your pack makes a switched-off item its own way, list it in `keepItems`. It then stays available,
  along with everything made from it, even when its part is off.
- When players create a world, they can switch off more parts with the "Nookworks: This World's Settings" button on the
  Create World screen. Set `worldMenu = false` to take that choice away: every world then has exactly the parts in
  `[features]`, and players cannot lock a world's settings.
- Changes take effect after a restart. On a server, players use whichever parts the server has switched on,
  whatever their own config says.

The parts: `kitchen`, `storage`, `sorting`, `warps`, `elevator`, `magnets`, `hammers`, `building_wand`,
`spawner_control`, `mob_bottle`, `laser`, `liquid_experience`, `printing`, `carpet_underlay`, `dark_matter`,
`lode_pearl`, `daemon_door`, `if_world`, `barter_terminal`, `trading_counter`, `recycling`, `generators`,
`electric_furnace`, `planter`, `water_pump`, `motor`, `electrolytic_cell`, `stone_maker`, `velarium`, `machine_chassis`,
`sifter`, `crusher`, `retort`, `stirring_tank`, `distiller`, `oil_press`, `piping`, `redstone`, `dowsing_rod`, `wrench`,
`fireproofing`, `wool_shears`, `furniture`, `cloth`, `lights`, `ropes`, `tableware`, `garden`, `trinkets`, `dawnwood`,
`squint`, `inventory_tweaks`, `dispenser_liquids`, `raw_foods`, `village_map`, `extra_recipes`, `placed_items`,
`painting_frames`.
[`features.json`](src/main/resources/nookworks/features.json)
lists the items in each part. With `generators` off, the machines can still run on Forge Energy from other mods.

With every part off, and tree felling, vein mining and the other on/off settings too, a world plays as vanilla does.

### Settings for each world

In single player, each world keeps its own copy of `config/nookworks-server.toml`, in `<world>/syncedconfig/`. A new
world starts from the file in your pack's `config` folder, with what the player changed on the Create World screen. A
dedicated server keeps one set of settings, in its own `config` folder.

### When another mod does the same job

Tree felling, vein mining, the hammers' 3x3 mining, the held Magnet's pull and the Building Wand turn themselves off
when a mod with the same feature is loaded (FTB Ultimine, FallingTree, Building Gadgets and others). Each feature that
turns off says so in the log. Only that behavior stops: the tools stay as items, and the rest of the mod is
unchanged.

In `config/nookworks-server.toml`, the `[timber]`, `[veinMining]`, `[hammer]`, `[magnet]` and `[buildingWand]`
sections each have a `conflictingMods` list where you can add mod IDs. Set `standDownIfConflicting = false` in a
section to keep that feature on.

### Recipes and machines

- Crafting recipes are ordinary JSON files in `data/nookworks/recipe/`. A data pack replaces one by using the same id.
- Machine processing (crushing, pressing, milling, distilling, retorting, electrolysis, recycling and more) is defined
  by item data maps in `data/nookworks/data_maps/item/`. A data pack file at the same path adds entries, overrides
  ours for the same item, and removes the entries listed under `"remove"`. Inputs and results can be `#tags`:

  ```json
  {
    "values": {
      "minecraft:basalt": { "result": "minecraft:gravel", "count": 2 },
      "#c:ores/tin": { "result": "#c:raw_materials/tin", "count": 2 }
    },
    "remove": ["minecraft:gravel"]
  }
  ```

- The Sifter's output for each block uses a loot table at `data/nookworks/loot_table/sifting/<namespace>/<block>.json`
  (`sifting_fine/` when a Brass Mesh is used).
- The Wandering Trader's extra trades are in `data/nookworks/villager_trade/`.

### Shared materials

Where other mods add the same material, recipes use its common tag instead of our item: brass (`#c:ingots/brass`),
zinc (`#c:ingots/zinc`), salt (`#c:dusts/salt`), eggs (`#c:eggs`), copper, glass, string and dyes. Our own zinc, brass,
salt and rice are in the matching `c:` tags, so a unification mod can merge them with other mods' versions. Our dishes
are in `c:foods`.

Nookworks adds nothing to world generation (no ores, plants or structures). New materials come from sifting, machines
and trades.

## Building

Requires a Java 25 JDK.

```
./gradlew build                # the jar in build/libs
./gradlew runGameTestServer    # the in-game test suite (fails on any failure)
./gradlew runClient            # a development client
```

On Windows, `tools/gradle.ps1 <task>` (or `tools/gradle.sh` from Git Bash or WSL) finds a Java 25 JDK for you.

The textures, sounds and much of the generated data are made by the scripts under `tools/` (Python 3,
`pip install -r tools/requirements.txt`): `tools/textures/`, `tools/sounds/`, `tools/gen_*.py`.

## How it is made

Nookworks is made with AI (Claude, by Anthropic) under the author's direction: the author decides what goes in, plays
it and judges it; the AI writes the code and most of the textures, drawn by the scripts kept here. The poster pictures
are AI-made too.

## License

MIT - see [LICENSE](LICENSE). All of the mod's textures are its own; no vanilla images are included. The mod's own
sounds are generated by a script (`tools/sounds/gen_sounds.py`), except for one taken from Kenney's Impact Sounds pack
(kenney.nl, CC0): see `tools/sounds/make_sounds.py`.

---

自作のマイクラMod「Nookworks」のソースコードです（リリースごとに公開しています）。個人で作っているModなので、
不具合の報告は歓迎しますが（Issue か CurseForge のコメントへ）、プルリクエストは受け付けていません。
