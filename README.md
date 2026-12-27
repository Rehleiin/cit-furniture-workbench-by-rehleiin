# CIT Furniture Workbench

**CIT Furniture Workbench** turns the furniture in your CIT resource packs into real furniture. No anvil, no renaming, no item frames: build one workbench, browse everything your packs have to offer and put it wherever you like.

**This mod contains no furniture.** Every model and texture comes from the CIT packs that you install yourself, and all credit for them belongs to the authors of those packs. The mod only reads the packs on your computer while you play. Without a CIT pack the workbench is empty.

## The workbench
- Shows every piece from all active CIT packs, with a large preview
- Sorted into categories such as seats, beds, kitchen, storage and lights
- Search by name, in English or German
- One simple price: one of the item that you would otherwise have renamed at an anvil. For tools and valuable items, any planks will do. Free in creative mode
- **Show craftable** hides everything that you do not have the materials for

## Materials
- Your own inventory comes first, then your backpack, then the chests
- Put chests, barrels or shulker boxes next to the workbench, and it takes the materials from there. Hoppers connect more chests, up to 32 in total
- Backpacks, shulker boxes and bundles that you carry count, too. Tested with Yyz's Backpack, Traveler's Backpack, Sophisticated Backpacks (Unofficial Fabric Continuation) and Packed Up. None of them is required
- Items with a custom name or an enchantment, locked chests and loot chests that nobody has opened yet are left alone
- For modpacks: storage blocks that are not recognized can be added to the block tag `rehleiin_furniture:supplies`

## Placing
- Goes on floors, walls and ceilings, on tables and into shelves, and lines up with what is already there
- A preview shows where the piece will stand. Sneak to line it up with the block grid
- Sofas, counters and other sets join into a neat row
- Tablecloths lie over tables, and a scroll can hang over the edge
- Right-click with an empty hand turns a piece in small steps. For seats, beds and pieces around a block, sneak + right-click
- The arrow keys and Page Up / Page Down move a piece pixel by pixel. You can change the keys in the controls menu

## Using
- **Sit** on chairs, sofas, stools and benches
- **Sleep** in beds that have a mattress
- **Bed frames** fit around a real bed, and you can still sleep in it
- **Cabinets and counters** fit around chests, barrels, furnaces, crafting tables and cauldrons. Right-click opens or uses what is inside
- Lamps and candles give light
- **Wear** hats, masks, horns and more in the helmet slot. They are on the shelf Clothes & Tools and sit the way the pack's author made them

## Recipe
Furniture Workbench: two wool on top of four planks, any color and any wood.

## CIT packs
Tested with these packs. Please download them from their authors and follow their terms:
- Mizuno's 16 Craft CIT by [Mizuno](https://www.planetminecraft.com/member/mizuno/) ([catalog](https://mizunomcmemo.blogspot.com/p/cit.html))
- [Ghoulcraft](https://www.planetminecraft.com/texture-pack/ghoulcraft-cit-1-13-2-beta-v-1-0-mizunos-add-on/) by MissGhouls
- [Hananacraft](https://www.planetminecraft.com/texture-pack/hananacraft-v1-0/) and [Heritage CIT](https://www.planetminecraft.com/texture-pack/heritage-cit/) by HanaTheBanana

Other packs in the OptiFine CIT format that rename items should work, too. Put the pack into your resource pack folder and turn it on under Options, Resource Packs. This mod is not affiliated with any of the pack authors.

## Requirements
- Minecraft 26.3, Fabric Loader and [Fabric API](https://modrinth.com/mod/fabric-api)
- At least one CIT pack
- OptiFine or another CIT mod is not needed for the furniture

Tested in singleplayer. On a server, the mod has to be installed there as well. English and German.

## Building
Run `./gradlew build` with Java 25. The jar is written to `build/libs/`.

## License
The code of this mod is available under the MIT license. The CIT packs are not part of it and have their own terms.
