# PvP Frame Counter

Client-side Fabric mod for Minecraft Java 1.21.11. Timings use rendered HUD frames, not game ticks.

## Controls
- H: show/hide HUD
- J: enable/disable all tracking
- K: enable/disable crossbow timing
- L: enable/disable crystal D-tap timing

## Prototype behaviour
- Crossbow timing starts when a rail block item is used and ends when your inventory arrow count drops.
- D-tap timing starts when you hit a non-crystal entity and ends after the configured number of crystal attacks (default 2).
- Average and personal-best timings persist in config/pvp-frame-counter.properties.
- Target values (20 and 30 frames) are placeholders, not verified optimal benchmarks. You can edit xbowTarget, dtapTarget and crystalsRequired in that properties file while Minecraft is closed.

This is an initial prototype. Timing triggers need in-game validation and may need refinement for different PvP setups.

## Build
GitHub Actions builds on each push to main. Download the pvp-frame-counter artifact from the Actions run.
