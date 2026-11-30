package org.dandeliondaily.sessions.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectFolder;

/** Which folder a launch from a (possibly shared) action opens; no database. */
public class ActionFoldersTest {

    private static int nextFolderId = 1;

    private static Project project(int id, String name) {
        Project project = new Project();
        project.setProjectId(id);
        project.setProjectName(name);
        return project;
    }

    private static ProjectFolder folder(int projectId, String role, String path) {
        ProjectFolder folder = new ProjectFolder();
        folder.setProjectFolderId(nextFolderId++);
        folder.setProjectId(projectId);
        folder.setFolderRole(role);
        folder.setRootKey("aira");
        folder.setRelativePath(path);
        return folder;
    }

    private static final Project BRIDGES = project(1, "Building Bridges");
    private static final Project NIGERIA = project(2, "Nigeria");
    private static final Project CANADA = project(3, "Canada");

    private static ActionFolders choose(List<ProjectFolder> own, Object... linked) {
        Map<Integer, Project> projects = new LinkedHashMap<Integer, Project>();
        Map<Integer, List<ProjectFolder>> folders = new LinkedHashMap<Integer, List<ProjectFolder>>();
        for (int i = 0; i < linked.length; i += 2) {
            Project project = (Project) linked[i];
            @SuppressWarnings("unchecked")
            List<ProjectFolder> list = (List<ProjectFolder>) linked[i + 1];
            projects.put(Integer.valueOf(project.getProjectId()), project);
            folders.put(Integer.valueOf(project.getProjectId()), list);
        }
        return ActionFolders.choose(BRIDGES, own, projects, folders);
    }

    @Test
    public void unsharedActionOpensItsOwnPrimary() {
        ProjectFolder primary = folder(1, "PRIMARY", "Emerging Standards/Building Bridges");
        ProjectFolder related = folder(1, "RELATED", "Emerging Standards/IVC");
        ActionFolders folders = choose(Arrays.asList(primary, related));
        assertEquals(primary, folders.primary().folder);
        assertFalse(folders.primary().linked);
        assertEquals(1, folders.others().size());
        assertEquals(related, folders.others().get(0).folder);
    }

    @Test
    public void oneLinkedProjectWithAFolderWinsAndOwnPrimaryMovesToTheMenu() {
        ProjectFolder bridges = folder(1, "PRIMARY", "Emerging Standards/Building Bridges");
        ProjectFolder nigeria = folder(2, "PRIMARY", "Emerging Standards/Building Bridges/Nigeria");
        ActionFolders folders = choose(Arrays.asList(bridges), NIGERIA, Arrays.asList(nigeria));
        assertEquals(nigeria, folders.primary().folder);
        assertTrue(folders.primary().linked);
        assertEquals(1, folders.others().size());
        assertEquals(bridges, folders.others().get(0).folder);
        assertNotNull(folders.find(bridges.getProjectFolderId()));
        assertNotNull(folders.find(nigeria.getProjectFolderId()));
    }

    @Test
    public void linkedProjectWithoutAFolderKeepsOwnPrimary() {
        ProjectFolder bridges = folder(1, "PRIMARY", "Emerging Standards/Building Bridges");
        ActionFolders folders = choose(Arrays.asList(bridges), NIGERIA, new ArrayList<ProjectFolder>());
        assertEquals(bridges, folders.primary().folder);
    }

    @Test
    public void twoLinkedFoldersAreAmbiguousSoOwnPrimaryStaysAndBothAreInTheMenu() {
        ProjectFolder bridges = folder(1, "PRIMARY", "Emerging Standards/Building Bridges");
        ProjectFolder nigeria = folder(2, "PRIMARY", "Emerging Standards/Building Bridges/Nigeria");
        ProjectFolder canada = folder(3, "PRIMARY", "Emerging Standards/Building Bridges/Canada");
        ActionFolders folders = choose(Arrays.asList(bridges), NIGERIA, Arrays.asList(nigeria), CANADA,
                Arrays.asList(canada));
        assertEquals(bridges, folders.primary().folder);
        assertEquals(2, folders.others().size());
        assertEquals("Nigeria: aira:Emerging Standards/Building Bridges/Nigeria", folders.others().get(0).menuLabel());
    }

    @Test
    public void noOwnPrimaryFallsBackToTheFirstLinkedPrimary() {
        ProjectFolder nigeria = folder(2, "PRIMARY", "Emerging Standards/Building Bridges/Nigeria");
        ProjectFolder canada = folder(3, "PRIMARY", "Emerging Standards/Building Bridges/Canada");
        ActionFolders folders = choose(new ArrayList<ProjectFolder>(), NIGERIA, Arrays.asList(nigeria), CANADA,
                Arrays.asList(canada));
        assertEquals(nigeria, folders.primary().folder);
    }

    @Test
    public void nothingAnywhereMeansNoFolder() {
        ActionFolders folders = choose(new ArrayList<ProjectFolder>(), NIGERIA, new ArrayList<ProjectFolder>());
        assertNull(folders.primary());
        assertTrue(folders.others().isEmpty());
        assertNull(folders.find(12345));
    }
}
