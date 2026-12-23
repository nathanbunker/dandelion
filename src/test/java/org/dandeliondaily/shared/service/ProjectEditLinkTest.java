package org.dandeliondaily.shared.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ProjectEditLinkTest {

    @Test
    public void acceptsDandelionPages() {
        for (String page : new String[] { "DandelionDashboardServlet",
                "FocusedActionServlet?completingActionNextId=799837",
                "ProjectHealthServlet?projectId=12&patchTag=a%20b&privateProjectId=3" }) {
            assertEquals(page, ProjectEditLink.safeReturnTo(page));
        }
    }

    @Test
    public void refusesAnythingElse() {
        for (String address : new String[] { null, "", "https://example.com/", "//example.com/FocusedActionServlet",
                "/FocusedActionServlet", "\\\\example.com\\XServlet", "../other/XServlet",
                "javascript:alert(1)", "example.com", "FocusedActionServlet?x=https://example.com",
                "FocusedActionServlet\r\nSet-Cookie: a=b", "FocusedActionServlet\n",
                "FocusedActionServlet?a=\"><script>", "LoginServlet?action=Logout",
                "FocusedActionServlet?x=1&action=toggleTimer" }) {
            assertNull(address, ProjectEditLink.safeReturnTo(address));
        }
    }

    @Test
    public void linkCarriesTheReturnAddressEncoded() {
        assertEquals("ProjectEditServlet?projectId=7&returnTo=FocusedActionServlet%3FcompletingActionNextId%3D9",
                ProjectEditLink.href(7, "FocusedActionServlet?completingActionNextId=9"));
        assertEquals("ProjectEditServlet?projectId=7", ProjectEditLink.href(7, "https://example.com/"));
    }
}
