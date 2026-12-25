# My Coder fork backlog

Findings from the 2026-12-23 audit and implementation pass. Tracked here because this repository
has issues disabled. Work items are grouped by area; file paths are relative to the repo root.

## 1. UI redesign (source: docs/eta_ui_guide/)

State per PROGRESS.md: phases 0, 2, 3 complete; phases 1, 4-7 "awaiting (re)test";
phase 8 (settings) 8.0-8.4 implemented, 8.5-8.11 + alpha items awaiting compilation and phone
review; ~15 side-tracks pending the same.

### Verified code findings (top 10)
1. Only ~57 of 194 settings files use the shared `SettingsCardRow`/`SettingsRows`; ~106 raw
   `AlertDialog(` calls (`ui/settings/system/GlobalContextScreen.kt:130`, `GitHubScreen.kt:137`,
   `GitLabScreen.kt:303`, `NetcapSettingsScreen.kt`, `ReaScreen.kt`, `TroubleshootScreen.kt`,
   `AgentHistoryScreen.kt` and more)
2. 18 distinct hardcoded corner radii: `RoundedCornerShape(10.dp)` x229, `8.dp` x171, `12.dp` x169
   vs `SettingsCorner = 16.dp` (`settings/components/SettingsCards.kt:23`) and the chat composer's 24 dp
3. ~110 raw `fontSize =` literals across `ui/` (13/11/12/13.5 sp dominate) vs the shared scale in
   `theme/ChatType.kt:55-60`
4. FIXED (beta.12): AttentionBanner now uses AppColors.warning/success
5. `claude/ClaudeChatControls.kt:103-107` hardcoded plan-group accents in the model menu
6. PARTIALLY FIXED (beta.12): the overlay/panel glass is now theme-derived (pure-black gets black
   glass, Monet hues come through); the phase accents (Cyan/Violet/Green) stay fixed by design
7. Recording/live indicators bypass the theme: `components/MarkdownContent.kt:1707,1807`,
   `browser/BrowserScreen.kt:1831,1840`, `components/FloatingVideoPlayerOverlay.kt:99,139,182,277`
8. `components/ComposerEditor.kt:87` hardcoded light-fill hack when `surfaceContainer == surface`
9. Duplicated palettes: `privatespace/SpaceCommon.kt:249-255,377-379`;
   `teams/MemberFace.kt:37-52` + `teams/TeamsIcon.kt:16` (same amber twice)
10. Old-theme retirement pending (guide: "deprecate the entire old theme system"):
    `theme/AppTheme.kt:688-689` fallbacks; `files/FileExplorer.kt:619` still builds its header from
    `chatPartBackground()` instead of the shared `components/ToolHeader.kt`; `ui/notes`, mini apps
    and onboarding still consume legacy `ModernUi`/theme paths

### Order of work
1. Install the built beta APK and phone-test the already-written redesign phases (they compile
   for the first time in the 2026-12-23 builds)
2. Introduce shared radius/type tokens; migrate the hot screens
3. Migrate remaining settings files to `SettingsCards`/`SettingsSheet`
4. Retire the legacy theme paths

## 2. Platform: deferred extension/runtime improvements

Implemented on 2026-12-23 (see extension-host.mjs + extension_docs/antigem-api.md):
helper/daemon lifecycle, `chrome.antigem.fetch()` (SSRF-pinned), manifest `data_files`,
MCP server-id normalization.

Remaining:
- [ ] PDF text extraction primitive for extension workers (needs a bundled parser)
- [ ] "Enable for all agents" MCP toggle (per-agent attachment is by design; a global auto-attach
      touches every agent's config writer)
- [ ] `LocalChatStore.list()` metadata index — it JSON-decodes every chat's full history to build
      the chat list (LocalChatStore.kt:50); O(all history) per drawer refresh
- [ ] Browser tab count is uncapped (preview scale is already RAM-adaptive; BrowserSessionManager.kt:144,191)
- [ ] Downloads/My Coder timestamped filenames accumulate (ImageDownloadHelper, ArtifactDownloadHelper,
      ConversationExport/ShareHelper)
- [ ] Helper lifecycle hardening: kill the child's whole process group (currently single child,
      SIGTERM then SIGKILL; grandchildren may survive)

## 3. Branding: drawn assets that still say AntiGem

All text strings are rebranded. These are vector/drawn assets needing design work:
- [ ] Launcher icon: `res/drawable/ic_launcher_foreground.xml` ("Prism" cut-gem vector) + background;
      also used by home-screen widgets and the Terminal/Interceptor launcher entries
- [ ] Splash wordmark: `res/drawable/splash_wordmark.xml` draws "AntiGem" lettering on the start
      screen (Android 12+)
- [ ] Optional: notification small icon (`res/drawable-*/ic_notif_antigem.png`), legacy PNG mipicons
      (`res/mipmap-*/ic_launcher.png`, Android 7)

## 4. Build profile

Releases build one APK: arm64, unrooted (x86_64 and chroot variants removed from
`.github/workflows/release.yml`). Restore those build lines from git history if that changes.

## 5. Linux environment: Kali NetHunter Rootless (planned)

Add NetHunter Rootless as a second distribution next to the official Termux bootstrap
(`SourceKind.OFFICIAL | ZIP` today, `LinuxSetup.kt:126`):

- [ ] New `SourceKind.NETHUNTER` → download the official NetHunter rootless rootfs
      (icon: `images/kali-nethunter-rootless` from the offsec packaging; ARM64 build) and extract
      it proot-distro style into `var/lib/proot-distro/containers/<nethunter>/rootfs` so REA's
      rootfs helpers keep working
- [ ] Login shell: `proot` with the NetHunter defaults (termux-exec, /sdcard bind, Kali sources)
- [ ] REA compatibility: `rea-setup.sh` must detect Kali (apt sources differ; some package names
      differ — openjdk-21 exists in Kali, but pin explicitly) — the setup script lives in the
      upstream `antigem/antigem_plugins` repo, coordinate there
- [ ] Note: NetHunter rootless is still proot — the same translation overhead as Ubuntu. It fixes
      dependency breakage vs Ubuntu, not the CPU cost of proot itself.

## 6. REA installs: drop the Ubuntu apt dependency (upstream)

`ReaManager` downloads setup files from `antigem/antigem_plugins@main`
(`rea/skills/rea/scripts/rea-setup.sh`), which installs JAVA/NODE/JADX/APKTOOL via the
container's apt. Ubuntu's repos are old and pull many generic packages, and the container's
daemons + proot translation keep the CPU busy. Fix belongs in that repo:

- [ ] JAVA: download a Temurin JRE tarball (arm64) directly instead of `apt install openjdk-21`
- [ ] NODE: already nvm-based (good)
- [ ] JADX: ship the release zip (jadx-headless-mcp jar is already downloaded directly)
- [ ] APKTOOL: already the official jar (good) — only the framework install uses apt paths
- [ ] Disable container services/cron in the proot image entrypoint so nothing keeps the CPU awake

## 7. Private Space retired (beta.14+)

Removed from the pinnable/overview pages; the code stays dormant and encrypted data on disk is
untouched (a user on an old build can still read it). Full code removal is a later, dedicated pass
(it threads through AppViewMode, MainActivity routing, the switcher and PageOverview).
Rationale: a third-party in-app vault is the risky trust path; users keep secrets in system-backed
storage (credential manager, password manager) instead.
