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

- **Left click** swings. The direction is the way you last moved the mouse: right, left, overhead or underhand.
- **Scroll wheel** (with a melee weapon) stabs; number keys still pick hotbar slots.
- **Right click** is a quick parry: a short window that stops a hit, staggers the attacker and gives you a riposte.
  Shields keep their normal held block. Sneak + right click still uses the item (trident throw, spear charge).
- **Z** feints a wind-up, **Left Alt** dodges. Starting another direction early in a wind-up morphs the attack.
- Attacks, parries, feints, dodges and drawn bows use stamina; empty stamina means no attacks or parries and slower
  movement until it refills.
- Zombies, skeletons and their kin raise their weapon before they hit, with a sound and a red mark by the crosshair
  showing the side the hit comes from, and can be parried.
- Weapon classes (reach, timings, damage, stamina, parry window, two-handed) are data:
  `data/<namespace>/skirmish/weapon_class/*.json`. Swords, axes, spears and tridents are covered; new items: the
  two-handed greatsword and halberd in copper, iron, diamond and netherite.

![The new weapons](docs/items.png)

## Building

Needs JDK 25 for Gradle (other JDKs are downloaded as needed).

```
./gradlew dist          # all jars into dist/
./gradlew :26.4-fabric:runClient
```
