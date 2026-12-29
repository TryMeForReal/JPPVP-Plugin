# JPPVP

The official JPPVP Plugin

## Requirements

- Minecraft/Paper 1.21.11
- Java 21

## Build

Run `gradle build` in the project directory. The plugin JAR will be generated in `build/libs/`.

## Commands

| Command | Description | Permission |
|---|---|---|
| `/jppvp` | Show plugin information | — |
| `/jppvp reload` | Reload the plugin configuration | `jppvp.admin` |
| `/setspawn` | Set the server spawn location to your current position | None |\n| `/spawn` | Teleport to the configured spawn location | None |\n| `/hub` | Teleport to the same location as `/spawn` | None |

Command-specific settings are stored in `plugins/JPPVP/config/command/<command>.yml`.
