package org.dandeliondaily.shared.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Project;

/** The checks LinkedProjectShareService makes before it reads any links; no database. */
public class LinkedProjectShareServiceTest {

    private final LinkedProjectShareService service = new LinkedProjectShareService();

    private static Project project(int id, String name, Integer workspaceId, Integer linkedSharedWorkspaceId) {
        Project project = new Project();
        project.setProjectId(id);
        project.setProjectName(name);
        project.setWorkspaceId(workspaceId);
        project.setLinkedPatchWorkspaceId(linkedSharedWorkspaceId);
        return project;
    }

    private static final Project BRIDGES = project(48707, "Building Bridges", 1, 7);
    private static final Project UNLINKED = project(10, "Chores", 1, null);
    private static final Project NIGERIA = project(49128, "Nigeria", 7, null);
    private static final Project OTHER_SPACE = project(50000, "Elsewhere", 8, null);

    @Test
    public void requireTargetsNeedsAtLeastOneId() {
        assertRejected(BRIDGES, Collections.<Integer>emptyList(), "at least one");
        assertRejected(BRIDGES, null, "at least one");
    }

    @Test
    public void requireTargetsNeedsAPrivateProjectWithLinks() {
        assertRejected(UNLINKED, Arrays.asList(Integer.valueOf(49128)), "has no linked shared projects");
        assertRejected(null, Arrays.asList(Integer.valueOf(49128)), "has no linked shared projects");
    }

    @Test
    public void reachesNeedsTheSameSharedWorkspace() {
        assertFalse(service.reaches(null, UNLINKED, NIGERIA));
        assertFalse(service.reaches(null, BRIDGES, OTHER_SPACE));
        assertFalse(service.reaches(null, BRIDGES, null));
        assertFalse(service.reaches(null, null, NIGERIA));
    }

    @Test
    public void shareWithNoTargetsCreatesNothing() {
        assertTrue(service.share(null, null, new ActionNext(), new ArrayList<Project>(), null, null).isEmpty());
        assertTrue(service.share(null, null, null, Arrays.asList(NIGERIA), null, null).isEmpty());
    }

    @Test
    public void privateProjectsReachingSkipsOtherWorkspacesWithoutReading() {
        List<Project> reaching = service.listPrivateProjectsReaching(null, OTHER_SPACE,
                Arrays.asList(BRIDGES, UNLINKED));
        assertEquals(0, reaching.size());
        assertEquals(0, service.listPrivateProjectsReaching(null, NIGERIA, null).size());
    }

    private void assertRejected(Project privateProject, List<Integer> ids, String expected) {
        try {
            service.requireTargets(null, null, privateProject, ids);
            fail("Expected a rejection containing \"" + expected + "\".");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
        }
    }
}
