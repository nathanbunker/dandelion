# Agent Accounts (5.42.0, v5.27)

Released 2026-12-23: 5.42.0 deployed to production with v5.27, and the PC launcher updated the same day. Every bill
code is still unset, so everything runs in Personal. Still to do: a first interactive session in the AIRA account.

Each project can have its own Claude account, so a session started from Dandelion opens in the right
one: AIRA work in Nathan's AIRA team account, personal work in his personal one, others later.
Dandelion action 799805. Designed and built 2026-12-22.

## The rule: a default, not a gate

Nathan's decision: support the division between business and personal, don't enforce it. Nothing is
refused over accounts, billable or not.

1. The project's own choice, if it has one.
2. Otherwise its bill code's account.
3. Otherwise Personal.

It is worked out at each launch, so moving a project or changing its bill code takes effect on the next
Start. On a shared (linked) action the action's own project decides, even when a linked project's folder
opens. Codex has one account, so it gets none. Unattended runs follow the same rule.

Each launch, session and run stores the account it was given. Resume goes back to the session's account,
whatever the project says now, and a review handed over by a run resumes in the run's account.

The migration sets no bill code, so everything stays in Personal until one is chosen in Agent settings.

## Where it is set

- **Agent settings**, "Claude accounts": one table for all the workspace's visible bill codes, and Add account.
- **Bill code edit** and **project edit**: the same select (`ClientServlet.agentAccountSelect`).
- The Focused page's Start and Resume tooltips name the account. The terminal tab is
  `#<id> · <account> · <project>`.

## Data

`agent_account` (key and name only: never a sign-in, token or folder), and a nullable
`agent_account_key` on `bill_code`, `project`, `action_launch`, `action_session` and `agent_run`.
Existing Claude sessions were set to `personal`. Server code: `AgentAccountService`.

## On the PC (`C:\brain\scripts\dandelion-sessions`)

`config.json` `accounts` maps each key to a Claude settings folder. The wrapper and runner set
`CLAUDE_CONFIG_DIR` for the child process only. For Personal the variable is removed, not set to
`.claude`: when set, Claude Code reads `.claude.json` from inside the folder instead of the home folder.
An account that isn't set up on the PC runs in Personal and says so. Resume looks in the session's
account, then the others. The installer keeps hooks and commands current in every account folder.

An older PC install ignores the new field and runs everything in Personal; a newer one treats a missing
field as Personal. So the server and the PC can be updated in either order.

## Checks

- `ActionSessionsPersistenceTest`: order of the rule, Resume after a change, unattended handoff.
- `C:\brain\scripts\dandelion-sessions\local\account_tests.py`: PC pieces in a throwaway home.
