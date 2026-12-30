# LLWVM Client

> ⚠️ **ALPHA — WORK IN PROGRESS**
>
> LLWVM is in **alpha**. Expect bugs, crashes, broken features and changing
> defaults. Nothing here is final, stable or production-ready. Back up your
> configs and worlds, and use this client entirely at your own risk —
> including the risk of bans on servers that do not allow client mods.

A Minecraft **26.4.1** utility/combat client built on Fabric, combining a large
ported module core (136 modules) with a custom NanoVG-based interface
(ClickGUI, HUD, Alt Manager).

## Status

- **Stage:** Alpha (pre-release, actively developed)
- **Minecraft:** 26.4.1
- **Loader:** Fabric Loader 0.20.1+
- **Java:** 25

Alpha means: crashes can happen, features can change or disappear between
builds, and config formats are not guaranteed to stay compatible. If it
breaks, that's expected alpha behaviour — please report it with logs.

## Features

- **Full module core** — combat, movement, render, player, world and misc
  modules with a shared event/rotation system (silent rotations with
  sensitivity fix, movement fix, auto-block, backtrack, scaffold and more)
- **Custom ClickGUI** — draggable/searchable module columns, per-module
  settings panel, keybind chips, keyboard navigation
- **Configs** — save/load/delete local configs, plus an **Online** tab that
  lists and downloads community configs
- **HUD** — unified connected-glass ArrayList sorted by width, watermark/info
  widgets, side-anchored TargetHUD with skin heads and hit particles, in-game
  HUD editor (drag + resize), glass effects with a Performance toggle
- **ESP** — player boxes, glass fills, outlined boxes and health bars
  (AntiBot-aware, optional self outlines)
- **OpSec** — anti-fingerprinting: brand spoofing, inbound/outbound mod
  channel filtering with auto/custom whitelist, translated key/keybind probe
  protection, resource-pack cache isolation, local pack URL blocking, server
  pack stripping, mod shader stripping, telemetry disable and optional chat
  signing off
- **ViaFabricPlus bundled** — connect to older server versions from 26.4.1
- **Performance mods bundled** — Sodium, EntityCulling, Lithium, Krypton,
  FerriteCore, ImmediatelyFast and Clumps via JiJ, with Sodium and Entity
  Culling settings modules in the ClickGUI
- **Alt Manager** — manage multiple accounts: Microsoft device-code login,
  session/cookie import, pasted access tokens with expiry checks, recent/A-Z
  sorting and per-account proxy binding
- **Proxy Manager** — SOCKS5 / SOCKS4 / HTTP proxy list with optional auth,
  URL / list / subscription import, server-list ping with MOTD and latency,
  TCP checks, host routing rules, auto-select (lowest latency) and automatic
  fallback; game connections and server pings tunnel through the active route
- **Server Profiles & Themes** — per-server module config profiles applied on
  join; dark/light themes, accent presets and custom accent with JSON
  export/import
- **Command palette & quick accounts** — Ctrl+K fuzzy palette for screens,
  modules, configs, accounts, proxies and tools; F6 quick account switcher
- **Grim tools** — passive Grim Feedback overlay (corrections, setbacks,
  velocity) and scripted Bypass Lab scenarios for Speed, LongJump and KillAura
- **Stability** — crash guard with config backup/quarantine on unclean exit,
  auto-reconnect after unexpected disconnects, keybind conflict detector and
  notification history
- **Vulkan rendering path** — custom NanoVG Vulkan renderer with an OpenGL
  compatibility fallback (now the vanilla backend in 26.4.1)

## Controls

| Action                 | Default        |
| ---------------------- | -------------- |
| Open ClickGUI          | Right Shift    |
| Search modules         | Type in ClickGUI search box |
| Navigate ClickGUI      | Arrow keys / Tab / Enter |
| Open Alt Manager       | Button on the title screen |
| Command palette        | Ctrl+K |
| Quick account switcher | F6 |
| Close ClickGUI         | Right Shift / Esc |
| Cancel auto-reconnect  | Esc on the disconnect screen |

Keybinds are rebindable per module in the ClickGUI settings panel.

## Building

Requires **Java 25**.

```bash
git clone https://github.com/Denizwsa/llwvm-client.git
cd llwvm-client
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk   # adjust to your JDK 25 path
./gradlew build
```

- Dev launch: `./gradlew runClient`
- Release jar: `build/libs/llwvm-0.1.0.jar` (drop into a Fabric 26.4.1
  `mods/` folder with Fabric API installed)

ViaFabricPlus and the performance mods (Sodium, EntityCulling, Lithium,
Krypton, FerriteCore, ImmediatelyFast, Clumps) are bundled into the jar via
JiJ (jar-in-jar), so no extra mod downloads are needed.

## Project layout

| Path                                   | Contents                                  |
| -------------------------------------- | ----------------------------------------- |
| `src/client/java/gg/llwvm/`            | Our client: NanoVG UI (ClickGUI, HUD, AltManager), accounts, bridge |
| `src/client/java/wsa/llwvm/`           | Ported module core, mixins, configs, render stack |
| `src/client/java/org/nvgu/`            | NanoVG helper/UI library                   |
| `repo/com/llwvm/mods/`                 | Local maven repo for bundled (JiJ) mods    |

## Disclaimer

LLWVM is a hobby/alpha project. It is **not affiliated with Mojang,
Microsoft or Xbox**, and it is not endorsed by any server. Cheat/utility
clients can violate server rules — you are responsible for how and where
you use it. No warranty of any kind.
