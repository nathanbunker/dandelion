# Focus page dark mode helpers

Used to build the Focus page's light/dark theme (5.31.0). See `FocusThemeRenderer`.

- `themeify.py <render-dir> <palette.tsv> [--write]`: rewrites hard-coded colours in the Focus
  renderers' CSS to role-named variables (`var(--fa-bg-fffdf8)`) and writes each variable with a
  generated dark value. The rows in `FocusThemeRenderer.PALETTE` came from this, with some dark
  values tuned by hand; keep the hand-tuned ones when adding rows.
- `gendark.py <this-dir> <out.css> <light css files...>`: regenerates `src/main/webapp/css/focus-dark.css`
  (dark rules for the shared Quick Capture, Edit Action and Reschedule components, scoped to
  `html.fa-is-dark`) from their light stylesheets. Rerun it after changing colours in those files:

      python scripts/focus-theme/gendark.py scripts/focus-theme src/main/webapp/css/focus-dark.css \
        src/main/webapp/css/quick-capture.css src/main/webapp/css/action-editor.css src/main/webapp/css/action-reschedule.css
