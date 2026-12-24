# scguns_pack_tweaks — data pack

Everything here is a **pack-building choice**, kept outside the mod jar on purpose.

## What it does

Lets this mod's gunpowder dust be used wherever Create Big Cannons wants a "pinch" of powder:

`data/createbigcannons/tags/item/gunpowder_pinch.json` adds `scguns:gunpowder_dust` to CBC's
`createbigcannons:gunpowder_pinch` item tag.

That single tag entry covers both places CBC uses it:

* `createbigcannons:sequenced_assembly/assembling_machine_gun_round` puts the powder on with a
  *deploying* step whose second ingredient is the **tag**, not the item —
  `{"type": "create:deploying", "ingredients": [..., {"tag": "createbigcannons:gunpowder_pinch"}]}` —
  so the machine-gun round line accepts the dust; and
* CBC's own `gunpowder_pinch` crafting recipe, which is tag-driven too.

Rewriting the multi-step sequenced assembly by hand would be far more code for the same result.

## Why a data pack and not KubeJS

Adding Create recipes from KubeJS was tried and failed on this pack's versions (`kubejs-create` is not
installed, so KubeJS's own Create schema applies):

```
Failed to create a 'create:mixing' recipe from args [NativeArray, NativeArray]:
  Constructor for create:mixing with 2 arguments not found!
TypeError: Cannot find function heated in object create:kjs/...{create:mixing}
```

KubeJS merges tags *after* every pack has loaded, which is why a tag addition works where a same-path
data pack override of another mod's recipe does not. This tag can therefore be applied from either
side — the KubeJS script (`scguns_disable_gunpowder_recipes.js`) does it with
`event.add('createbigcannons:gunpowder_pinch', 'scguns:gunpowder_dust')`. **Pick one, not both**;
they are the same entry, so having both is harmless but redundant.

## Not here any more

A steel rework used to live in this pack (CBC's steel recipes re-pointed at Immersive Engineering's
steel, plus narrowing `c:ingots/steel`). It was **reverted** at the player's request, so Create Big
Cannons keeps its own steel chain untouched.

## Install

* server: `world/datapacks/scguns_pack_tweaks.zip`
* single player: `saves/<world>/datapacks/`
* every world at once: `config/openloader/data/scguns_pack_tweaks/` (the pack ships `globalpacks`)

Verify with `/datapack list` — `scguns_pack_tweaks` should be enabled.
