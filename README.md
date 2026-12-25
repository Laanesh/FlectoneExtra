# Flectone Extra

A modular, unofficial addon for [FlectonePulse](https://github.com/Flectone/FlectonePulse), by Lanesh.

## 2.0 development build

- Native FlectonePulse 1.16.0 addon lifecycle, typed config and localizations, command/permission registries.
- Pulse's component message pipeline, including [ZeroMiniMessage](https://github.com/Flectone/ZeroMiniMessage) when enabled in Pulse. No second MiniMessage instance, legacy serialization bridge, or shaded Pulse API.
- **GuestMode:** verification, bypass permission, interaction/crafting/drop/pickup/combat/command restrictions, hunger and mob targeting.
- **IpDetect:** asynchronous same-IP account checks against Pulse's own player database; per-reader blacklist filtering. Shared IPs are not proof that accounts belong to the same person. No raw IPs in alerts, no external database or telemetry added by this addon.

## Requirements

Java 25, FlectonePulse 1.16.0 and a Paper-compatible Bukkit backend. Built against Paper API 26.4.1.
Verified startup, native addon registration, console commands and reload on Paper 26.4.1 build 90. Leaf 26.4.1 is not publicly available as of December 25, 2026; Leaf runtime and actual multiplayer interactions are not yet verified. Do not treat this snapshot as a stable release.

## Installation / upgrading

1. Stop the server and back up your FlectonePulse and existing addon data.
2. Install FlectonePulse 1.16.0. Remove any old FlectoneAddons JAR from `plugins/` **and** `plugins/FlectonePulse/addons/`, but keep its data folder. Do not run both versions together.
3. Put the new addon JAR into `plugins/FlectonePulse/addons/`. This is not a standalone Bukkit plugin.
4. Start the server. Configuration is under `addons.flectoneextra` in Pulse's `config.yml`, `command.yml`, `permission.yml`, and `localizations/{en_us,ru_ru}.yml`.
5. On first startup, legacy 1.x config/command/permission/localization values are used as defaults when present. Existing 2.x entries take precedence. The old `plugins/FlectoneAddons/verified-players.yml` is copied into `plugins/FlectoneExtra/` if the new file does not exist. Keep the original folder as a backup. Existing `addons.flectoneaddons` sections are moved to `addons.flectoneextra` without overwriting new settings; the old files are backed up. Permission nodes now use `flectoneextra.*`; migrate any explicit external permission-manager grants/denies from `flectoneaddons.*`. The admin command is now `/flectoneextra` (alias `/fe`). Language selection follows Pulse; old `language` settings should be configured in Pulse itself. New templates use `<fa_player>`, `<fa_accounts>`, `<fa_count>` etc.; imported `{player}`-style placeholders are supported. Player values are inserted as components rather than parsed as markup.

## Configuration layout

The locale is grouped into `guestmode`, `verify`, `ipdetect`, `reload` and `common`. It uses Pulse-style `<fcolor:1>`, `<fcolor:2>` and `<color:#ff7171>`. The permission file groups nodes by module and command, with name/type and nested bypass settings. Existing permission names are stable identifiers; change the type, not the name. The previous flat 2.0 messages and permission types are migrated as defaults; back up files before upgrading.

## Commands

| Command | Permission |
|---|---|
| `/fe verify add <player>` | `flectoneextra.command.verify` |
| `/fe verify remove <player>` | `flectoneextra.command.verify` |
| `/fe verify list` | `flectoneextra.command.verify` |
| `/fe reload` | `flectoneextra.command.reload` and native Pulse reload-command permission |
| `/ipcheck <player>` (`/alts`, `/altcheck`) | `flectoneextra.command.ipcheck` |

`/fe reload` reloads the entire Pulse configuration; `/flectonepulse reload` also reloads the addon. Operators and verified players bypass GuestMode, or grant `flectoneextra.module.guestmode.bypass`. Staff alerts require `flectoneextra.module.ipdetect.notify`. Only explicitly trusted staff should receive `flectoneextra.module.ipdetect.blacklist-bypass`; server console can see full matches if console alerts are enabled. Default bypass is FALSE. Protect access to the console and Pulse's own moderation commands independently.

Allowed guest command labels are exact (including the namespace when applicable). Avoid granting commands that let guests execute other commands or interact with the world.

## Build and tests

```sh
./gradlew clean build
```

JAR: `build/libs/FlectoneExtra-2.0.0-SNAPSHOT.jar`.

Automated tests cover per-recipient blacklist filtering, limits, duplicates, unknown addresses, cooldowns, atomic persistence and malformed legacy verification data. For live testing use an isolated server: guest versus verified/OP actions, two players sharing an IP, differing staff permissions, reload, reconnect and restart. Do not use production IP addresses in test fixtures.

This project is independent of Flectone and is not an official FlectonePulse release.

## InteractiveChat

Pulse-backed chat attachments: `^item`, `^loc`, `^inv`, `^ec` and `^cursor` (up to five blocks), including local private messages. Inventory links use `/chatview <token>` and are only openable by a recipient of the rendered message. Copies expire after five minutes by default and the in-memory cache is bounded. The viewer is a separate inventory; all clicks and drags are denied, including creative clicks. Locked and ungenerated loot containers are not copied. On servers using third-party region/container protection, restrict `flectoneextra.module.interactivechat.blockinventory` or disable `block_inventory` unless the protection integration is verified. Cross-backend proxy preview sharing is not supported. Reload and verify sounds default to disabled. The GuestMode welcome remains guest-only.
