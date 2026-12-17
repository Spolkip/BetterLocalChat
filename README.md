# BetterLocalChat

[![Build, test, and release](https://github.com/Spolkip/BetterLocalChat/actions/workflows/tests.yml/badge.svg)](https://github.com/Spolkip/BetterLocalChat/actions/workflows/tests.yml)

BetterLocalChat is a Minecraft Java Edition plugin for nearby conversations, server-wide chat, and private team channels. Local messages fade with distance. Channel permissions apply whether players switch channels or use a quick prefix.

## Install

1. Download the plugin JAR from [GitHub Releases](https://github.com/Spolkip/BetterLocalChat/releases).
2. Put it in your server's `plugins/` directory and start the server.
3. Edit `plugins/BetterLocalChat/config.yml` and use `/blc reload` to apply changes.

Use Java 21 and Paper 1.21, 1.21.4, or 1.21.6. The release workflow checks startup and configuration reload on all three versions before publishing the JAR. [Paper Java requirements](https://docs.papermc.io/paper/getting-started/#requirements) · [CI runs](https://github.com/Spolkip/BetterLocalChat/actions)

## Channels and permissions

| Channel | Command | Quick prefix | Permission |
| --- | --- | --- | --- |
| Local | `/local`, `/l` | | `chat.local` |
| Global | `/global`, `/g` | `!` | `chat.global` |
| Staff | `/staffchat`, `/sc` | `@` | `chat.staff` |
| Developer | `/devchat`, `/dc` | `#` | `chat.developer` |
| GlobalPlus | `/globalplus`, `/gp` | `$` | `chat.paid` |

Local and Global permissions are granted to everyone by default. Staff and Developer permissions default to operators. Grant GlobalPlus explicitly through your permissions plugin. Staff, Developer, and GlobalPlus commands toggle back to an authorized public channel when used a second time.

| Command | Permission | Purpose |
| --- | --- | --- |
| `/channels` | | List channels you can use |
| `/toggleglobalchat`, `/tgc` | `chat.togglevisibility` | Show or hide incoming Global chat |
| `/togglelocalview` | `chat.seealllocal` | View Local messages beyond your range |
| `/chatspy`, `/spy` | `chat.spy` | View private and out-of-range Local messages |
| `/blc mentionsound <sound>` | `chat.custommention` | Choose a mention sound with autocomplete |
| `/toggleglobalprefix`, `/tgp` | `chat.toggleglobalprefix` | Toggle BetterLocalChat's Global formatting |
| `/blc reload` | `chat.reload` | Reload configuration from the console or in game |

## Configuration

- `local-chat-radius` sets the range in blocks. Local chat stays in the sender’s world except for players who explicitly enable local view or spy mode and hold the relevant permission.
- `disabled-local-chat-worlds` and `disabled-global-chat-worlds` restrict where a message can be sent. `global-chat-cooldown` controls the Global delay. `chat.cooldown.bypass` skips it.
- Leave `handle-global-chat-prefix: false` to use the server’s existing Global formatter. BetterLocalChat still applies permissions, cooldowns, world restrictions, and recipient visibility. Plugin-formatted channels support custom prefixes and interactive player names.
- With PlaceholderAPI installed, configured channel prefixes and hover text can expand placeholders. BetterLocalChat leaves placeholder tokens in player messages as text. Local messages use the distance tint for the entire message. [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/) Mentions play for matching player names who received the message. Set `mention-sound: "NONE"` to disable mention sounds.
- Accepted messages are written to daily per-channel UTF-8 logs by default. Files roll over at 8 MiB and the plugin removes dated logs older than 14 days when it starts writing for a new day. Existing undated logs are kept. Set `log-chat: false` to disable file logging.
- Discord forwarding is opt-in per channel through an HTTPS webhook. Keep webhook URLs private and configure restricted channels only with destinations intended for those messages. HTTP 429 responses are retried once when Discord asks for a wait of up to two seconds.
- The Global cooldown remains in effect if a player disconnects and rejoins before it expires. On shutdown, each background queue has up to five seconds to finish. The server log reports when work is discarded.

## Build and test

Run `mvn verify` with Java 21. JUnit covers channel authorization, cancelled events, native Global formatting, mention recipients, player cleanup, JSON payloads, and logging. The shaded JAR is written to `target/`.

The [Paper smoke test](scripts/smoke_paper.py) downloads a checksum-verified server JAR, runs it in a temporary loopback-only directory, and verifies startup and console reload. It requires explicit acceptance of the [Minecraft EULA](https://aka.ms/MinecraftEULA). To run it locally after accepting the EULA, set `ACCEPT_MINECRAFT_EULA=true` in your environment and run:

```bash
python scripts/smoke_paper.py 1.21.6 target/BetterLocalChat-0.3.1.jar
```

## License

[All rights reserved](LICENSE). You may install and run official releases for free and edit your server configuration. Modifying the plugin, redistributing copies, or selling it requires written permission, subject to applicable law and platform terms.
