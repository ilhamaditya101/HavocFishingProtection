# HavocFishingProtection

AFK fishing protection for **Paper 1.21.11** (Java 21).

## Features

- Starts a five-minute timer when a player casts a fishing rod.
- Keeps the timer through normal reel/cast cycles, including Auto Fish mods using normal server-side fishing behavior.
- Grants full damage immunity after the configured AFK time.
- Position movement cancels the session and removes protection; camera rotation is ignored.
- Configurable titles, subtitles, action bars, AFK duration, movement tolerance, and reel/cast grace period.
- Admin command: `/hfp reload`.

## Build

Run `mvn clean package` with Java 21. The JAR is generated at `target/HavocFishingProtection.jar`.

## Install

1. Put the JAR into the server's `plugins` folder.
2. Restart Paper 1.21.11.
3. Edit `plugins/HavocFishingProtection/config.yml` if needed.
4. Run `/hfp reload` after editing the config.

## Auto Fish compatibility

The plugin does not inspect client mod names. It detects normal server-side fishing events and the fishing bobber. Auto Fish implementations using normal Minecraft fishing behavior are supported; purely client-side simulations without server fishing events cannot be detected.

Protection cancels Bukkit `EntityDamageEvent` damage while active.
