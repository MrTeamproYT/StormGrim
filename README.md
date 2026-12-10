<div align="center">
  <h1>StormGrim</h1>
  <p><b>A Grim-based anticheat fork focused on Paper 1.16.5 (with 1.21.x compatibility work)</b></p>
  <p>Fully async, multithreaded, predictive, open source, 3.01 reach, 1.005 timer, 0.01% speed, 99.99% antikb, "bypassable" 1.8-1.21 Minecraft anticheat.</p>
  <p>StormGrim is a Paper/Bukkit GrimAC fork focused on 1.16.5 (with 1.21.x compatibility), low-FP PvP tuning, advanced inventory/elytra/swap checks, bypass fixes, and RU/EN configs.</p>
</div>

StormGrim is a fork of [GrimAnticheat/Grim](https://github.com/GrimAnticheat/Grim) (GroundedGrim-based codebase) with selected ports, fixes, and custom checks.

This fork is primarily maintained for **Paper/Bukkit 1.16.5** servers, while keeping newer-version compatibility where possible (including 1.21.11 testing targets).

## Status

- Grim 2.0 fork (not an official Grim release)
- Focus: practical detection, low false positives, and compatibility fixes
- Default platform: **Bukkit/Paper**
- Fabric build is optional (`-Pstormgrim.fabric=true`)

## Features

### Grim Core (inherited)

- Prediction-based movement checks
- Fully asynchronous / packet-based design
- World replication and latency compensation
- Inventory tracking and transaction-based synchronization

### StormGrim Fork Changes

- Additional/ported combat, inventory, elytra, and packet checks
- Extra anti-bypass work for inventory/elytra/swap cases
- Compatibility hardening for modern Paper/PacketEvents versions
- Localized config/messages (English/Russian)
- Ongoing false-positive tuning for real PvP servers

## Requirements

- Java 17+
- Paper/Spigot (recommended: Paper)
- PacketEvents-compatible server setup

If you use proxies / protocol layers:
- Install ViaVersion on the backend server only (not on the proxy)
- If you use Geyser, install Floodgate on the backend server where StormGrim runs

## Installation

1. Download/build the StormGrim Bukkit jar
2. Put it into your server `plugins/` folder
3. Restart the server
4. Configure `plugins/StormGrim/config.yml` and `plugins/StormGrim/punishments.yml`

## Building From Source

```bash
git clone <this-repository-url>
cd StormGrim
./gradlew :bukkit:shadowJar
```

Windows (PowerShell):

```powershell
.\gradlew.bat :bukkit:shadowJar
```

The Bukkit jar will be generated in:

- `bukkit/build/libs/`

To include Fabric (disabled by default):

```bash
./gradlew build -Pstormgrim.fabric=true
```

## Notes

- This is a fork and may behave differently from upstream Grim.
- Experimental checks should be validated on your server before enabling punishments.
- If you report an issue, include server version, client version, logs, and reproduction steps.

## Credits

- [GrimAnticheat/Grim](https://github.com/GrimAnticheat/Grim) and upstream contributors
- GroundedGrim and other Grim forks/community projects that inspired ports and fixes

## License

See [LICENSE](LICENSE).
