## Exploration: Focused Action as a Windows desktop app

Status: **Decided 2026-12-01: start with option A (installed web app).** Started from action 798667.

### Decision (Nathan, 2026-12-01)

The real annoyance: two Chrome windows are open, one on a screen dedicated to time and Focus. That
window is always the last one touched, so every link opened anywhere lands as a new tab in it and
covers the working spot. As an installed app, the Focused page is no longer a Chrome window, so new
tabs go to the one remaining Chrome window on the other screen. The app window stays where it's left.

- **Not needed now:** always-on-top (keeping it on its own screen is enough), the PiP mini card,
  and hotkeys (clicking is fine; hotkeys are maybe later).
- Options B/C/D stay on file below in case integration needs come up later.
- Steps: install it today (works without code), then ship a small `manifest.json` so it installs
  with the Dandelion name and icon and opens straight to Focus.

### The idea, in Nathan's words

> I want to think about turning the FocusedServlet page into a desktop app. On my Windows machine I
> use the FocusedServlet and want a more interactive and dedicated experience with it. If I run it
> today in Chrome and I open a window it opens it up on that window and obscures my dashboard. I
> also want to have better integrations with other tools that might be better if I had a native app.

Two problems, then:

1. **Window problem.** The Focused page is a Chrome tab, so it shares a window (and a z-order) with
   everything else opened from Chrome. New links and windows land on top of it or replace it.
2. **Integration problem.** Some things a browser page can't do well: stay on top, answer a global
   hotkey, know you're idle, start local tools without a browser prompt, or show native
   notifications that have buttons.

### What the page is today (what any desktop version has to carry)

- Server-rendered HTML from `FocusedActionServlet` (~1,360 lines) and
  `focus/render/FocusedActionPageRenderer.java` (~2,500 lines, mostly inline JS). There are no
  client-side frameworks. Most actions are `fetch` POSTs followed by `window.location.href = ...`
  reloads.
- Timers on the page: the clock every 60s, the meeting card every 1s, the day bar every 30s. There
  are no server pushes (no WebSocket or SSE).
- Meeting **Join** links open with `target="_blank"`. Today they open as Chrome tabs, which is part
  of the window problem.
- Login is a servlet session cookie with a 7-day `session-timeout` (`web.xml`).
- **Local integration already exists.** Launch buttons ask the server for a one-time `dandelion:`
  URI (`handleIssueLaunch`, guarded by `X-Dandelion-Launch` plus `Sec-Fetch-Site: same-origin`).
  Windows passes the URI to `%LOCALAPPDATA%\Dandelion\bin\handler.py`, which redeems the nonce
  with the PC's launcher key and starts Claude/Codex or opens a folder. `runner.py`,
  `outlook_read.py` and `gmail_tool.py` live there too. **Any desktop option should reuse this
  local agent rather than replace it.**
- **The Android app (Sundial) is a separate track.** Its API (`/api/v1/devices/sign-in`,
  `/api/v1/personal/*`) is the native-client pattern if we ever want one here. Requirement G-2
  there says "native, not a wrapper". That requirement is for the phone and doesn't have to apply
  on the desktop.

### Options, lightest to heaviest

#### A. Installed web app (PWA) in Chrome or Edge

Chrome: ⋮ → *Cast, save and share* → *Install page as app*. Edge: *Apps* → *Install this site as
an app*. Today that works with no code. A small `manifest.json` (name, icons,
`start_url: FocusedActionServlet`, `display: standalone`) makes it a proper install.

- **Fixes the window problem.** The app gets its own window and taskbar icon, and Windows remembers
  its size and position. Links that leave it (Join links, `_blank`) open in the normal browser, not
  on top of it. Pin it to a second monitor or a FancyZones/Snap zone and it stays put.
- **Extras the browser allows:** a taskbar badge (Badging API, e.g. a count of overdue items),
  page notifications while it's open, and Window Controls Overlay for a compact title bar.
  **Document Picture-in-Picture** (Chrome/Edge 116+) can pop out an **always-on-top mini card**
  showing the current action, a timer and a Done button. That is the one always-on-top window a
  web page can make.
- **Effort:** about half a day. Add the manifest, icons and a `<link rel="manifest">`. The PiP mini
  card is about 1–2 days.
- **Limits:** no global hotkey, no idle or foreground-app detection, and no way to start local
  processes except through the existing `dandelion:` handler (which shows Chrome's "Open
  Dandelion?" prompt unless it's remembered). The PiP window closes when the main window reloads,
  and this page reloads after most actions. Fixing that means changing those reloads to in-place
  updates.

#### B. Thin native shell around the live page (WebView2)

A small Windows app hosts the same live `https://dandelion-daily.org/FocusedActionServlet` in an
embedded Edge (WebView2) and adds native features around it. There is still **one UI**: the page
stays server-rendered, so nothing drifts (see the shared-UI rule).

- Adds: **always on top / compact mode**, tray icon, **global hotkey** (e.g. Win+Shift+D for
  quick capture or to bring Focus forward), start at login, remembered monitor and position, and
  **native toast notifications with buttons** (Done, Snooze, Join). External links go to the
  default browser.
- Deeper integrations, through a narrow JS bridge that is enabled only for the Dandelion origin:
  - **Idle and away detection** (`GetLastInputInfo`): prompt "you were away 25 min, keep the timer
    running?". This feeds time tracking.
  - **Foreground app or window title**, opt-in. This could suggest which project you're on, or
    flag when you've drifted off the focused action.
  - **Start agents and folders directly** by calling the local launcher. The browser protocol
    prompt goes away, and the same nonce redeem flow keeps security unchanged.
  - Outlook/Teams presence ("in a meeting") from the existing `outlook_read.py`.
- **Tech choices:**
  - **.NET 8 + WinForms/WPF + WebView2:** smallest and most Windows-native, with first-class
    toasts and hotkeys. About a 2 MB app plus the WebView2 runtime that's already installed.
    **Recommended if we go this way.**
  - **Tauri 2 (Rust + WebView2):** small and cross-platform, but adds Rust to the stack.
  - **Electron:** a 100+ MB app that bundles Chromium. Most familiar, but heavy for a wrapper.
  - **JavaFX WebView:** stays in Java, but its WebKit is old and the page's JS/CSS may break.
    Not recommended.
- **Effort:** about 2–4 days for the shell (window, tray, hotkey, toasts, link routing), plus
  about 1–2 days per deep integration. Ongoing costs: code signing (or SmartScreen warnings), an
  update mechanism (even "check a version URL and download"), and one more build target.
- **Auth:** WebView2 keeps its own cookie store, so you sign in once in the app. The 7-day session
  then logs you out weekly. Fix that with a longer-lived "device" login like Sundial's
  `devices/sign-in`, or a remember-me cookie.
- **Security notes:** limit navigation to the Dandelion origin and expose the bridge only to it.
  Join links and other sites must never see the bridge. Keep the `isPageScriptPost` checks.

#### C. Hybrid: PWA window + a small tray agent

Option A for the window, plus a small tray program that grows out of the existing
`%LOCALAPPDATA%\Dandelion\bin` Python agent (e.g. `pystray` plus a hotkey library). The tray agent
owns the hotkey, idle detection and toasts, and talks to Dandelion through the launcher API it
already uses.

- Most of B's integrations with no new language and no embedded browser.
- Costs: two moving parts (window and agent) that don't share state directly. Python tray apps
  are less polished than .NET (toast buttons, startup, packaging).

#### D. Fully native client on the API

A native Windows UI that calls `/api/v1` the way Sundial does. It gives full control and offline
use, **but it's a second implementation of the Focused page**, which the shared-UI rule warns
against. The page also changes every release (5.19.x). **Not recommended** unless the desktop
needs offline use.

### Comparison

| | Own window | Always on top | Global hotkey | Idle / app detection | Native toasts | Local launch without prompt | One UI | Effort |
|---|---|---|---|---|---|---|---|---|
| A. PWA | ✓ | PiP mini card only | — | — | basic | — | ✓ | ½–2 days |
| B. WebView2 shell | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | 2–4 days + upkeep |
| C. PWA + tray agent | ✓ | PiP only | ✓ | ✓ | ✓ (Python) | ✓ | ✓ | 2–3 days |
| D. Native client | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✗ | weeks |

### Recommendation

1. **Now: try option A for a week.** Install the Focused page as an app in Chrome or Edge and put it
   on its own monitor or zone. Ship a proper `manifest.json` and icons (a small change, one
   release). This alone may solve the window problem.
2. **Then decide on the integrations.** Note which "I wish it could..." moments come up. If they're
   about **staying visible**, build the PiP mini card (A). If they're about **hotkeys, idle time or
   local tools**, build **B with .NET + WebView2**. B keeps one UI and reuses the existing launcher
   and local agent.
3. **Skip D** unless offline desktop use becomes a need.

### Open questions for Nathan

- In "opens it up on that window", is the problem new links or windows landing in the Focused
  window, or the Focused window covering the dashboard? Option A fixes both, but the answer changes
  whether the PiP mini card matters.
- Which integrations matter most: quick capture by hotkey, idle and away for time tracking,
  meeting reminders with Join, agent launch without the browser prompt, or something else?
- Is this desktop-only for you, or should it work for other Dandelion users too (that affects
  signing and updates)?

### Done in 5.19.2

- `src/main/webapp/manifest.json`: "Dandelion Focus", start `FocusedActionServlet`, scope `./` (all
  Dandelion pages stay in the app window), standalone.
- `app-icon-192.png` / `app-icon-512.png`: the favicon dandelion (cut from `docs/Favicon source.png`)
  set in a white circle with a thin grey ring, so it reads on light and dark taskbars.
- The Focused page head links the manifest and the favicons (it had no icon links before).
- After deploying, reinstall the app (or uninstall and install again) to pick up the new name and icon.
