1.2.9 changes

Changed
- New optional option blueprintOnlyProgression (default on): gun tiers now advance only from blueprints the player obtains, not from picking up, crafting or carrying guns themselves. Set it to false to restore the original gun-item detection.
- Blueprint mode maps the 12 gun tiers by name (antique -> antique_blueprint, copper -> copper_blueprint, and so on; exo_suit_blueprint does not advance a tier). Login, container close and crafting check the main inventory and offhand for blueprints. Existing saved progress is kept.
