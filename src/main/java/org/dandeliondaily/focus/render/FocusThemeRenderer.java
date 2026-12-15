package org.dandeliondaily.focus.render;

import java.io.PrintWriter;

import org.openimmunizationsoftware.pt.SoftwareVersion;

/**
 * Light and dark themes for the Focus page.
 *
 * <p>
 * Every colour in the Focus renderers' CSS is a variable named for its role (bg, fg, bd, sh) and
 * its light value, for example {@code var(--fa-bg-fffdf8)}. {@link #PALETTE} gives each variable its
 * light and dark value. A new colour in a Focus renderer should follow the same pattern and get a
 * row here, or it will stay the same in dark mode.
 *
 * <p>
 * The user's choice is the {@code display.theme} key: {@code auto} (follow the system),
 * {@code light} or {@code dark}. The server writes {@code data-theme} on the html element for light
 * and dark; with auto it writes nothing and a {@code prefers-color-scheme} rule decides.
 */
public class FocusThemeRenderer {

    public static final String THEME_AUTO = "auto";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    /** Returns auto, light or dark; anything else (including null) is auto. */
    public static String normalize(String theme) {
        if (THEME_LIGHT.equals(theme) || THEME_DARK.equals(theme)) {
            return theme;
        }
        return THEME_AUTO;
    }

    /** The attribute to put on the html element: empty for auto. */
    public static String htmlAttribute(String theme) {
        String normalized = normalize(theme);
        return THEME_AUTO.equals(normalized) ? "" : " data-theme=\"" + normalized + "\"";
    }

    /** { variable, light value, dark value } */
    private static final String[][] PALETTE = {
            { "--fa-bd-182f66", "#182f66", "#2f4b8c" },
            { "--fa-bd-1f2f1f", "#1f2f1f", "#c8d6c8" },
            { "--fa-bd-213f80", "#213f80", "#3b5ca4" },
            { "--fa-bd-2a4f9e", "#2a4f9e", "#496ebc" },
            { "--fa-bd-2a6f2a", "#2a6f2a", "#449244" },
            { "--fa-bd-2d3780", "#2d3780", "#4853a2" },
            { "--fa-bd-2f8c2f", "#2f8c2f", "#4bad4b" },
            { "--fa-bd-58734f", "#58734f", "#66855b" },
            { "--fa-bd-5b7bc4", "#5b7bc4", "#738abf" },
            { "--fa-bd-7d97d4", "#7d97d4", "#404960" },
            { "--fa-bd-7f8f7f", "#7f8f7f", "#586558" },
            { "--fa-bd-7f9b7f", "#7f9b7f", "#516751" },
            { "--fa-bd-8ca08c", "#8ca08c", "#506050" },
            { "--fa-bd-9fb09c", "#9fb09c", "#4a5a48" },
            { "--fa-bd-a06060", "#a06060", "#764e4e" },
            { "--fa-bd-a9bba6", "#a9bba6", "#455642" },
            { "--fa-bd-b08a2e", "#b08a2e", "#c3a458" },
            { "--fa-bd-b3beb3", "#b3beb3", "#434e43" },
            { "--fa-bd-b7d3b2", "#b7d3b2", "#3b5236" },
            { "--fa-bd-b9c8e6", "#b9c8e6", "#323a4b" },
            { "--fa-bd-bbbbbb", "#bbb", "#474747" },
            { "--fa-bd-bfcdbb", "#bfcdbb", "#3e4e39" },
            { "--fa-bd-c49090", "#c49090", "#5f3f3f" },
            { "--fa-bd-c8d4c4", "#c8d4c4", "#3b4a36" },
            { "--fa-bd-c9d2c7", "#c9d2c7", "#3b4639" },
            { "--fa-bd-c9d4c6", "#c9d4c6", "#3a4836" },
            { "--fa-bd-cb2c1f", "#cb2c1f", "#d35e54" },
            { "--fa-bd-ced8cb", "#ced8cb", "#394635" },
            { "--fa-bd-cfbea6", "#cfbea6", "#564a39" },
            { "--fa-bd-d3dbd1", "#d3dbd1", "#374234" },
            { "--fa-bd-d5d5d5", "#d5d5d5", "#3c3c3c" },
            { "--fa-bd-d8e0d6", "#d8e0d6", "#344131" },
            { "--fa-bd-d9ccb8", "#d9ccb8", "#4e4434" },
            { "--fa-bd-e0a640", "#e0a640", "#d4a95e" },
            { "--fa-bd-e3e9e1", "#e3e9e1", "#303d2c" },
            { "--fa-bg-1f2f1f", "#1f2f1f", "#c8d6c8" },
            { "--fa-bg-213f80", "#213f80", "#223867" },
            { "--fa-bg-255-255-255-0_0", "rgba(255,255,255,0)", "rgba(23,23,23,0.0)" },
            { "--fa-bg-255-255-255-0_6", "rgba(255,255,255,0.6)", "rgba(23,23,23,0.6)" },
            { "--fa-bg-255-255-255-0_75", "rgba(255,255,255,0.75)", "rgba(23,23,23,0.75)" },
            { "--fa-bg-255-255-255-0_9", "rgba(255,255,255,0.9)", "rgba(23,23,23,0.9)" },
            { "--fa-bg-255-255-255-0_95", "rgba(255,255,255,0.95)", "rgba(23,23,23,0.95)" },
            { "--fa-bg-255-255-255-0_97", "rgba(255,255,255,0.97)", "rgba(23,23,23,0.97)" },
            { "--fa-bg-2a4f9e", "#2a4f9e", "#2b467f" },
            { "--fa-bg-2f8c2f", "#2f8c2f", "#2e712e" },
            { "--fa-bg-30-40-30-0_35", "rgba(30, 40, 30, 0.35)", "rgba(0,0,0,0.55)" },
            { "--fa-bg-31-47-31-0_25", "rgba(31,47,31,0.25)", "rgba(200,215,200,0.25)" },
            { "--fa-bg-4a55a8", "#4a55a8", "#454d89" },
            { "--fa-bg-4a72c4", "#4a72c4", "#4162a4" },
            { "--fa-bg-4ea24e", "#4ea24e", "#3f8a3f" },
            { "--fa-bg-6fb56f", "#6fb56f", "#4f9a4f" },
            { "--fa-bg-7fbf7f", "#7fbf7f", "#3d6e3d" },
            { "--fa-bg-8fb3dd", "#8fb3dd", "#6d97c8" },
            { "--fa-bg-9aa79a", "#9aa79a", "#343c34" },
            { "--fa-bg-a8241a", "#a8241a", "#86261f" },
            { "--fa-bg-c5d4e6", "#c5d4e6", "#34485f" },
            { "--fa-bg-c9a6d9", "#c9a6d9", "#5a4466" },
            { "--fa-bg-cb2c1f", "#cb2c1f", "#a22f25" },
            { "--fa-bg-d6d6d0", "#d6d6d0", "#4a4a44" },
            { "--fa-bg-d8dfd8", "#d8dfd8", "#202720" },
            { "--fa-bg-dde6f6", "#dde6f6", "#171c26" },
            { "--fa-bg-dff0da", "#dff0da", "#1c2818" },
            { "--fa-bg-dff0db", "#dff0db", "#1b2818" },
            { "--fa-bg-e2574c", "#e2574c", "#ce3e33" },
            { "--fa-bg-e3eee0", "#e3eee0", "#1b2718" },
            { "--fa-bg-e4e9f3", "#e4e9f3", "#161b25" },
            { "--fa-bg-e59a45", "#e59a45", "#9a6224" },
            { "--fa-bg-e6ece4", "#e6ece4", "#1c241a" },
            { "--fa-bg-e6f0e3", "#e6f0e3", "#1a2617" },
            { "--fa-bg-e6f1df", "#e6f1df", "#1d2717" },
            { "--fa-bg-e8eef9", "#e8eef9", "#151a23" },
            { "--fa-bg-e9c46a", "#e9c46a", "#8a7432" },
            { "--fa-bg-edf2ec", "#edf2ec", "#192217" },
            { "--fa-bg-edf5ea", "#edf5ea", "#192315" },
            { "--fa-bg-eee6d4", "#eee6d4", "#2a2519" },
            { "--fa-bg-eef2ee", "#eef2ee", "#182018" },
            { "--fa-bg-eef2fa", "#eef2fa", "#141922" },
            { "--fa-bg-eef3fc", "#eef3fc", "#141921" },
            { "--fa-bg-eef6ec", "#eef6ec", "#182315" },
            { "--fa-bg-efe7db", "#efe7db", "#282218" },
            { "--fa-bg-efe9f6", "#efe9f6", "#1c1523" },
            { "--fa-bg-efefef", "#efefef", "#1d1d1d" },
            { "--fa-bg-eff7ed", "#eff7ed", "#172215" },
            { "--fa-bg-f0ebe0", "#f0ebe0", "#272217" },
            { "--fa-bg-f0f0f0", "#f0f0f0", "#cfd6cf" },
            { "--fa-bg-f1f3f0", "#f1f3f0", "#1b1f19" },
            { "--fa-bg-f1f8ee", "#f1f8ee", "#182214" },
            { "--fa-bg-f2d16b", "#f2d16b", "#8f7a2e" },
            { "--fa-bg-f3f6fd", "#f3f6fd", "#131720" },
            { "--fa-bg-f4dfa8", "#f4dfa8", "#5e4f28" },
            { "--fa-bg-f4f9f3", "#f4f9f3", "#162114" },
            { "--fa-bg-f5e8e8", "#f5e8e8", "#241616" },
            { "--fa-bg-f5faf4", "#f5faf4", "#152013" },
            { "--fa-bg-f6e7a6", "#f6e7a6", "#322e1e" },
            { "--fa-bg-f6f8f5", "#f6f8f5", "#181e15" },
            { "--fa-bg-f6faf5", "#f6faf5", "#162013" },
            { "--fa-bg-f8fbf7", "#f8fbf7", "#161f13" },
            { "--fa-bg-fbf0d9", "#fbf0d9", "#262117" },
            { "--fa-bg-fbfdfa", "#fbfdfa", "#161e12" },
            { "--fa-bg-fcfffb", "#fcfffb", "#151e12" },
            { "--fa-bg-fff6e3", "#fff6e3", "#231e15" },
            { "--fa-bg-fffdf8", "#fffdf8", "#1e1b12" },
            { "--fa-bg-ffffff", "#fff", "#171717" },
            { "--fa-bg-ffffffd4", "#ffffffd4", "rgba(23,23,23,0.83)" },
            { "--fa-bg-ffffffd9", "#ffffffd9", "rgba(23,23,23,0.85)" },
            { "--fa-fg-1f2f1f", "#1f2f1f", "#d4e2d4" },
            { "--fa-fg-233423", "#233423", "#d1e0d1" },
            { "--fa-fg-23361e", "#23361e", "#d5e1d1" },
            { "--fa-fg-243624", "#243624", "#cfdfcf" },
            { "--fa-fg-243b24", "#243b24", "#cddecd" },
            { "--fa-fg-263226", "#263226", "#d3ddd3" },
            { "--fa-fg-5e3f78", "#5e3f78", "#c3a8dc" },
            { "--fa-fg-cb2c1f", "#cb2c1f", "#e8776d" },
            { "--fa-bg-e0e0e0", "#e0e0e0", "#2c332c" },
            { "--fa-fg-274127", "#274127", "#cadcca" },
            { "--fa-fg-293829", "#293829", "#cfdccf" },
            { "--fa-fg-2a4f9e", "#2a4f9e", "#6f90d9" },
            { "--fa-fg-2a6f2a", "#2a6f2a", "#81cf81" },
            { "--fa-fg-2d3780", "#2d3780", "#7c86d1" },
            { "--fa-fg-2f3f2f", "#2f3f2f", "#cbd8cb" },
            { "--fa-fg-2f7a2f", "#2f7a2f", "#80ce80" },
            { "--fa-fg-2f8c2f", "#2f8c2f", "#78d278" },
            { "--fa-fg-314631", "#314631", "#c6d7c6" },
            { "--fa-fg-324532", "#324532", "#c7d6c7" },
            { "--fa-fg-34466b", "#34466b", "#b6becf" },
            { "--fa-fg-3a553a", "#3a553a", "#bdd2bd" },
            { "--fa-fg-3a6a3a", "#3a6a3a", "#b5cdb5" },
            { "--fa-fg-3d4f3d", "#3d4f3d", "#c1cfc1" },
            { "--fa-fg-3d553d", "#3d553d", "#bdd0bd" },
            { "--fa-fg-4a5d47", "#4a5d47", "#bbc9b9" },
            { "--fa-fg-4a6350", "#4a6350", "#b5c8b9" },
            { "--fa-fg-4d5d4a", "#4d5d4a", "#bbc7b9" },
            { "--fa-fg-555555", "#555", "#bfbfbf" },
            { "--fa-fg-58734f", "#58734f", "#b1c5ab" },
            { "--fa-fg-5a4380", "#5a4380", "#b4aac6" },
            { "--fa-fg-5b6b58", "#5b6b58", "#b3bfb1" },
            { "--fa-fg-5e5e5e", "#5e5e5e", "#bababa" },
            { "--fa-fg-5e6b5c", "#5e6b5c", "#b3bcb1" },
            { "--fa-fg-66765f", "#66765f", "#afbbaa" },
            { "--fa-fg-6a7a68", "#6a7a68", "#a9b5a8" },
            { "--fa-fg-6b5420", "#6b5420", "#d8bb7c" },
            { "--fa-fg-6b7a68", "#6b7a68", "#aab5a8" },
            { "--fa-fg-6b7d68", "#6b7d68", "#a8b5a6" },
            { "--fa-fg-6e4a8c", "#6e4a8c", "#b3a3c1" },
            { "--fa-fg-7a5a1a", "#7a5a1a", "#ddba75" },
            { "--fa-fg-7a6a5a", "#7a6a5a", "#beb3a7" },
            { "--fa-fg-7d7d7d", "#7d7d7d", "#a7a7a7" },
            { "--fa-fg-7f9b7f", "#7f9b7f", "#92aa92" },
            { "--fa-fg-8a4f00", "#8a4f00", "#ddb177" },
            { "--fa-fg-8a968a", "#8a968a", "#96a196" },
            { "--fa-fg-8a9888", "#8a9888", "#96a395" },
            { "--fa-fg-8b2020", "#8b2020", "#dc7171" },
            { "--fa-fg-9a5b00", "#9a5b00", "#dcb274" },
            { "--fa-fg-9aa597", "#9aa597", "#8f9b8c" },
            { "--fa-fg-9aa79a", "#9aa79a", "#8a998a" },
            { "--fa-fg-9b2c1f", "#9b2c1f", "#db7a6f" },
            { "--fa-fg-a8241a", "#a8241a", "#db756e" },
            { "--fa-fg-a8471f", "#a8471f", "#da8d6d" },
            { "--fa-fg-aa3333", "#a33", "#d46f6f" },
            { "--fa-fg-ffffff", "#fff", "#ffffff" },
            { "--fa-sh-1f4f1f", "#1f4f1f", "#b9e0b9" },
            { "--fa-sh-255-255-255-0_55", "rgba(255,255,255,0.55)", "rgba(0,0,0,0.55)" },
            { "--fa-sh-2f8c2f", "#2f8c2f", "#2f8c2f" },
            { "--fa-sh-30-50-90-0_18", "rgba(30,50,90,0.18)", "rgba(30,50,90,0.18)" },
            { "--fa-sh-42-79-158-0_0", "rgba(42,79,158,0)", "rgba(42,79,158,0.0)" },
            { "--fa-sh-42-79-158-0_5", "rgba(42,79,158,0.5)", "rgba(42,79,158,0.5)" },
            { "--fa-sh-4a55a8", "#4a55a8", "#4a55a8" },
            { "--fa-sh-f6d9a0", "#f6d9a0", "#6b5a2e" },
    };

    /** Page-wide rules for dark mode, for elements styled by the shared stylesheet. */
    /**
     * Page-wide dark rules for elements the shared stylesheet styles. Wrapped in :where() so they
     * have no more weight than the shared rules and lose to every Focus rule.
     */
    private static final String DARK_EXTRA = " color-scheme: dark; --fa-dark: 1; }\n"
            + "  :where(%1$s) body { background: #121712; color: #d4e2d4; }\n"
            + "  :where(%1$s) input, :where(%1$s) textarea, :where(%1$s) select"
            + " { background: #151e12; color: #d4e2d4; border-color: #3e4e39; }\n"
            + "  :where(%1$s) :is(p, h1, h2, h3, h4, li) { color: #d4e2d4; }\n";

    /**
     * For the page head: the dark rules for the shared components (css/focus-dark.css), and a script
     * that marks the html element fa-is-dark before the body renders, so nothing flashes light.
     */
    public void printHead(PrintWriter out) {
        out.println("    <link rel=\"stylesheet\" type=\"text/css\" href=\"css/focus-dark.css?v="
                + SoftwareVersion.VERSION + "\" />");
        out.println("    <script>");
        out.println("      function faIsDark() {");
        out.println("        var t = document.documentElement.getAttribute('data-theme');");
        out.println("        if (t === 'dark' || t === 'light') { return t === 'dark'; }");
        out.println("        return !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);");
        out.println("      }");
        out.println("      document.documentElement.classList.toggle('fa-is-dark', faIsDark());");
        out.println("    </script>");
    }

    public void printVariables(PrintWriter out) {
        StringBuilder light = new StringBuilder("  :root { --fa-dark: 0;");
        StringBuilder dark = new StringBuilder();
        for (String[] row : PALETTE) {
            light.append(' ').append(row[0]).append(": ").append(row[1]).append(';');
            dark.append(' ').append(row[0]).append(": ").append(row[2]).append(';');
        }
        light.append(" }");
        out.println(light);
        out.println("  :root[data-theme=\"dark\"] {" + dark + String.format(DARK_EXTRA, ":root[data-theme=\"dark\"]"));
        out.println("  @media (prefers-color-scheme: dark) {");
        out.println("  :root:not([data-theme=\"light\"]) {" + dark
                + String.format(DARK_EXTRA, ":root:not([data-theme=\"light\"])"));
        out.println("  }");
        out.println("  .fa-theme-toggle { position: fixed; right: 58px; top: 10px; border: 1px solid var(--fa-bd-7f8f7f);"
                + " background: var(--fa-bg-ffffff); color: var(--fa-fg-1f2f1f); width: 38px; height: 38px; border-radius: 8px;"
                + " font-size: 18px; line-height: 1; cursor: pointer; z-index: 60; padding: 0; }");
        out.println("  .fa-theme-toggle .fa-theme-sun { display: none; }");
        out.println("  .fa-is-dark .fa-theme-toggle .fa-theme-sun { display: inline; }");
        out.println("  .fa-is-dark .fa-theme-toggle .fa-theme-moon { display: none; }");
    }

    /** The header button that switches between light and dark, and its script. */
    public void renderToggle(PrintWriter out, String servletPath) {
        out.println("  <button type=\"button\" class=\"fa-theme-toggle\" id=\"fa-theme-toggle\" onclick=\"faToggleTheme()\""
                + " title=\"Switch light/dark (Settings has Follow system)\" aria-label=\"Switch light or dark mode\">"
                + "<span class=\"fa-theme-moon\">&#9790;</span><span class=\"fa-theme-sun\">&#9788;</span></button>");
        out.println("<script>");
        out.println("  function faApplyThemeState() {");
        out.println("    document.documentElement.classList.toggle('fa-is-dark', faIsDark());");
        out.println("    if (typeof faDrawClock === 'function') { try { faDrawClock(); } catch (e) {} }");
        out.println("    if (typeof faUpdateStatusAndGauge === 'function') { try { faUpdateStatusAndGauge(); } catch (e) {} }");
        out.println("  }");
        out.println("  function faToggleTheme() {");
        out.println("    var theme = faIsDark() ? 'light' : 'dark';");
        out.println("    document.documentElement.setAttribute('data-theme', theme);");
        out.println("    faApplyThemeState();");
        out.println("    var body = new URLSearchParams(); body.append('action', 'saveTheme'); body.append('theme', theme);");
        out.println("    fetch('" + servletPath + "', { method: 'POST', body: body, credentials: 'same-origin' })");
        out.println("      .catch(function () {});");
        out.println("  }");
        out.println("  faApplyThemeState();");
        out.println("  if (window.matchMedia) {");
        out.println("    var faSchemeQuery = window.matchMedia('(prefers-color-scheme: dark)');");
        out.println("    if (faSchemeQuery.addEventListener) { faSchemeQuery.addEventListener('change', faApplyThemeState); }");
        out.println("  }");
        out.println("</script>");
    }
}
