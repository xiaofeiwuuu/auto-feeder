# Lazy Farm · 懒人农场

> Formerly "Auto Feeder". The mod id is still `autofeeder`: blocks in old worlds, the config file and the `/autofeeder` command are unaffected.

Animal-farming automation for **Minecraft Forge 1.20.1**: a **feed trough** that makes animals breed on their own, and a **shearer, milker, egg collector and fisher** that collect wool, milk, eggs and fish for you. Everything has a population cap and an interval setting, so it will not grind a server to a halt.

> 中文：[README.md](README.md)　|　License: [MIT](LICENSE)　|　Changelog: [CHANGELOG.md](CHANGELOG.md)

> ⚠️ **This is an early version (0.1.0).** Please report problems in [Issues](https://github.com/xiaofeiwuuu/auto-feeder/issues).

## Installation

1. Install **Minecraft 1.20.1** and **Forge 47.x**.
2. Put `lazy-farm-forge-1.20.1-<version>.jar` into `mods/` (**delete any older version first, including `auto-feeder-forge-*.jar` from before the rename**).
3. **Install the same version on the server and on every client.** The mod adds blocks, so a player without it cannot join a server that has it.
4. No other mod is required.

## What it adds

| Block | Size | What it does |
|---|---|---|
| **Feed Trough** | 1×1 | Put food in: animals nearby go into love mode and breed. Also feeds babies so they grow faster, and collects the XP that breeding drops |
| **Long Feed Trough** | 1×2 | The same with twice the storage (18 slots) |
| **Shearing Machine** | 1×2, 2 high | Load shears: shears the sheep, mooshrooms and other shearable animals in range |
| **Milking Machine** | 1×2, 2 high | Load empty buckets: milks the adult cows, mooshrooms and goats in range |
| **Egg Collector** | 1×2, 2 high | Picks up the eggs chickens lay in range; needs no input |
| **Automatic Door** | 1×2 | Opens by itself when a player comes near and closes when they have gone; still works by hand and by redstone |
| **Automatic Fence Gate** | 1×1 | The same, as a fence gate |
| **Tall Sliding Glass Door** | 4 wide × 3 high | The same door, 3 blocks high (2.85 blocks of clearance under the header) |
| **Sliding Glass Door** | 4 wide × 2 high | The two middle blocks hold two glass leaves that **slide into the outermost blocks when it opens**; opens when a player is near, closes when they are gone |
| **Claw Machine** | 4×4×4 | Animals are kept in a glass cabinet and a claw catches them. **Play mode**: you steer it and it can miss. **Factory mode**: it runs by itself, never misses, and delivers the animals to the exit, onto your conveyor line |
| **Roller Shutter Door** | 3 wide × 3 high | The curtain hangs from a roll housing at the top; it rolls up one block at a time when a player comes near, and comes down when they are gone |
| **Potion of Silence** | item | Makes creatures stop making any sound (ambient, hurt, steps); use it on one creature, or drink it to silence everything around you |
| **Trash Can** | 1×1 | Right-click opens a window showing your inventory: **click an item to destroy it**; one slot takes back what was destroyed last; hoppers can feed it |
| **Auto Fisher** | 2×2, 3 high | Load a fishing rod and put it beside water: it fishes by itself; the rod and line reach out over the water in front; beside it there is a **stool and a parasol you can sit on** |

### Recipes

| Block | Recipe |
|---|---|
| Feed Trough | 7 stone + 1 barrel (`S S / SBS / SSS`) |
| Long Feed Trough | 2 Feed Troughs (shapeless) |
| Shearer / Milker | 2 iron ingots + 5 stone + 1 barrel + in the top middle: **shears / bucket** (`NIN / SBS / SSS`, N is an iron ingot) |
| Egg Collector | 7 stone + 1 barrel + a **hopper** in the top middle (`SIS / SBS / SSS`) |
| Fisher | 2 white wool + 1 red wool + 2 planks + 1 fishing rod + 2 iron ingots + 1 barrel (`WRW / PIP / NBN`) |
| Automatic Door | iron door + redstone + tripwire hook (shapeless) |
| Automatic Fence Gate | any fence gate + redstone + tripwire hook (shapeless) |
| Sliding Glass Door | 5 glass + 2 iron ingots + redstone + tripwire hook (`GGG / IRI / GTG`) |
| Tall Sliding Glass Door | 6 glass + 1 iron ingot + redstone + tripwire hook (`GGG / GIG / GRT`) |
| Claw Machine | 5 glass + piston + 2 iron ingots + redstone (`GGG / GPG / IRI`) |
| Roller Shutter Door | 3 iron ingots + 3 iron bars + redstone + tripwire hook + piston (`III / BBB / RTP`) |
| Potion of Silence | glass bottle + 2 white wool + slimeball (shapeless) |
| Trash Can | 1 iron trapdoor + 5 iron ingots (` T / N N / NNN`, T is the trapdoor) |

### Feed Trough

- **Right-click with food**: put it in. **Sneak + right-click with an empty hand**: take all the food back.
- **Look at the trough**: the screen shows the food in it and each species around it, split into **ready / in love / on cooldown / babies**, plus whether the cap is reached and whether the trough holds anything it eats. With Jade installed this goes into Jade's tooltip.
- **Right-click with an empty hand**: take the stored XP; if there is none, the chat lists the same.
- **It pauses when feeding leads nowhere**: when a species was fed twice in a row and no baby came of it (another mod caps breeding, or the animals cannot reach each other), the trough stops feeding that species for 10 minutes before it tries again, instead of burning food, and says so in red. Putting food in retries at once. `pauseWhenBreedingFails` turns this off.
- Every 5 seconds (configurable) it looks 6 blocks around (configurable):
  - a species is only fed when **at least 2** adults are ready, so food is not wasted;
  - once a species (babies included) reaches the cap (default 12) it is not fed;
  - at most 4 animals per round.
- **Babies** are fed only while they still need more than 300 seconds to grow up. Vanilla takes **10% of the remaining time** off per feeding, so late feedings buy almost nothing.
- **XP**: the orbs that breeding drops are absorbed into the trough for **45 seconds after a feeding** (up to 2000 points by default). Outside that window it leaves orbs alone, so it will not steal XP from mobs you kill next to it.
- Hoppers can fill it (it only accepts items in the feed tag, and Potions of Silence).
- **Potion of Silence**: put them in the trough and it **silences the animals around it that are not silent yet, by itself**. **One potion silences up to 8 animals** (`mutesPerPotion`); the next is only opened when needed, and **the empty bottle drops on top of the trough**. Animals that are already silent cost nothing; newborns are silenced in the next round. A trough with nothing but potions does not show the hay and does not feed. Empty-hand right-click also reports the potion stock.

### Automatic Door and Fence Gate

- **They open when a player comes near** and **close once every player is out of reach** (by default the same distance that opens them; raise `autoDoorCloseMargin` if one flutters when somebody stands on the edge). On the **front** (the side you stood on when placing it, usually outside) a player opens them from **3 blocks**; on the **back** (the side it faces, usually inside a house) only from **1 block** (`autoDoorBackRadius`), so in a small house the door can close once you are more than a block from it instead of reopening all the time. Only **players** trigger them, not animals, monsters or dropped items; spectators do not count.
- **They are ordinary doors otherwise**: they can still be opened by hand and by redstone, and **a door held open by redstone power is left alone**.
- The door is **white / light silver**: a gradient glass window and a small cyan sensor light in the top half, two recessed panels in the bottom half. It looks unlike iron or wooden doors, matches the sliding glass doors, and has iron-door sounds.
- They are in vanilla's "doors" and "fence gates" tags, so villagers, pathfinding and other mods treat them like normal ones.
- The detection range is `autoDoorRadius` in the server config.

### Sliding Glass Door

- **It is 4 blocks wide and 2 high**: starting from the block you click, 4 blocks run to the **right** of where you face, and the door is in the middle of that row.
- **Closed**: each of the two middle blocks holds a glass leaf, meeting at the centre. **Open**: the left leaf slides into the left-most block, the right leaf into the right-most one, and the middle two are free.
- **It opens by itself**: like the automatic door, from 2 blocks on the front and 1 block on the back, and closes once every player is gone; **it never closes while something is still in the doorway**. **Right-click** opens or closes it by hand.
- **There is always fixed glass at both ends**, and the leaves slide on a **second track behind it** (like a real glass sliding door): open or closed, the 4-block wall stays shut, so **animals cannot get round the sides**.
- **It lines up with glass panes**: the fixed panes sit in the middle of the block's depth and are 2 px thick, the same plane as a vanilla **glass pane**; the two leaves meet exactly at the centre and there is no crack between a leaf and the fixed pane. **Use glass panes to extend the wall at the sides**; a full vanilla glass block is 16 px thick and can never look like the same plane as a thin pane.
- **There are two heights**, 4×2 and a taller 4×3 for rooms with high ceilings.
- **Clear glass, no frame above or below, no sill**, just a slim silver header (about 1.85 blocks of clearance, so a player walks straight through). **Monsters and animals do not**: they treat it as a wall.
- **It slides smoothly**: the two glass leaves move for about 0.7 s, easing in and out, visibly like a piston. The animation is drawn by the client and **has nothing to do with graphics settings**, so it also plays on the lowest ones.
- **No redstone control.**

### Claw Machine

**Structure**: 4 wide × 4 deep × 4 high (64 blocks). Starting from the block you click, 4 blocks run **away from you** (the way you face), 4 to your **right**, and 4 up; **stand in front, facing the machine, when you place it**. The three lower layers are a 4×4 play area with clear glass all round, where animals walk about; the front is a red cabinet with a window above it and, on its face, a joystick, a big red button, a coin slot and the **prize flap** at the lower right; the top is the machine room, with the rails the claw runs on under its ceiling.

**Putting animals in**: **lead an animal** to the machine and **right-click it**: the animal is put inside and the lead comes off. Only **animals** are taken; **ones that are too big** (wider than 1.6 or taller than 2.8 blocks, such as camels) do not fit; by default up to 10 (`clawMachineCapacity`).
**Letting them out**: "Let all out" in the small panel; they appear in front of the prize flap.

**Driving it (no pop-up: you watch the claw while you play)**: **right-click the machine with an empty hand** and you **sit down on the stool in front of it** (that spot must be free: the two blocks right in front of the middle column). Once seated **your view is completely free** and nothing covers the screen:

| Key | What it does |
|---|---|
| **W / A / S / D** | Move the claw (W goes in, S comes out, A goes left, D goes right); **hold to keep it moving** |
| **Right-click the machine** | Grab |
| **Shift** | Get up (the vanilla dismount key) |

A hint is shown at the bottom of the screen. **Only one person can sit at a time.**

**The small panel** (**sneak + right-click the machine**): only for **changing between factory and play mode** and **letting all the animals out**, and it shows the mode, what the claw is doing, how many animals are inside and how much food is stored. **You never need it to play.**

**The animation**: the claw **glides** along the rails in the ceiling to where you steer it, **goes down**, its three prongs **close**, it **goes up**, **carries** the animal over the prize flap, **opens**, and the animal comes out on the ground in front of the flap. Every step is a continuous animation, **has nothing to do with graphics settings**, and you **can always see it**.

**Two modes** (switch in the small panel, only while the claw is idle):

| | Play mode | Factory mode |
|---|---|---|
| Who steers | You, sitting at the machine with WASD and right-click | **The machine itself** (sitting does nothing, and says so) |
| Can it miss | **Yes**: by default it holds on 70% of the time (`clawGrabChance`); empty-handed grabs are reported | **No**: the claw **follows** the chosen animal down, so it always succeeds |
| What it takes | The nearest animal under the claw | **Adults** only, and **it leaves at least 2 of each species** (`clawFactoryKeep`) to keep breeding; babies are left alone |
| Where it goes | In front of the prize flap | In front of the prize flap, **onto your conveyor line** (a water channel, say); while an animal is still standing there it **waits**, so they do not pile up |
| Pace | Yours | A 3-second rest after each catch (`clawFactoryCooldownTicks`), about 4 to 5 seconds per round |

**Raising animals in it**: put **food** in (right-click with food in hand, or attach a hopper to **the block you clicked when placing**) and the animals inside **breed by themselves** like at a feed trough, and babies are brought on; it stops breeding when full. So "raise → breed → caught automatically → you butcher them" is a complete loop.

**Limits**:
- **The claw is built from blocks**: a red head, three light grey prongs, a chain; it will not look like a real claw.
- **A held animal is placed under the claw on every tick**; it is not really hanging. Other players see its position refreshed every few ticks, so it may jitter a little.
- **No redstone control and no fee.**
- One machine does one thing at a time; when several players use it at once, the later press is ignored.

### Roller Shutter Door

- **It is 3 blocks wide and 3 high** (9 blocks): starting from the block you click, 3 blocks run to your **right** and 3 up. The top block is the **roll housing** (silver, with a cyan sensor light), there are guide rails at the sides, and the curtain is silver horizontal slats with a heavier bar along the bottom.
- **It opens by itself, with a smooth rolling animation**: when a player comes near the curtain **rolls up continuously** (about 0.45 s), the bottom bar carrying the slats up into the housing; once there are 2 blocks of room a player can walk through, and fully rolled up there is about 2.4 blocks. When they are gone it comes down again. The animation is drawn by the client and **has nothing to do with graphics settings**.
- **The same front 2 / back 1 detection** as the automatic door (`autoDoorRadius`, `autoDoorBackRadius`).
- **It does not come down on anything standing under it.** **Right-click** rolls it up or down by hand.
- **Monsters and animals cannot pass** (they treat it as a wall).
- **No redstone control.**

### Potion of Silence

It uses vanilla's own "silent" flag: once set, the creature's **ambient, hurt and death sounds and its footsteps** are no longer played. It is saved with the world and **works for clients without the mod**.

- **Right-click a creature**: it falls silent; uses one potion and gives the bottle back. One that is already silent costs nothing.
- **Sneak + right-click a creature**: gives its voice back; costs nothing.
- **Hold right-click on nothing to drink**: silences **every creature within 6 blocks** (`muteRadius`); uses one potion. Letting go early cancels it.
- **Players are never affected.**
- Limit: it only turns off the sounds the entity makes itself; **creatures from some mods (bosses especially) that play sounds some other way may not be affected**.

### Trash Can

- **Right-click the can**: a window opens showing your **inventory and hotbar**; the lid stays up while it is open.
- **Click an item to destroy it**: **left-click** destroys the whole stack, **right-click** just one, **Shift-click** the whole stack. A puff of smoke and a hiss.
- **The "last destroyed" slot**: a slot in the window holds what was just destroyed; **click it to take it back** (a safety net for slips). Destroying more of the same adds up; destroying something else replaces it; breaking the can clears it.
- **Hoppers and pipes** can feed it; what they push in is destroyed without going into the "last destroyed" slot, so it works as a waste outlet for machines.
- It destroys items only, not fluids.

### Using the machines

- **Every block of a machine works the same**, and every click answers above the hotbar (how much went in, how much came out, what is missing).
- **Look at a machine**: the screen shows what is inside — the tools loaded, their durability and enchantments, each product and how many, the animals in range, and whether it is full. With Jade installed these lines go into Jade's tooltip.
- **Right-click with the matching item**: load it (shears, bucket, glass bottle, fishing rod). The egg collector has no input.
- **Right-click with an empty hand**: open the machine's window (and collect the stored XP). The loaded tools or containers are on top, the output below, your inventory at the bottom; move things slot by slot, Shift-click to transfer quickly, and "Take all" grabs the whole output. Machines with many slots (the milker's output has 128) show them in pages: click `<` `>` or use the mouse wheel. The top right shows how many animals are around, and says in red when a tool is missing.
- **Sneak + right-click with an empty hand**: take the whole output without opening anything, handy when walking through the farm. What your inventory cannot hold stays in the machine instead of dropping.
- To take a loaded tool back, pick it up in the window.
- Hoppers can insert into the input and extract from the output (27 slots for the shearer and egg collector, 128 for the milker, 9 for the fisher). **Attach the hopper to the block you clicked when placing** (the lowest block of the rear half), not the other one.
- Breaking any block of a machine removes the whole machine, drops its contents, and gives one item.
- To place one, every block it covers (including the ones above) must be free; the direction you face decides which way it extends.

| Machine | How it works |
|---|---|
| Shearer | One animal at a time, 1 durability off the shears; **holds up to 32 pairs** and goes on with the next when one breaks; stops when the output is full instead of dropping wool on the ground; produces wool, mushrooms, ... |
| Milker | One empty bucket per animal, produces milk buckets; **holds 8 stacks of containers (128 buckets, or 512 glass bottles)**; with Farmer's Delight it also takes **glass bottles** and fills 4 milk bottles per animal (one bucket's worth, and they stack); **output is limited only by the containers you load**; stops when the output is full |
| Egg Collector | Only takes eggs (vanilla eggs and other mods' items tagged `forge:eggs`), other dropped items are left alone |
| Fisher | One catch every 25 s by default (10 s while somebody sits on the stool), from the vanilla fishing loot table (so biomes matter); each level of **Lure** takes 5 s off (minimum 5 s), **Luck of the Sea** improves the loot; 1 durability off the rod per catch; 1–6 XP per catch, stored in the machine |

### Placing the fisher

- **It needs a free 2×2×3 space**: from the block you click, 2 blocks the way you face, 2 to your right and 3 up must all be empty. **The left column is the machine, the right column is a resting spot** (stool, parasol).
- **Right-click the stool** to sit on it (sneak to get off); you are told if somebody is already sitting there. **It fishes faster while somebody sits** (every 10 s by default, 25 s on its own). The awning is 2.5 blocks up, so you can walk under it.
- The block **in front of the machine's second half** should be water: the bobber is drawn on the water surface, designed for water **one block below** the machine.
- It needs at least **9 water blocks** around it (3 blocks horizontally, 3 down; configurable).
- Without a rod it does not work and the model shows no rod.
- The fisher holds **9 rods**: when one wears out the next takes over. The catch has **256 slots**; when they are full it stops instead of dropping things. Look at it to see how much water is around; too little water or a full machine is said in red.

## Supported animals

The trough asks each animal what it eats, so every vanilla breedable animal works:

| Animal | Food |
|---|---|
| Cow, sheep, goat, mooshroom | Wheat |
| Pig | Carrot, potato, beetroot |
| Rabbit | Carrot, golden carrot, dandelion |
| Chicken | Wheat/melon/pumpkin/beetroot/torchflower seeds, pitcher pod |
| Sniffer | Torchflower seeds |
| Horse, donkey, mule | Golden apple, enchanted golden apple, golden carrot |
| Llama | Hay bale |
| Camel | Cactus |
| Fox | Sweet berries, glow berries |
| Panda | Bamboo |
| Turtle | Seagrass |
| Bee | Any flower |
| Frog | Slimeball |
| Strider / Hoglin | Warped fungus / crimson fungus |
| Cat, ocelot | Raw cod, raw salmon |
| Wolf | Any raw or cooked meat, rotten flesh |

- **Horses, donkeys and mules** only go into love mode on golden food (in vanilla, wheat, sugar and hay only heal and age them), so the trough is not cheaper than doing it by hand.
- **Wolves and cats** only breed once tamed, which means your pets. Put them on the blacklist if you do not want that.
- **Animals from other mods** work if they extend the vanilla breeding classes and implement "what do I eat" properly; add their food to the feed tag (below).

## Configuration

In the **world's** `serverconfig/autofeeder-server.toml` (`world/serverconfig/` on a dedicated server):

**Or change it in the game**, without touching the file. Needs operator rights (level 2); changes apply at once and are saved:

| Command | What it does |
|---|---|
| `/autofeeder config` | Lists every setting and its value |
| `/autofeeder config <name>` | Shows one setting: value, allowed range, default and what it does |
| `/autofeeder config <name> <value>` | Changes it, e.g. `/autofeeder config maxSameTypeNearby 30` |
| `/autofeeder config <name> reset` | Back to the default |

Tab completes the names; values outside the allowed range are refused. The blacklist takes a comma-separated list, e.g. `/autofeeder config blacklist minecraft:cow,minecraft:pig`, or `none` to empty it.

| Option | Default | Meaning |
|---|---|---|
| `range` | 6 | Trough range (a cube around the block, this far in every direction; 1–16) |
| `intervalTicks` | 100 | Ticks between two feeding rounds of a trough (20 ticks = 1 s) |
| `maxSameTypeNearby` | 12 | Stop feeding a species once this many (babies included) are in range |
| `maxFedPerCycle` | 4 | Animals fed per round |
| `babyFeedMinSeconds` | 300 | Babies are fed only while they need more than this many seconds |
| `blacklist` | `[]` | Entity ids never fed, e.g. `["minecraft:wolf", "alexsmobs:grizzly_bear"]`; they still count towards the cap |
| `pauseWhenBreedingFails` | `true` | Pause a species for 10 minutes when two feedings in a row produced no baby |
| `collectXp` | `true` | Absorb the XP orbs breeding drops |
| `maxStoredXp` | 2000 | XP one trough or machine can hold |
| `clawMachineCapacity` | 6 | How many animals one claw machine holds |
| `clawGrabChance` | 0.7 | Chance that the claw holds on in play mode (factory mode never misses) |
| `clawFactoryKeep` | 2 | In factory mode, how many animals of each species stay in the machine |
| `clawFactoryCooldownTicks` | 60 | In factory mode, ticks of rest between two catches |
| `autoDoorRadius` | 2 | How close a player must be on the **front** of an automatic door, gate or sliding door |
| `autoDoorCloseMargin` | 0.0 | How many blocks beyond the opening distance a player must be before the door closes; 0 closes it as soon as they are out of reach, raise it if it flutters on the edge |
| `autoDoorBackRadius` | 1 | The same on the **back** (the side it faces, usually inside a house) |
| `mutesPerPotion` | 8 | Animals one Potion of Silence in a trough silences |
| `muteRadius` | 6 | How many blocks around you a drunk Potion of Silence reaches |
| `machineRange` | 6 | Range of the shearer, milker and egg collector |
| `machineIntervalTicks` | 100 | Ticks between their rounds (the egg collector is fixed at 40) |
| `machineMaxPerCycle` | 4 | Animals the shearer / milker handle per round |
| `fisherIntervalTicks` | 500 | Ticks between two catches on its own (500 = 25 s) |
| `fisherSeatedIntervalTicks` | 200 | The same while somebody sits on its stool (200 = 10 s) |
| `fisherMinWater` | 9 | Water blocks needed around the fisher |
| `fisherRange` | 3 | Horizontal radius searched for water (and 3 blocks down) |

The range is a cube around **the block you clicked when placing** (the lowest block of the rear half), not the machine's midpoint.

### Adding more feeds

A trough only accepts items in the item tag `autofeeder:feed`. Add a file in a datapack or modpack (KubeJS works too):

```json
// data/autofeeder/tags/items/feed.json
{ "replace": false, "values": ["somemod:special_feed"] }
```

The tag only decides what can be put *in*; whether an animal eats it is the animal's own decision, so nothing gets fed wrongly.

## Known limitations

- **Forge 1.20.1 only** (47.x); no Fabric, no other versions; **needed on the server and on every client**.
- It only works on animals in **loaded chunks**; when you walk away and the chunks unload the machines stop (like vanilla redstone contraptions).
- **The fisher catches no treasure** (enchanted books, saddles, lily pads, name tags, ...): treasure needs the hook to be in open water and the machine has no real hook. It catches fish and junk.
- The fisher only *counts* water blocks and does not check for open water; a small puddle will do. Raise `fisherMinWater` if that is too lenient.
- All models are built from **vanilla textures**; the fisher's rod is a staircase of small blocks, not a smooth pole; the eggs are white blocks. Replace the images in a resource pack to use your own.
- Axolotls (they eat buckets of tropical fish) and parrots (not breedable animals) are not supported.
- **Block states may change between 0.x versions**: machines placed earlier may look wrong after an update and need to be broken and replaced. Take their contents out first.
- This is an early version; feedback is welcome.

## Building from source

JDK 17 needed.

```bash
./gradlew build          # compile + run unit tests; jar in build/libs/
./gradlew runClient
./gradlew runServer
```

## Reporting problems

Please open an [issue](https://github.com/xiaofeiwuuu/auto-feeder/issues) with: game and Forge version, other animal mods installed, `latest.log` (or the crash report), which machine, and which animals were around.

## License

[MIT](LICENSE) © 2026 xiaofeiwu
