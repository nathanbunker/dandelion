# Dandelion setup on Windows: complete instructions

Do the parts in order. Parts 1-3 get you a working account with an agent connected. Part 4 adds
the Start/Resume buttons and the session commands.

**Keys:** never paste a key into an agent chat, a file in this folder, or a config file.
- The MCP key goes in a user environment variable.
- The launcher key goes into `keys.py`, which reads it without echoing it and stores it encrypted
  for your Windows account (DPAPI).

## Part 1: Prerequisites

1. **Python 3.12 or later from python.org** (not the Microsoft Store version: the Store version
   redirects `%LOCALAPPDATA%`, which the kit depends on). In the installer, tick
   "Add python.exe to PATH". Check with `python --version` in a new PowerShell window.
2. **Node.js LTS** (for npm).
3. **Claude Code and Codex, both installed globally with npm.** The kit's installer looks for both
   at the npm global path and stops if either is missing, even if you only plan to use one:
   ```powershell
   npm install -g @anthropic-ai/claude-code @openai/codex
   ```
   Sign in to each once (`claude`, then `codex`). Codex must be 0.173 or later for its hooks.
4. **Windows Terminal.** It comes with Windows 11; check that `wt` runs.
5. **A desktop browser on Windows** (Chrome or Edge) for Dandelion.

## Part 2: Account

1. Go to https://dandelion-daily.org and choose to register. Enter your name and email.
2. Open the magic link from the email and finish registration (time zone: `America/Phoenix`).
3. Look around: Settings, Plan Ahead, and the Focus page. Create one or two real projects and a
   few actions so there's something to work with.

## Part 3: Connect your agent (MCP)

Dandelion runs its own MCP server at `https://dandelion-daily.org/api/v1/mcp`. Each request
carries an `X-Api-Key` header.

1. **Create a key.**
   1. In Dandelion, go to **Settings → Web API Client Keys**.
   2. Enter an agent name (`claude-code`), leave the workspace blank, and click Create API Key.
   3. Make a second key named `codex` if you use both. A separate key per client lets you tell
      them apart in the change log and revoke one alone.
2. **Store the key in a user environment variable** (the window shows nothing; the key never
   appears in a file):
   ```powershell
   $k = Read-Host "Dandelion MCP key" -AsSecureString
   [Environment]::SetEnvironmentVariable("DANDELION_MCP_API_KEY",
       [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($k)), "User")
   ```
   Close and reopen PowerShell. Sessions that are already open don't see the variable.
3. **Connect Claude Code** (user scope, so it works in every folder). Use single quotes so the
   variable name is stored, not its value:
   ```powershell
   claude mcp add --transport http dandelion https://dandelion-daily.org/api/v1/mcp --header 'X-Api-Key: ${DANDELION_MCP_API_KEY}' --scope user
   ```
   Check it: `claude mcp list` should show `dandelion` connected.
4. **Connect Codex.** Add this to `%USERPROFILE%\.codex\config.toml`:
   ```toml
   [mcp_servers.dandelion]
   url = "https://dandelion-daily.org/api/v1/mcp"
   env_http_headers = { "X-Api-Key" = "DANDELION_MCP_API_KEY" }
   ```
   (With two keys, store the second in its own variable, such as `DANDELION_MCP_API_KEY_CODEX`,
   and name that variable here.)
5. **Test it.** In a new session, ask: "List my Dandelion projects" and "What's planned for today
   in Dandelion?"

## Part 4: Agent sessions (Start, Resume, /bail /park /close-out)

### 4.1 Install the kit

1. Extract `dandelion-sessions.zip` into a permanent place, such as `C:\tools`. It holds one
   folder, `dandelion-sessions`, so you get `C:\tools\dandelion-sessions`. Updates and undo run from there. **Don't edit any file in it:**
   the installer checks every file against `MANIFEST.sha256` and refuses if one changed. (The
   kit's own README.md describes Nathan's PC; this file supersedes it for you.)
2. Install, for production:
   ```powershell
   cd C:\tools\dandelion-sessions
   .\install.ps1 --runner-profile prod
   ```
   It works only for your Windows user and backs up everything it touches to
   `%LOCALAPPDATA%\Dandelion\backups\`. It:
   - copies the scripts to `%LOCALAPPDATA%\Dandelion\bin`
   - writes `%LOCALAPPDATA%\Dandelion\config\config.json`
   - registers the `dandelion:` link handler
   - merges hooks into `~\.claude\settings.json` and `~\.codex\hooks.json` (your existing hooks stay)
   - installs `/bail` `/park` `/close-out` for Claude Code and the `dandelion-*` skills for Codex
   - creates a scheduled task, "Dandelion Agent Runner", **disabled**. Leave it disabled (see 4.6).

### 4.2 Point the folder roots at your folders

A Dandelion project stores its folder as a root name plus a relative path, such as
`dev:stepintocdsi`, never as a full path. The server knows four root names: `dev`, `brain`,
`dropbox`, `aira`. Your PC decides where each one points.

1. Open `%LOCALAPPDATA%\Dandelion\config\config.json` and edit two things:
   - `"timeZone": "America/Phoenix"`
   - `"roots"`: point each one at your own folder:
     - `dev`: where your repositories live, such as `C:\dev`
     - `brain`: a notes folder for your agents (optional, see 4.7)
     - `dropbox`: your Dropbox folder
     - `aira`: your AIRA Dropbox folder (the template's path ends in Nathan's name; change it).

     A root you won't use can stay as it is. No project will name it.
2. Run `.\install.ps1 --runner-profile prod` again. It keeps your edits and records where each
   root really points (`rootTargets`). The handler refuses any folder that would lead outside its
   root.

Rerun the install whenever you change a root.

### 4.3 Launcher key

1. In Dandelion, go to **Settings → Agent settings → PC keys** and click **Create launcher key**.
   Copy it; it's shown once.
2. Store it:
   ```powershell
   python keys.py set --profile prod --kind launcher
   ```
   Paste the key at the hidden prompt. `python keys.py status` should list `prod-launcher`.

The launcher key only lets the link handler and the session commands act on the action a session
was started for. It can't use the MCP. (Skip the runner key; it's for unattended runs.)

### 4.4 Browser and agent settings

On **Settings → Agent settings**:
1. Under **Launcher buttons on this computer**, tick **Show launcher buttons in this browser**.
   The setting lives in this browser only, so tick it again in any other browser you use.
2. Under **Agents**, choose the **Default agent for Start and New** (Claude Code or Codex), and a
   model if you want one.

### 4.5 First session

1. Give a project a folder: open the project, **Edit**, and set its primary folder: root `dev`,
   path `stepintocdsi` (stored as `dev:stepintocdsi`). A bare root (`dev:` alone) is refused.
   Until a project has a folder, its buttons stay greyed out ("Set a primary folder on the
   project first").
2. Write an action in that project whose notes are a real brief (what to do, where things are).
3. Open it on the Focus page and click **Start Claude Code** (or **Start Codex**). The arrow next
   to it holds the other agent and a blank **New** session. **Folder** and **Terminal** open the
   project folder without an agent. The first time, the browser asks whether to open `dandelion`
   links: allow it for dandelion-daily.org.
   - Windows Terminal opens in the project folder, titled `#<id> · <project>`.
   - The agent starts with the action's brief.
4. Check the Agent bar on the Focus page. Within about 10 seconds it shows the session as
   **Working**, and as **Needs you** when the agent stops to ask you something.
5. End with `/bail`, `/park` or `/close-out` (in Codex: the `dandelion-bail`, `dandelion-park` and
   `dandelion-close-out` skills). Close the window and click **Resume** on the action: the same
   conversation comes back.

**Codex, once:**
- After installing (and after any kit update), open Codex, run `/hooks` and trust the Dandelion
  hooks. Until you do, Codex sessions start but don't link to their action, so Resume doesn't
  appear.
- The first Codex session in each new folder asks "Trust this folder?".

### 4.6 What to leave alone

- **The scheduled runner** does unattended agent work overnight, such as Nathan's "Prepare my
  workday", which reads his Outlook calendar. It needs a runner key and workloads set up for your
  own calendar. Leave the task disabled until you want that.
- The **Gmail workload** is disabled and unfinished.
- The `local` profile in config.json is for a developer's local server. Ignore it.

### 4.7 Optional: a notes folder for your agents

Nathan keeps an `AGENTS.md` and project notes under `C:\brain` (the `brain` root) and points his
global agent instructions at it. Your agents then know who you are, your projects, people and
conventions in every session. A folder of plain Markdown, synced the way you like, is all it
takes. Start with a copy of this folder's `AGENTS.md` and grow it.

## Updating, undoing, troubleshooting

- **Update:** unzip the new kit over the old folder, then `.\install.ps1 --runner-profile prod`.
- **Remove:** `.\undo.ps1` (keeps keys, config and logs) or `.\undo.ps1 --purge`.
- **Logs:** `%LOCALAPPDATA%\Dandelion\logs\` (`handler.log`, `hook.log`). Keys are never written
  to them.

| Problem | Likely cause |
|---|---|
| Install says "Not found: …claude.exe" or "…codex.exe" | One of the two wasn't installed with `npm install -g` (Part 1.3). |
| Install refuses: a file differs from MANIFEST | A file in the kit folder was edited. Unzip again. |
| No Start button | The launcher box isn't ticked in this browser (4.4). |
| Start greyed out | The project has no primary folder (4.5). |
| "Click the button again" | Launch links last 5 minutes and work once. Click Start again. |
| Folder refused | The project's root isn't mapped in config.json, or the path leads outside it (4.2). |
| Agent bar never shows the session | Claude: the hooks weren't merged (rerun install). Codex: `/hooks` not trusted yet. |
| MCP tools missing | The environment variable was set after the terminal opened. Open a new one. |
| A key leaked or a PC is gone | Revoke it in Settings (Web API Client Keys, or Agent settings → PC keys). |
