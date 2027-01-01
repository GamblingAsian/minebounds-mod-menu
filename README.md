# MineBounds Mod Menu (Minecraft 26.4.1, Fabric)

One menu for all the MineBounds mods: every setting in one place, all HUDs dragged around on one screen, and one button
that updates everything.

## Get the jar

Download it from the [latest release](../../releases/latest) and put it in your `mods` folder with
Fabric Loader 0.20.1+ and Fabric API for 26.4.1. Minecraft 26.4.1 needs Java 25.

## Use

| What | How |
| --- | --- |
| Open the menu | `F8` (change it under Options > Controls) or `/mbmenu` |
| Change a mod's settings | Click the mod on the left |
| Move the HUDs | "Move HUDs": drag a HUD to move it, scroll on it to change its size. Only HUDs that are on show up |
| Update all mods | "Update all mods" or `/updateallmods` |
| Update only this mod | `/updatemodmenu` |

The mods also keep their own keys, commands and settings screens.

## Which mods

The menu finds every installed GamblingAsian mod by itself. These show their settings in it from the version named here:
Charge Tracker 1.5.0, Mining XP HUD 1.7.0, Progress HUD 1.0.43, Echo Mine Waypoint 1.3.0, MineBounds
Drop HUD 1.2.0 and MineBounds Map 1.8.0. MineBounds Drops and Chest Search have no settings.

`/updateallmods` came from Charge Tracker. Since 1.5.0, Charge Tracker only adds the command when this mod is not installed.

## Add a new mod

Two entries in the new mod's `fabric.mod.json`:

```json
"entrypoints": { "gamblingasian:menu": ["io.github.mymod.MenuEntry"] },
"custom": { "gamblingasian:update_command": "updatemymod" }
```

The second one names its update command, without the slash. The first one is a class that implements
`Supplier<Map<String, Object>>` and describes the mod's page with plain Java types, so neither mod needs the other. Copy
`MenuHook.java` and `MenuEntry.java` from
[MineBounds Drop HUD](https://github.com/GamblingAsian/minebounds-drop-hud/tree/main/src/main/java/io/github/drophud)
and change the second. The page is a map:

| Key | Value |
| --- | --- |
| `save` | `Runnable` that writes the settings to the mod's file |
| `settings` | `List` of maps, each with a `type` and a `name` |
| `hud` | Optional map: `shown` (`Supplier<Boolean>`), `draw` (`Function` from the graphics to `float[] {x, y, width, height}`), `move` (`BiConsumer<Double, Double>`, the new left and top) and `resize` (`Consumer<Integer>`, steps) |

| Type | Further keys |
| --- | --- |
| `heading` | |
| `toggle` | `get`, `set` (Boolean) |
| `choice` | `options` (`List<String>`), `get`, `set` (the option's place in the list) |
| `number` | `min`, `max`, `step`, `unit`, `get`, `set` (Integer) |
| `button` | `run` (`Runnable`) |
| `screen` | `open` (`Function` from the menu screen to the screen to open) |

The menu leaves out types it doesn't know. While its screen for moving HUDs is open, the mod must not draw its own HUD:
`MenuHook.moving()` tells.

## Auto update

The mod checks this repository's releases at launch, downloads a newer jar and swaps it in when the game closes. To send a
change to players, raise `version` in `gradle.properties`: once it is on the main branch and the tests pass, it is released.
The in-game test runs on Windows together with the newest releases of the other mods, except MineBounds Drops, which needs JEI. To build on your own computer:
`./gradlew build` with JDK 25.
