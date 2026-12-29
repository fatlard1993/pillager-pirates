# Pillager Pirates

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/pillager-pirates"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Pillagers have taken to the sea.

Out on open water there are ships now: whole, afloat, and crewed. They are built the way the vanilla shipwrecks are, two woods, flared hulls, log masts and yard arms, trapdoor hatches, a raised stern with a cabin in it, but these never sank. Their decks are manned, their holds are dry, and their chests are full of what the crew took from someone else.

![A brigantine and a longship afloat: square rig, crow's nest, banners down the sides, crew on deck](screenshots/brigantine.jpg)
![The longship close to, oars out and its striped sail up, with the brigantine behind](screenshots/fleet.jpg)

## What to know

- **Four ships**: the sloop, the longship, the brigantine and the galleon, each drawn from its own seed, so no two are quite alike.
- **Out at sea**, rarer than shipwrecks, roughly one to every 450 blocks of open ocean. They show up on the horizon, and the lanterns on their rails light them after dark.
- **Every ship has a boarding ladder up each side** amidships, with a gate in the rail at the top. The crew cannot open gates, so they stay aboard.
- **Nobody despawns, and no more come aboard afterwards.** A cleared ship stays cleared.
- **A captain** counts as a raid captain: killing one drops an ominous bottle.
- **With [Big Boats](https://github.com/fatlard1993/big-boats)**, clear the crew, throw a christening bottle at her, and she is yours to sail.
- **With [Block Cannon](https://github.com/fatlard1993/block-cannon)**, her crew fires on you as you come near, and now and then a sloop comes in to attack a village by the water or a villager tradeship.

## Learn more

- [The four ships](docs/ships.md): each ship's size, rig, decks and crew, how no two are alike, and the miniatures [Minicraft](https://github.com/fatlard1993/minicraft) keeps of them.
- [Finding, boarding and sailing one home](docs/finding-and-boarding.md): where ships go, the ladders and hatches aboard, and the helm each carries for Big Boats.
- [The crew and their plunder](docs/crew-and-plunder.md): the captain and the evoker, the pirate clothes Pandorical draws, and what each chest holds.
- [Guns and attacks](docs/guns-and-attacks.md): what Block Cannon adds, how an attack goes, who is never killed, and the two game rules that switch them off.
- [Changing it](docs/changing-it.md): for server owners, the datapack files for where ships go and what is on them.

## For server owners

### Installing

Server-side, with [Fabric API](https://modrinth.com/mod/fabric-api). The ships are built entirely from vanilla blocks and mobs, so on a server without Pandorical players connect with an unmodified client and see everything. Pandorical is optional: with it on the server the crew wear pirate clothes, and every Java player needs it on their own game to join. Singleplayer works too. It targets the Minecraft, Fabric Loader and Fabric API versions declared in this mod's `gradle.properties`.

### Finding one

To go straight to one:

```
/locate structure #pillager-pirates-justfatlard:pirate_ship
```

or name a particular kind, e.g. `pillager-pirates-justfatlard:galleon`.

### Development

Building, the tests and how a ship is drawn are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
