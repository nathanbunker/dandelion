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

## OI-4: Passwords written to access logs by GET sign-ins (fix needed)

*Logged 2026-12-15.* Tomcat's access log on the local deploy has sign-ins recorded as
`GET /dandelion/LoginServlet?username=...&password=...&action=Login`, with the password in plain
text (seen on 12/04, 12/05, 12/06, 12/07 and 12/15). The login form itself is `method="POST"`, but
`LoginServlet.doGet` accepts the same parameters, so whatever sends them as a query string (a
browser or password-manager autofill, a bookmark, an old link) signs in and leaves the password in
the log, browser history and any proxy logs. Production likely behaves the same; not yet checked.

Fix wanted:
- Refuse username/password sign-in on GET (redirect to the login page without signing in); only POST
  may carry credentials.
- Find what is sending the GET (check the browser's saved entries and the production access log).
- Stop echoing the password back into the form's `value` attribute when a sign-in fails.
- Scrub existing access logs (local and production) of `password=` values, and change the affected
  password.

## OI-5: Drop action_next.blocked_by_id after 5.32 settles

*Logged 2026-12-16.* 5.32.0 moved "waits on" links to `action_next_blocker` (v5.22.sql) and stopped
reading or writing `action_next.blocked_by_id`. The column was kept so a rollback to 5.31 still finds
its old values. Once 5.32 has run in production for a while, drop the column and its index
`idx_pan_blocked_by_id` in a new migration.
