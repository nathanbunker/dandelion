package org.dandeliondaily.shared.service;

import java.util.regex.Pattern;

import org.openimmunizationsoftware.pt.util.WebEscaper;

/**
 * Links to the full project edit page (ProjectEditServlet), carrying the page to go back to after
 * saving. The return address comes back from the browser, so only another Dandelion page is
 * accepted: a bare servlet name with a plain query, never a host, a path or an action to perform.
 */
public final class ProjectEditLink {

    public static final String PARAM_RETURN_TO = "returnTo";

    private static final Pattern DANDELION_PAGE = Pattern
            .compile("[A-Za-z][A-Za-z0-9]*Servlet(\\?[A-Za-z0-9_.%+=&-]*)?");
    private static final Pattern ACTION_PARAM = Pattern.compile("[?&]action=");

    private ProjectEditLink() {
    }

    /** The edit page for a project (not HTML-escaped); returnTo is where Save goes. */
    public static String href(int projectId, String returnTo) {
        String safe = safeReturnTo(returnTo);
        return "ProjectEditServlet?projectId=" + projectId
                + (safe == null ? "" : "&" + PARAM_RETURN_TO + "=" + WebEscaper.urlEncode(safe));
    }

    /** The posted return address when it is a page inside Dandelion, otherwise null. */
    public static String safeReturnTo(String returnTo) {
        if (returnTo == null || !DANDELION_PAGE.matcher(returnTo).matches()
                || ACTION_PARAM.matcher(returnTo).find()) {
            return null;
        }
        return returnTo;
    }
}
