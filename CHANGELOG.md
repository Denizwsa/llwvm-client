# Changelog

All notable changes to LLWVM Client are documented here.
This project is in **alpha** — formats and features may change without notice.

## [Unreleased]

### Added
- Proxy Manager 2.0 (title-screen button next to Alt Manager): add, edit and
  remove SOCKS5 / SOCKS4 / HTTP proxies with optional authentication, paste
  proxy URLs or import `host:port:user:pass` / URL lists, and import a
  subscription URL. Per-proxy Minecraft server-list ping (`MOTD`, version,
  players, latency) plus TCP checks against a configurable target, Ping All
  button, automatic mode (lowest-latency healthy proxy), fallback retry to
  the next proxy / direct when a route fails, and host routing rules
  (DIRECT or pinned proxy). Game connections and server-list pings tunnel
  through the resolved route; entries and settings persist in
  `llwvm/proxies.json`
- Alt Manager: sort accounts by recent/A-Z, bind a proxy per account (shown
  as a cycling chip on each row), and resolve account proxies automatically
  on connect
- Server Profiles: map server hosts to module configs; profile applied on
  join with bulk-toggle notification suppression, managed in the ClickGUI
  PROFILES tab (`llwvm/server_profiles.json`)
- Theming: dark/light modes, accent presets (Brass, Sage, Terracotta,
  Cobalt, Slate), custom accent hex and `llwvm/theme.json` export/import,
  applied across ClickGUI, HUD, Alt Manager, Proxy Manager and title screen
  buttons
- Ctrl+K command palette: fuzzy search over screens, modules, configs,
  accounts, proxies, themes and tools
- Quick account switcher overlay (default key F6, rebindable in
  `llwvm/ui.json`) with arrow/Enter navigation and proxy/expiry badges
- HUD: Theme sync, editor snapping guides (screen center/edges and nearby
  widgets) and a Grim / Bypass Lab status widget
- Notification history screen (title-screen button) recording all client
  notifications; Ctrl+K palette also opens it
- Grim tools: passive Grim Feedback overlay (flags position corrections,
  setbacks and velocity changes, attributed to active modules), and a
  Bypass Lab with scripted in-game Speed / LongJump / KillAura scenarios
  and pass/fail reporting, managed in the ClickGUI TOOLS tab
- Stability: crash guard (`llwvm/session.json`) that detects unclean exits,
  backs up configs to `llwvm/backups/crash-<timestamp>/` and disables the
  config active at crash time; auto-reconnect after unexpected disconnects
  (3s delay, 3 attempts, Esc cancels, toggle in `llwvm/ui.json`); keybind
  conflict detector in the TOOLS tab
- Online configs tab in the ClickGUI (list, download and load community configs)
- Config preview in the Online tab: shows last-updated date and module count
  for already-downloaded configs
- Favorite modules: middle-click a module row to pin it; favorites sort to
  the top of their column and persist in `llwvm/ui.json`
- Fuzzy module search in the ClickGUI
- TargetHUD: sits beside the target (flips side near screen edges), glass
  panel, fixed skin-head uploads via the skin manager, and a red glow with
  hit particles when the target takes damage
- ArrayList: sorted longest rendered label to shortest, contiguous rows
  merged into one connected glass block (no gaps or rectangular blur layer)
- ESP render module: player boxes with dark outlines, optional blur or
  liquid-glass box fill, health bar with scale and gradient options,
  AntiBot filtering, self render in third person and glowing outlines
- OpSec module (Player): ported anti-fingerprinting protection — spoofs the
  client brand and Fabric payload channels (vanilla or whitelisted mod mode),
  blocks inbound mod-channel probes at decode/dispatch, protects translation
  and keybind probes, isolates and filters server resource packs, blocks local
  resource-pack URLs, strips mod-owned shaders, disables telemetry and can
  disable chat signing
- Restored bundled ViaFabricPlus 5.2.0 (JiJ) for older server versions
- KillAura Grim autoblock: block refresh moved before swing/attack
  (PacketOrderB-legal), no slot packet, predicted use sequence
- Speed Burst: duty-cycle fix (burst/recover phases, ping-scaled budget)
- Speed "Burst" mode: ~10 bps via GrimAC Timer-balance duty-cycled burst
  (Target BPS setting), prediction-exact sprint bhop at raised tick rate
- LongJump "OldGrim" mode: the previous packet-spam + timer technique,
  kept alongside the offset-budget Grim mode
- Speed "Grim" lowhop mode (prediction-exact sprint bhop) and a rewritten
  LongJump "Grim" mode: per-tick horizontal velocity boost within GrimAC
  OffsetHandler advantage budget (no packet spam, no timer abuse)
- NoSlow Grim sword-bypass: while KillAura holds a sword block, client
  item-use slowdown is fully cancelled (no packets, no slot changes);
  GrimAC never expects slowdown for swords on modern clients anyway
- NoSlow "Flicker" Grim mode: per-tick use + RELEASE_USE_ITEM before the
  flying packet clears GrimAC's slowed-by-using state, so its prediction
  expects full speed (shield only; bow/drink use would be cancelled)
- KillAura "Grim" full autoblock mode: block held between attacks and
  through the hit (1.8-full style) using GrimAC PacketOrderJ/M/Post-legal
  ordering (interact -> use), refreshed after every attack. Sword blocks
  do not trigger GrimAC MultiActionsA/E: GrimAC's ItemBehaviour.canUse
  rejects swords on modern clients, so its slowed-by-using state (which
  those checks require) is never set
- Timer "Grim Negative" mode: spends only part of GrimAC NegativeTimer's
  1200ms clock-drift allowance slowing ticks in the knockback window,
  budget refills on near-still movement (mirrors GrimAC's own reset)
- GitHub Actions CI (build on every push/PR) and tag-triggered releases
- Alt Manager: Microsoft device-code login, session/cookie import, token
  expiry checks

- Grim Fly / Grim Speed resync: silent START_FALL_FLYING and spoofed position packets are now
  emitted after LocalPlayer.sendChanges(), so no entity-action packet trails the tick movement
  packet and Grim 2.3.75 Post no longer flags; resync transactions are accepted as soon as the
  held teleport and its follow-up ping arrive instead of waiting for three pings, so the speed
  boost commits every cycle and the player moves forward
- Grim Speed dev module now defaults to Grim Resync (ground-speed style, hover off by default)
- KillAura: new "Grim Reach" toggle (on by default) and "Grim Reach Range" slider (default 3.0m,
  up to 6.0m) that raises target/attack reach; works with Grim's 3.0 attack-range threshold and
  vanilla's 6.0 server-side attack range window
- Grim Speed "Grim" lowhop: removed the absolute 1.0 block/tick (20 bps) strafe injection
  that desynced Grim's prediction; sprint is only re-enabled on real forward input and hops
  happen on the exact ground tick, so velocity stays prediction-exact

- ClickGUI: search now has an inline × clear action and an ACTIVE chip that filters to enabled
  modules only (shows the live match count), while the existing category chips/fuzzy search
  stay in place
- HUD ArrayList: new per-row slide/fade animations for toggles, animated row widths, and new
  options in the HUD tab (panel style Glass/Flat/Outline with alpha control, sort by
  length/alphabet/category, optional tags and category color bars)
- Proxy Manager: searchable proxy list with multi-key filtering (host/port/type/auth), a
  List/Latency/Host sort cycle, filtered/total counts and a proper no-matches state
- Alt Manager: account search now offers an inline × clear button and truncates text to fit
### Fixed
- JVM crash (SIGSEGV) when NanoVG Vulkan texture callbacks delivered bogus
  pointers: addresses are now validated before GPU upload

[Unreleased]: https://github.com/Denizwsa/llwvm-client/compare/main...HEAD
