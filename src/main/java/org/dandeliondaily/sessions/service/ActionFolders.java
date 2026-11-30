package org.dandeliondaily.sessions.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.dandeliondaily.shared.service.SharedActionSiblings;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.WorkspaceRegistry;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectFolder;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * The folders a launch from one action may open. Usually just the action's own project's folders.
 * A shared action (a SHARED action set) is one copy per project, so the copy in a person's general
 * private project ("Building Bridges") is linked to a copy in a specific shared topic project
 * ("Nigeria"). The topic's folder is the more specific place to work, so when exactly one linked
 * project the user can reach has a primary folder, Folder, Terminal and Start open that one; the
 * launch still belongs to the focused copy, so the session, close-out and notes stay on the
 * person's own action. The other folders (own primary, own related, linked projects' related) are
 * offered in the Folder menu.
 */
public final class ActionFolders {

    /** A folder and the project it came from. */
    public static final class Entry {
        public final ProjectFolder folder;
        public final Project project;
        /** True when the folder belongs to a linked project, not the action's own. */
        public final boolean linked;

        Entry(ProjectFolder folder, Project project, boolean linked) {
            this.folder = folder;
            this.project = project;
            this.linked = linked;
        }

        /** Menu text: "Label (root:path)", prefixed with the project name for a linked project. */
        public String menuLabel() {
            String spec = ProjectFolderService.spec(folder);
            String text = folder.getLabel() == null ? spec : folder.getLabel() + " (" + spec + ")";
            if (linked && project != null && project.getProjectName() != null) {
                text = project.getProjectName() + ": " + text;
            }
            return text;
        }
    }

    private final Entry primary;
    private final List<Entry> others;

    ActionFolders(Entry primary, List<Entry> others) {
        this.primary = primary;
        this.others = Collections.unmodifiableList(others);
    }

    /** The folder Folder, Terminal and Start open, or null when there is none. */
    public Entry primary() {
        return primary;
    }

    /** Every other folder this action may open, for the Folder menu. */
    public List<Entry> others() {
        return others;
    }

    /** The entry with this folder id, if a launch from this action may open it. */
    public Entry find(int projectFolderId) {
        if (primary != null && primary.folder.getProjectFolderId() == projectFolderId) {
            return primary;
        }
        for (Entry entry : others) {
            if (entry.folder.getProjectFolderId() == projectFolderId) {
                return entry;
            }
        }
        return null;
    }

    /** Resolves the folders for an action the caller is already allowed to use. */
    public static ActionFolders resolve(Session session, WebUser webUser, ActionNext action) {
        ProjectFolderService folderService = new ProjectFolderService();
        Project own = SessionAccess.project(session, action);
        int ownProjectId = own == null ? 0 : own.getProjectId();
        List<ProjectFolder> ownFolders = ownProjectId == 0 ? new ArrayList<ProjectFolder>()
                : folderService.list(session, ownProjectId);

        // Linked projects, in action-id order, once each, that this user can reach.
        Map<Integer, Project> linkedProjects = new LinkedHashMap<Integer, Project>();
        for (ActionNext sibling : SharedActionSiblings.resolve(session, action)) {
            int projectId = sibling.getProjectId();
            if (projectId <= 0 || projectId == ownProjectId || linkedProjects.containsKey(Integer.valueOf(projectId))) {
                continue;
            }
            Project project = SessionAccess.project(session, sibling);
            if (project == null || project.getWorkspaceId() == null
                    || !WorkspaceRegistry.hasActiveMembership(session, project.getWorkspaceId().intValue(),
                            webUser.getWebUserId())) {
                continue;
            }
            linkedProjects.put(Integer.valueOf(projectId), project);
        }
        Map<Integer, List<ProjectFolder>> linkedFolders = new LinkedHashMap<Integer, List<ProjectFolder>>();
        for (Integer projectId : linkedProjects.keySet()) {
            linkedFolders.put(projectId, folderService.list(session, projectId.intValue()));
        }
        return choose(own, ownFolders, linkedProjects, linkedFolders);
    }

    /**
     * The rule, without the database: exactly one linked project with a primary folder wins;
     * otherwise the action's own primary; with no own primary, the first linked primary.
     */
    static ActionFolders choose(Project own, List<ProjectFolder> ownFolders, Map<Integer, Project> linkedProjects,
            Map<Integer, List<ProjectFolder>> linkedFolders) {
        List<Entry> all = new ArrayList<Entry>();
        Entry ownPrimary = null;
        List<Entry> linkedPrimaries = new ArrayList<Entry>();
        for (ProjectFolder folder : ownFolders) {
            Entry entry = new Entry(folder, own, false);
            all.add(entry);
            if (ownPrimary == null && ProjectFolderService.ROLE_PRIMARY.equals(folder.getFolderRole())) {
                ownPrimary = entry;
            }
        }
        for (Map.Entry<Integer, List<ProjectFolder>> linked : linkedFolders.entrySet()) {
            Project project = linkedProjects.get(linked.getKey());
            boolean primaryTaken = false;
            for (ProjectFolder folder : linked.getValue()) {
                Entry entry = new Entry(folder, project, true);
                all.add(entry);
                if (!primaryTaken && ProjectFolderService.ROLE_PRIMARY.equals(folder.getFolderRole())) {
                    linkedPrimaries.add(entry);
                    primaryTaken = true;
                }
            }
        }
        Entry chosen;
        if (linkedPrimaries.size() == 1) {
            chosen = linkedPrimaries.get(0);
        } else if (ownPrimary != null) {
            chosen = ownPrimary;
        } else {
            chosen = linkedPrimaries.isEmpty() ? null : linkedPrimaries.get(0);
        }
        List<Entry> others = new ArrayList<Entry>();
        for (Entry entry : all) {
            if (entry != chosen) {
                others.add(entry);
            }
        }
        return new ActionFolders(chosen, others);
    }
}
