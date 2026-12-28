# Changelog

All notable changes to LLWVM Client are documented here.
This project is in **alpha** — formats and features may change without notice.

## [Unreleased]

### Added
- Proxy Manager (title-screen button next to Alt Manager): add, edit and
  remove SOCKS5 / SOCKS4 / HTTP proxies with optional authentication, paste
  proxy URLs, switch the active route on/off, and test a proxy or all proxies
  against a configurable `host:port` target (latency or failure reason).
  Game connections and server-list pings tunnel through the active proxy;
  entries and settings persist in `llwvm/proxies.json`
- Online configs tab in the ClickGUI (list, download and load community configs)
- Config preview in the Online tab: shows last-updated date and module count
  for already-downloaded configs
- Favorite modules: middle-click a module row to pin it; favorites sort to
  the top of their column and persist in `llwvm/ui.json`
- Fuzzy module search in the ClickGUI
- Removed bundled ViaFabricPlus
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

### Fixed
- JVM crash (SIGSEGV) when NanoVG Vulkan texture callbacks delivered bogus
  pointers: addresses are now validated before GPU upload

[Unreleased]: https://github.com/Denizwsa/llwvm-client/compare/main...HEAD
