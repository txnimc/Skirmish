# Skirmish

Directional melee combat: aimed swings, stabs, parries, feints and stamina.

Built from one source tree for Fabric, NeoForge and Forge across Minecraft versions with
[Stonecutter](https://stonecutter.kikugie.dev/). See
`dev/playtest/README.md` for the automated playtests.

| Minecraft | Loaders |
|---|---|
| 26.4 | Fabric |

Other versions and loaders are switched off for now (the version folders are kept). Needs TxniLib and Fabric API.

## How it plays

- **Left click** swings from the angle you last moved the mouse: anywhere in a 120° arc on either side, or straight
  overhead (the top wedge snaps there, the bottom wedge to its nearest edge). A clock hand by the crosshair shows the
  angle, and stays put once the wind-up starts. The blade follows one arc on screen and for hits: it only lands where
  it visibly passes.
- **Scroll wheel** (with a melee weapon) stabs; number keys still pick hotbar slots.
- **Right click** is a quick parry: a short window that stops a hit, staggers the attacker and gives you a riposte.
  Shields keep their normal held block. Sneak + right click still uses the item (trident throw, spear charge).
- While winding up and swinging you can only turn so fast (turn caps, configurable): drags and accelerations work
  within them, spinning a swing around doesn't. The weapon turns with your view.
- A blade that hits a solid block touches it, rests there a moment and glances off with a clang and the block's own
  breaking sound; nothing past the wall is hit. Wood (`skirmish:blade_sinks`) catches the blade for a moment instead.
  Grass, flowers and leaves (`skirmish:swing_passes`) don't stop it, and neither do walls beside you or a ceiling
  above you, so you can fight in a 3 by 3 tunnel.
- Axes and maces sink into the first thing they hit; blades cut on through. Axes can't stab.
- **Z** feints a wind-up, **Left Alt** dodges. Picking another angle early in a wind-up morphs the attack.
- Attacks, parries, feints, dodges and drawn bows use stamina; empty stamina means no attacks or parries and slower
  movement until it refills.
- Zombies, skeletons and their kin raise their weapon before they hit, with a sound and a red clock hand by the
  crosshair showing the angle the hit comes from, and can be parried.
- Weapon classes (reach, timings, damage, stamina, parry window, two-handed) are data:
  `data/<namespace>/skirmish/weapon_class/*.json`. Swords, axes, spears and tridents are covered; new items: the
  two-handed greatsword, halberd and mace (a war hammer) in copper, iron, diamond and netherite. Vanilla's mace swings
  one-handed with the mace class and keeps its smash attack. Every attack has a `damage_kind` (slash, pierce, blunt),
  not used yet.

![The new weapons](docs/items.png)

Swing frames in first and third person, per weapon and angle: `docs/swings/` (contact sheets and GIFs, made by
`dev/art/frames_script.py` and `dev/art/sheets.py` from a playtest), and live ones of turning and of blades glancing
off walls (`turn_*`, `wall_*`, from `dev/playtest/client/turning.txt` via `dev/art/live_sheets.py`).

## Building

Needs JDK 25 for Gradle (other JDKs are downloaded as needed).

```
./gradlew dist          # all jars into dist/
./gradlew :26.4-fabric:runClient
```
