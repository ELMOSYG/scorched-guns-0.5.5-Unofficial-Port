1.2.1-coldfix changes

Fixed

- Fixed fast projectiles (rockets especially) whose model and hitbox slid sideways and snapped back: projectiles are
  now moved by the server only, and the client follows that position.
- Bullet trails now interpolate their heading and length between ticks instead of snapping every tick.
- The rocket model no longer rolls 12 degrees per tick (240 deg/s), which made its fins flicker sideways.

Notes

- Hiding the offhand shield on two-handed guns is intended (both hands occupied, right-click aims); one-handed
  pistols keep the shield visible.
- Truant's "bullet tracer" is the trail effect, not a second projectile; lower `bulletTrailLengthMultiplier` in the
  client config if you dislike it.
