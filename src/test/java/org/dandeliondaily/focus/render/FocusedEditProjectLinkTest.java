package org.dandeliondaily.focus.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Project;

public class FocusedEditProjectLinkTest {

    @Test
    public void opensTheActionsOwnProjectAndComesBackToTheAction() {
        Project project = new Project();
        project.setProjectId(48689);
        project.setProjectName("Dandelion \"Daily\"");
        ActionNext action = new ActionNext();
        action.setActionNextId(799837);
        action.setProject(project);
        String html = new FocusedActionPageRenderer().editProjectLink(action);
        assertTrue(html, html.contains("href=\"ProjectEditServlet?projectId=48689&amp;returnTo="
                + "FocusedActionServlet%3FcompletingActionNextId%3D799837\""));
        assertTrue(html, html.contains("Dandelion &quot;Daily&quot;"));
    }

    @Test
    public void noProjectNoLink() {
        assertEquals("", new FocusedActionPageRenderer().editProjectLink(new ActionNext()));
    }
}
