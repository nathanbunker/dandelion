# Outstanding Issues

Items noted for later attention. Add new items at the bottom; when one is resolved, remove it
here and record the fix in the commit message (or the relevant doc).

## OI-3: Local sign-in process for testing

*Logged 2026-10-03.* There is no easy way for a developer session (or Claude) to sign in to the
local deploy for testing. In particular, the local MCP endpoint
(http://localhost:8089/dandelion/api/v1/mcp) requires OAuth. Because of that, changes to MCP tools
could only be checked through the matching UI page or after deploying to production (e.g. the
5.10.11 `get_time_allocation_context` change).

Wanted: a dev-only sign-in path for the local instance, for both the web UI and the MCP/API. It
must be disabled unless an explicit local/dev flag is set, so it can never be enabled in
production. InteropHub's dev-mode magic-link bypass (the `interophub-dev-signin` skill) is a model
to follow. Once it exists, document it here or in `docs/MCP-Codex-Setup.md`, and consider a
matching skill.

*Update 2026-12-17 (5.33.0):* the web UI half is done. The login page offers a "Local Dev
Sign-In" form (pick a user, no password) when the `dandelion.devSignIn` switch is `true` outside the
database (Tomcat context parameter, Java system property, or `DANDELION_DEV_SIGNIN`) and the
request comes from localhost without proxy headers. This machine sets it in Tomcat's
`conf/context.xml`. Still open: a dev path for the MCP/API's OAuth.

*Update 2026-12-18 (5.36.0):* the local MCP doesn't need OAuth for a test: it accepts an `X-Api-Key`
header. Insert a throwaway client into the local database
(`INSERT INTO web_api_client (api_key, web_user_id, agent_name, enabled, create_date, workspace_id,
client_type) VALUES ('<random>', 33, 'local test', 'Y', NOW(), 1, 'AGENT')`), call
`http://localhost:8089/dandelion/api/v1/mcp` with `X-Api-Key: <random>`, and delete the row after.
A `LAUNCHER` client does the same for `/api/v1/launcher/...` (e.g. a session brief).

## OI-5: Drop action_next.blocked_by_id after 5.32 settles

*Logged 2026-12-16.* 5.32.0 moved "waits on" links to `action_next_blocker` (v5.22.sql) and stopped
reading or writing `action_next.blocked_by_id`. The column was kept so a rollback to 5.31 still finds
its old values. Once 5.32 has run in production for a while, drop the column and its index
`idx_pan_blocked_by_id` in a new migration.

## OI-6: Plaintext passwords still used by the device sign-in API

*Logged 2026-12-17.* 5.33.0 removed password sign-in from the web login page (it had put passwords
in access logs when sent by GET). `web_user.password` is still stored in plain text, and
`DeviceService.signIn` (`POST /api/v1/devices`, JSON body) still checks it. If the phone app stops
using it, remove that path and clear the column in a migration; if it stays, hash the passwords.
