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
| `/setspawn` | Set the server spawn location to your current position | `jppvp.setspawn` |

The administration and setspawn permissions default to operators.

Command-specific settings are stored in `plugins/JPPVP/config/command/<command>.yml`.
