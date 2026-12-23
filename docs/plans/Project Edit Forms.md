# Project Edit Forms (5.43.0)

Dandelion action 799837. Built and deployed to production 2026-12-23 (no migration).

## What 5.43.0 does

- The Focused page has an **Edit project** link beside the project name. On a linked action it opens the
  action's own project, the one that decides the Claude account.
- The Edit Project pop-ups on the dashboard and project health page have an **All settings** link.
- All three open `ProjectEditServlet` with a `returnTo` address, and Save (or Cancel) goes back there.
  `ProjectEditLink` builds the link and accepts only a Dandelion page name with a plain query and no
  `action`. Without a valid address, Save goes to `ProjectServlet` as before.
- Project health shows no All settings link for a patch workspace's project: the edit page only opens
  projects in the user's own workspace.

## Not done: one form instead of three

| Setting | Edit page | Dashboard pop-up | Health pop-up |
|---|---|---|---|
| Name, handle, icon, description, status, bill code, update every | yes | yes | yes |
| Priority level | yes | yes | no |
| Contract budget, folders, Claude account | yes | no | no |
| Tags, current focus, outcome, success criteria | no | yes | yes |
| Linked patch workspace | no | no | yes |

So no single form has everything yet. What merging would take:

1. One save service for all fields, taken from `DandelionDashboardServlet.handleSaveProject` (the
   stricter one: it checks administer rights and patch workspaces) plus budget, folders and account
   from `ProjectEditServlet`. A field that isn't posted stays unchanged.
2. One renderer in `shared.render`, like `ActionEditorRenderer`, used by all the pages and by
   `ProjectEditServlet` as the full-page version.
3. Decide how patch projects behave: folders, account and budget are personal to the user's workspace.
4. Remove the two pop-up forms with their scripts, and the old save.

Problems in `ProjectEditServlet` to fix on the way (none affects a project in Nathan's workspace today):

- The bill code list has no "(none)", so saving a project without a bill code gives it the first one.
- Name, handle, icon and description aren't HTML-escaped, so a double quote in a name cuts it off on save.
- An error from the contract budget or externally-managed check is overwritten by the later handle check.
