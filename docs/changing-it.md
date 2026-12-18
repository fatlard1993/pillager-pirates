# Changing it

Everything about where ships go and what is on them is datapack data under `data/pillager-pirates-justfatlard/`, and can be overridden by a datapack of your own:

- `worldgen/structure_set/pirate_ships.json`: how often ships appear, and the mix of kinds.
- `tags/worldgen/biome/has_structure/pirate_ship.json`: which biomes are searched. The water check still has the final say.
- `loot_table/chests/`: the four chests.
- `worldgen/structure/<ship>.json`: the `spawn_overrides` there is what keeps ships empty once cleared. Put `minecraft:pillager` in its `spawns` list and a ship keeps itself manned the way an outpost does, at the cost of the odd pillager appearing on top of a sail and dropping into the sea.
