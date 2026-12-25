# AntiGem changelog

Every change in every AntiGem release, newest first. Prereleases are marked *alpha* or *beta*.
This file is made from the history of `version.json` by `scripts/changelog_history.py` after each release: don't
edit it by hand.

For what the app can do today, see the [README](README.md) and the [docs](https://antigem.github.io/docs/). The whole
documentation as one text file, for AI tools: [llms-full.txt](https://antigem.github.io/llms-full.txt).

## 3.0.0-beta.14 (beta)

1. Settings home is color-coded by meaning instead of one blue for everything: appearance and extensions use the theme's tertiary hue, My Agent its cyan, Teams its amber, terminal green, notifications and recovery amber/red, developer red, connections and device tools their own hues — every color still comes from your theme, so a custom theme recolors the whole list

## 3.0.0-beta.13 (beta) · 2026-12-25

1. Manage agents now shows each agent's live status under its row — including your custom OpenAI-compatible providers by name (OpenCode: “Custom: …”), so the provider you configured is finally visible there

## 3.0.0-beta.12 (beta) · 2026-12-25

1. Appearance polish from the UI audit: the My Agent orb and panel glass now follow your theme — pure-black themes get black glass, Monet and Eta hues come through (light themes keep the dark HUD, which floats over other apps); the attention banner uses the theme's warning/success colors instead of fixed hex values; the Teams “can't work” badge reuses the shared Teams accent

## 3.0.0-beta.11 (beta) · 2026-12-25

1. My Agent can schedule work by itself: jarvis_schedule_create / list / remove / toggle — “check the build every 30 minutes” or a daily review at a fixed time. When a task comes due it arrives as a message and the agent does the work and reports; tasks survive restarts and pause/resume
2. NVIDIA NIM (integrate.api.nvidia.com) made cheaper and steadier: a search over a stored index now reuses the saved vectors instead of re-embedding every passage (one query call instead of hundreds), repeated queries hit an embedding cache, and rate limits are retried honoring Retry-After with jittered backoff
3. Search provider: results are cached for 5 minutes, duplicate URLs are dropped, and 429s honor Retry-After

## 3.0.0-beta.10 (beta) · 2026-12-25

1. Bulk delete chats: long-press a chat → “Select chats”, tap rows to select any number (a bar at the top shows the count, with Select all), then “Delete N” — one confirm deletes them all, each unpinned first like a single delete

## 3.0.0-beta.9 (beta) · 2026-12-24

1. Standing instructions are now also delivered as a <system_instructions> XML block (marked binding, with a scope) next to the readable text, so agents can parse the rules as data — in chats, My Agent chats, task chats and every-message context
2. Outdated naming cleaned out of the app-context docs and comments (My Agent naming throughout)

## 3.0.0-beta.8 (beta) · 2026-12-24

1. Your standing instructions now reach every agent as system policy — introduced as “System standing instructions” with binding language — so agents follow them instead of weighing them as optional preferences (chats, My Agent chats and the task chats it starts)

## 3.0.0-beta.7 (beta) · 2026-12-24

1. Jarvis is now My Agent — an autonomous agent that reacts to your work by itself: long commands finishing in your chats, installs, approvals and its own delegated tasks reach it as events, and it decides whether to report, follow up or stay quiet. Everything user-visible is renamed; voice stays as an option and the jarvis_mcp protocol name is unchanged
2. The hidden context blocks around your standing instructions are tagged mycoder-expansion now; the old antigem tag is still recognized in old chats and on the PC bridge

## 3.0.0-beta.6 (beta) · 2026-12-24

1. Running commands show their full text and read “Running” / “Still running” instead of “Foreground” / “Background”, so a build never looks like it silently disappeared. Agents now keep builds and installs in the foreground so progress streams into the chat
2. Fixed browser extensions falsely reporting Node.js as not installed when node came from nvm: the plugin host now finds nvm installs and puts their bin directory on PATH

## 3.0.0-beta.5 (beta) · 2026-12-24

1. Tool calls show the complete command instead of cutting it off after one line, and successful calls are green while failed ones are red
2. Rich Markdown viewer with GitHub-style rendering and per-language syntax highlighting in code and files
3. File lists are easier to read: larger icons and text with wider spacing
4. Terminal: polished extra-keys bar and theme-aware colors on light themes
5. Added NVIDIA NIM decision and embedding models plus a custom search provider (SearxNG, Brave or custom JSON), each with ready-made agent tools
6. Extension platform gained agent-facing tools, a SSRF-pinned network fetch and several lifecycle fixes (alarms, aborts, concurrent loads)
7. API providers retry transient failures, and Linux installs detect stalls and fail with a clear error instead of hanging silently
8. Account section shows your GitHub profile, and standing instructions reaching the agent are attributed to the system, not the user
9. Releases ship a single arm64 APK; the chroot and x86_64 variants are gone

## 3.0.0-beta.4 (beta) · 2026-12-22

1. Added a customizable bottom navigation bar. Pin and reorder your favorite pages in Settings → Chat & navigation → Bottom navigation
2. Fixed a database version mismatch that could prevent Teams from opening after an update. Your existing chats and team data are preserved
3. Network Interceptor now checks its engine at startup and automatically repairs it if a terminal package update replaced it

## 3.0.0-alpha.2 (alpha) · 2026-12-25

1. Added more options to Settings. The update is still in progress.

## 2.0.9 · 2026-12-25

1. This is the final update for AntiGem v2: development is now shifting to AntiGem v3 (alpha testing starting soon), and the next update will go straight to v3
2. Queue follow-up messages while any agent is replying. Edit, reorder or remove messages, pause the queue, or send each one manually
3. In Settings → Agents → Message queue, choose how long to wait before sending the next message and whether to keep queued messages and attachments after a restart. Restored queues start paused for review
4. Use Read aloud on a chat reply or selected text. Pause, resume, stop, or change the playback speed from 0.5× to 2×
5. The full-screen reader highlights the current sentence and word as it reads. Tap a sentence to jump to it, skip to the previous or next sentence, or turn auto-scroll off
6. Redesigned group and team chats. They now appear alongside other conversations in the sidebar, and the sidebar and New Chat offer shortcuts to start a group, message a member, or open Teams Hub
7. Teams members can now look up older decisions and exact messages in chats they have access to, including earlier DMs after a fresh start. They can also check their own work history and read the messages around a match
8. One-to-one Teams chats now use the agent and model you choose in New Chat. Group chats and tasks keep each member's configured agent and model, and changing a member's model or provider takes effect on their next reply in an existing chat
9. Your first message and a working indicator now appear while a Teams DM opens, group chats have more space around the text you type, picking an @mention places the cursor after the name and a space, and Teams overflow menus open next to their buttons
10. Built-in browser now supports file uploads with the system file picker (single and multiple files, accept-type filtering, and camera capture). Toggle it anytime under File uploads in the browser menu; the menu button now uses a three-line menu icon
11. Plain web links in chat are now tappable. Choose AntiGem's built-in browser or your phone's default browser and optionally remember your choice. Change it in Settings → Appearance → Open chat links in
12. Added a draggable button that opens the live Virtual screen preview while the display is running. Minimize the preview to return to the button
13. Preview and choose a custom font in Settings → Terminal. The terminal also reads ~/.termux/font.ttf and uses ~/.termux/colors.properties when Use app theme is off
14. Fixed accidental Page Up and Page Down presses when swiping across the terminal's extra keys to the text input page. The sessions drawer now has one Settings button, and you can hide the left-edge marker in Settings → Terminal → Show drawer swipe hint
15. Uninstall the CLI for Antigravity, Claude Code, Codex, OpenCode, or DeepSeek Harness from that agent's settings to free up storage. AntiGem keeps your chats, settings, and saved logins unless you choose to delete them too
16. Agent logos now appear in New Chat, Settings, onboarding, and the Sessions drawer (with icon filters), and Jarvis is available in the New Chat agent picker
17. Unsent New Chat drafts are now preserved when switching conversations, and the chat input card is slightly translucent when a theme wallpaper is active
18. Added a 0+ option for tool call grouping (previously 1+), and refreshed the token usage pill with a borderless look, softer colors, and exact cache counts for input, output, cache hits, cost, and model name
19. Jump-to-bottom button (↓) in chats now sits on the bottom-right by default with a translucent look, gently fades after 1s while you read, brightens as you scroll, and stays at full contrast with TalkBack on. Customize its position, edge distance, height above the input box, background/idle opacity, and fade delay with a live preview in Settings → Appearance → Jump to Bottom Button
20. Floating switcher and page overview settings are now in Settings → Appearance → Navigation pills. The switcher has a sparkles icon by default, an optional resizable right-edge handle you can drag up or down, and long-press to lock or unlock its position (with adjustable hold duration and panel lock button)
21. Added a configurable Response timeout setting under Providers for OpenCode, Claude Code, Codex, and DeepSeek Harness (with quick presets, custom duration, and per-provider overrides)
22. Fixed model thinking and reasoning effort controls across Codex, Claude Code, DeepSeek Harness, and OpenCode, including custom provider reasoning effort levels in OpenCode
23. OpenCode now loads its models automatically even when you use another agent by default, applies model and provider switches before the next message (including after a rate-limit error), and lets you name or rename connected provider accounts under Custom providers
24. Codex and Claude Code now show when a custom API is configured. If your selected model requires sign-in, New Chat offers configured API models and keeps your draft. Codex also shows when you're using an OpenAI API key and offers Switch to ChatGPT in Account & CLI
25. You can open the model picker and check usage during a reply, then switch models once the reply finishes or you stop it. Fixed idle chats showing a reply in progress after switching conversations in OpenCode, Codex, or DeepSeek Harness
26. Antigravity now refreshes its model list and quotas on account switch, clears stale quotas on sign-out, lets you retry sign-in cleanly after canceling the browser prompt, and adds an optional Disable AGY telemetry uploads setting for metered connections
27. If you skipped Linux setup during onboarding, Antigravity chat now offers to install the bootstrap. On devices without local setup support, it offers a shortcut to Connect to PC
28. The floating pet now comes back after Android closes AntiGem or you swipe the app out of Recents, and opens the floating chat properly. With Always enabled, it also returns after a reboot; choosing Exit hides it until you reopen AntiGem
29. Fixed a startup crash and an issue that prevented agents from starting when you opened AntiGem through a floating chat
30. Fixed crashes that could happen when AntiGem ran out of memory while loading long Antigravity chats, displaying large images or using the browser
31. Chats now load smaller image previews in the background so scrolling stays responsive. Antigravity shows previews of long notices and task results and frees memory when a reply finishes
32. Agent Memory now skips unchanged history and saves only new exchanges. Fixed duplicate saves and cases where an older copy could overwrite newer messages
33. Fixed missing prompts in OpenCode and brief flashes of the previous conversation when starting a new chat
34. MCP servers using an outdated device ID now show a warning, and editing and saving the server updates it to this phone's current device ID
35. Menus and dialogs now follow the layout direction of your chosen app language even when your phone uses a different direction. Fixed crashes in cloud previews and mini apps in some languages
36. Fixed Android foreground service startup crashes affecting the terminal, ADB, Jarvis, Network Interceptor, and voice calls, as well as startup crashes on some Android WebView versions, during beta update initialization, and when the Teams database fails to open (with a new Retry button on the Teams page)
37. Added file picker fallbacks for chat attachments, browser uploads, and imports (with a message if no picker can open), and fixed crashes when installing or updating AntiGem plugins from ZIP files on devices without a file picker
38. Fixed an error when the connection to the agent bridge closed while a request was finishing
39. Security hardening: prevented git argument injection and diff path traversal in the bridge, added size limits and staged extraction for archive installs and conversation restores, and updated the bridge and netcap Go toolchain to 1.26.12
