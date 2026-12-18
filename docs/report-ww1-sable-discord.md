<!-- Discord copy-paste draft; length 1621 chars -->

Hi! I'm maintaining the 1.21.1 Scorched Guns port (scguns). I found a Sable compatibility bug in WW1 Weaponry 1.1.1-r's player-manned fixed turrets and have a small fix. Posting in case it's useful.

On a rotated/moving Sable sub-level, the turret head points the wrong way and shots go in a roughly fixed direction; normal ground is fine. Sable stores the structure's blocks/BEs in plot-local coords while the player's eye/view are world-space:
- TurretBlockEntity#fire builds the muzzle from local blockPos + world look, then subtracts it from a world aimPoint -> mixed frames -> nearly constant aim.
- clientTurretAim() subtracts the local baseYaw from the world-view yaw -> wrong head rotation (TurretBlockModel uses this for turret_top).

Fix (two methods in TurretBlockEntity):
1) In fire(), convert the muzzle base point with scguns' PhysicsStructureHelper.toWorld(level, pos, baseLocal) FIRST, then add the world look * muzzleReach. Don't add look to the local point before toWorld (a rotated pose would rotate the reach).
2) In clientTurretAim(), convert the player's eye & eye+view with toLocal(level, worldPosition, ...) and subtract -> local look, before clampYawPitch/relativeYaw. Without Sable the helper returns null, so fall back to the old world view.

I don't think TurretBlockRenderer needs changing: GeoBlockRenderer has no blockPos math and Sable already wraps BER draws in the sub-level pose. The "offset" look is likely just the wrong head yaw from clientTurretAim.

Full write-up + exact snippets are in the attached report. Tested against Sable 2.0.6, scguns 1.2.4 (this port), scgunsww1 1.1.1-r.
