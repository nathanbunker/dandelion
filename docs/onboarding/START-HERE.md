# Dandelion Daily: start here

Dandelion Daily (https://dandelion-daily.org) is the work management system Nathan built and runs his
work and personal life in. This folder has everything you need to get the same setup: your own
account, your Claude Code or Codex agent connected to it, and agent sessions you start from the
Focus page with one click.

| File | For | What it covers |
|---|---|---|
| `START-HERE.md` | you | what Dandelion is and how Nathan uses it (this file) |
| `SETUP.md` | you and your agent | the complete install, start to finish (about an hour) |
| `AGENTS.md` | your agent | how to work with Dandelion: tools, rules, session commands |
| `dandelion-sessions.zip` | your PC | the session kit: link handler, hooks, /bail /park /close-out |
| `INTEROPHUB.md` | you and your agent | InteropHub, Nathan's hub for shared knowledge agents work from, and how it syncs with Dandelion (an idea to consider, not part of the setup) |

The fastest way in: unzip this folder somewhere, open Claude Code or Codex in it, and say
"Read START-HERE.md, AGENTS.md and SETUP.md, then walk me through SETUP.md." You'll type the keys
yourself; the agent never needs to see them.

## The ideas

**Projects and actions.** Everything is a project with next actions. An action is one concrete
step ("draft the reply to Ryan", "review PR 42"), with a type (Will, Will meet, Might, Waiting,
and so on), a day, an estimate and notes.

**Plan by days, not by the clock.** Each action belongs to a day and a bucket:
- **Committed:** must be done that day.
- **Will:** planned for the day.
- **Might:** if there's room. It doesn't count toward the day's load.

Each day has available minutes. When the planned estimates go over, something moves to a named
day. Within a bucket, order is by value. Meetings keep their start-time order. Nothing is placed
at a time of day.

**The Focus page** (`FocusedActionServlet`) is where the day happens. It shows the one action
you're on, with its notes and history:
- the **switch bar**: the rest of today, one click to switch
- **Up next**
- **Done**: complete it with an outcome note and the next step in one move

The next step becomes a new action that "follows" the one you finished, so each piece of work
builds a thread you can read back.

**Notes are the brief.** An action's notes say what to do and where things were left. That's what
makes agent sessions work: the agent reads the brief and either does the work, proposes a plan,
or asks.

## How Nathan uses it with agents

1. **Morning.** Plan Ahead and the Focus page show the day. An agent can plan the week through
   MCP: "plan my week", "what doesn't fit on Thursday?", "move the low-value Mights to next week".
2. **Starting agent work.** On any action, **Start Claude Code** (or **Start Codex**) opens Windows Terminal in that project's
   folder, titled `#<action id> · <project>`. It runs Claude Code or Codex with the prompt:
   "Start on Dandelion action N. Read its brief first…". The agent reads the action, its notes and
   its earlier steps, then does the work, proposes a plan, or asks.
3. **Several at once.** Actions in **Concurrent** attention mode are agent work you check in on
   while you do other things. Their estimate is your attention time, not the agent's run time.
   They stay off the switch bar. The **Agent bar** on the Focus page shows them, refreshing every
   10 seconds:
   - **Needs you:** sessions waiting on you, longest-waiting first
   - **Working**
   - **Ready:** concurrent actions not started yet
   - **Closed:** just finished, with the actions their close-out created

   The id on each tile matches the terminal tab's title.
4. **Ending a session.** Three slash commands act only on the session's own action:
   - `/bail`: save 2-3 lines to the notes and stop
   - `/park`: write a handoff, record what was done, move the action to tomorrow
   - `/close-out`: complete it and set up what comes next. It shows a preview first, and you
     approve before anything is written.

   **Resume** on the Focus page reopens the same conversation later.
5. **Evening.** An agent pulls the day's completed actions and outcome notes through MCP and
   drafts a daily report. Nathan reviews it, and it's approved only on his OK.

The rule throughout: **agents read freely, but every write to Dandelion is proposed and approved
in the conversation first.**
