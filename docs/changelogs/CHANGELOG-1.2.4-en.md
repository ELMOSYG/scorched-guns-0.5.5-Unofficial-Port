1.2.4 changes

Fixed
- Both macerators (Macerator and Powered Macerator) now handle multiple input stacks instead of stalling. Previously every non-empty input slot had to match a separate required ingredient, so putting several Brass Masks into different input slots made the recipe fail and the machine stopped. The machine now keeps working: it processes the stack in the first matching slot, consumes only that one mask, and leaves the other masks for the following cycles. It behaves like the Stamping Press, which already tolerated extra stacks.
- Recipe matching is count-aware and ignores leftover inputs. Ingredients may now come from a stack's item count (for example 2 Nitro Powder Dust + 2 Buckshot in two stacks satisfy the 4-ingredient Nitro Buckshot recipe), and extra stacks no longer invalidate an otherwise valid recipe.
- Finishing a craft consumes only one of each ingredient required by the recipe. Previously both macerators extracted one item from every input slot, which would have destroyed extra stacks once extras became allowed.
- When several recipes match, the one requiring the most ingredients wins. This prevents one-ingredient recipes (e.g. Sulfur Chunk -> Sulfur Dust) from shadowing multi-ingredient recipes (Gunpowder) now that extra inputs are tolerated.

Verified
- Four Brass Masks in the four input slots, one craft: one mask consumed, three masks left, 2 Treated Brass Blend produced (Macerator and Powered Macerator).
- Sulfur Chunk + Flint + Charcoal + Niter Dust: all four consumed, 6 Gunpowder produced (the 4-ingredient recipe wins over Sulfur Dust).
- 2 Nitro Powder Dust + 2 Buckshot in two stacks: all four consumed, 3 Nitro Buckshot produced (count-aware matching of the duplicate-ingredient recipe).
- 2 Nitro Powder + 2 Vehement Coal: 1 of each consumed, 11 Nitro Powder Dust produced; the remaining 1 + 1 stay in their slots.
