package org.dandeliondaily.shared.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.dandeliondaily.dashboard.service.ProjectDisplayLabelService;
import org.dandeliondaily.projecthealth.service.ProjectPatchLinkService;
import org.dandeliondaily.sessions.service.ProjectFolderService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.WorkspaceRegistry;
import org.openimmunizationsoftware.pt.doa.ActionSetDao;
import org.openimmunizationsoftware.pt.doa.ProjectActionDao;
import org.openimmunizationsoftware.pt.doa.ProjectPatchLinkDao;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ActionSet;
import org.openimmunizationsoftware.pt.model.ActionSetType;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectContact;
import org.openimmunizationsoftware.pt.model.ProjectNextActionStatus;
import org.openimmunizationsoftware.pt.model.ProjectPatchLink;
import org.openimmunizationsoftware.pt.model.ProjectTag;
import org.openimmunizationsoftware.pt.model.WebUser;
import org.openimmunizationsoftware.pt.model.Workspace;

/**
 * Shares a private project's action with the shared (patch) projects the
 * private project links to: one copy per shared project, all joined by a
 * SHARED action set, as the dashboard's "Private / Shared: ..." capture does.
 * A private project reaches a shared project through a DIRECT_PROJECT link,
 * a PATCH_TAG link (open projects with the tag) or a PATCH_ALL link (every
 * open project in the shared workspace), resolved when asked, so topics added
 * later are included.
 */
public class LinkedProjectShareService {

    private final ProjectDisplayLabelService projectDisplayLabelService = new ProjectDisplayLabelService();
    private final ProjectPatchLinkService projectPatchLinkService = new ProjectPatchLinkService();
    private final ActionNotesService actionNotesService = new ActionNotesService();

    /** Builds one new, unsaved action for a shared project; the action set and notes are set by the caller. */
    public interface CopyBuilder {
        ActionNext build(Project project);
    }

    /**
     * The open shared projects {@code privateProject} links to, in a shared
     * workspace that is active and of which {@code webUser} is an active member.
     */
    public List<Project> listShareTargets(Session session, WebUser webUser, Project privateProject) {
        List<Project> targets = new ArrayList<Project>();
        if (!canUseLinkedWorkspace(session, webUser, privateProject)) {
            return targets;
        }
        targets.addAll(projectDisplayLabelService.resolveLinkedPatchProjects(session, privateProject));
        return targets;
    }

    /**
     * The shared projects named by {@code projectIds}, each reachable from
     * {@code privateProject}, in the order given.
     *
     * @throws IllegalArgumentException naming the first id that can't be used
     */
    public List<Project> requireTargets(Session session, WebUser webUser, Project privateProject,
            List<Integer> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            throw new IllegalArgumentException("List at least one linked project id.");
        }
        if (privateProject == null || privateProject.getLinkedPatchWorkspaceId() == null) {
            throw new IllegalArgumentException("Project "
                    + (privateProject == null ? "" : "\"" + privateProject.getProjectName() + "\" ")
                    + "has no linked shared projects.");
        }
        if (!canUseLinkedWorkspace(session, webUser, privateProject)) {
            throw new IllegalArgumentException("You are not an active member of the shared workspace that \""
                    + privateProject.getProjectName() + "\" links to.");
        }
        Map<Integer, Project> reachable = new LinkedHashMap<Integer, Project>();
        for (Project project : projectDisplayLabelService.resolveLinkedPatchProjects(session, privateProject)) {
            reachable.put(Integer.valueOf(project.getProjectId()), project);
        }
        List<Project> targets = new ArrayList<Project>();
        Set<Integer> seen = new HashSet<Integer>();
        for (Integer projectId : projectIds) {
            if (projectId == null || !seen.add(projectId)) {
                throw new IllegalArgumentException("Linked project " + projectId + " is listed more than once.");
            }
            Project target = reachable.get(projectId);
            if (target == null) {
                throw new IllegalArgumentException("Project " + projectId + " is not an open shared project linked to \""
                        + privateProject.getProjectName() + "\"; get_project_context lists its linkedProjects.");
            }
            targets.add(target);
        }
        return targets;
    }

    /** True when {@code privateProject} links to {@code sharedProject} through any link type. */
    public boolean reaches(Session session, Project privateProject, Project sharedProject) {
        if (privateProject == null || sharedProject == null || privateProject.getLinkedPatchWorkspaceId() == null
                || sharedProject.getWorkspaceId() == null
                || !privateProject.getLinkedPatchWorkspaceId().equals(sharedProject.getWorkspaceId())) {
            return false;
        }
        for (Project project : projectDisplayLabelService.resolveLinkedPatchProjects(session, privateProject)) {
            if (project.getProjectId() == sharedProject.getProjectId()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records {@code action} on each target project it isn't already on. A
     * STANDARD action becomes SHARED first. Must run inside the caller's open
     * transaction.
     *
     * @return the new copies, in target order; empty when it was already on every target
     */
    public List<ActionNext> share(Session session, WebUser webUser, ActionNext action, List<Project> targets,
            CopyBuilder builder, String notes) {
        List<ActionNext> created = new ArrayList<ActionNext>();
        if (action == null || targets == null || targets.isEmpty()) {
            return created;
        }
        Set<Integer> onProjects = new HashSet<Integer>();
        for (ActionNext sibling : SharedActionSiblings.resolve(session, action)) {
            onProjects.add(Integer.valueOf(sibling.getProjectId()));
        }
        ActionSet sharedSet = action.getActionSet();
        for (Project target : targets) {
            if (target == null || !onProjects.add(Integer.valueOf(target.getProjectId()))) {
                continue;
            }
            if (sharedSet == null || sharedSet.getActionSetType() != ActionSetType.SHARED) {
                sharedSet = new ActionSetDao(session).createActionSet(webUser, ActionSetType.SHARED);
                action.setActionSet(sharedSet);
                session.saveOrUpdate(action);
            }
            ActionNext copy = builder.build(target);
            copy.setActionSet(sharedSet);
            actionNotesService.initialize(copy, notes);
            session.save(copy);
            created.add(copy);
        }
        return created;
    }

    /** A copy builder that repeats {@code source}'s fields on a shared project, owned by {@code webUser}. */
    public CopyBuilder copyOf(final Session session, final WebUser webUser, final ActionNext source) {
        return new CopyBuilder() {
            public ActionNext build(Project project) {
                ActionNext copy = new ActionNext();
                copy.setProject(project);
                copy.setProjectId(project.getProjectId());
                copy.setWorkspaceId(project.getWorkspaceId());
                ProjectContact owner = webUser.getProjectContact();
                if (owner == null) {
                    owner = (ProjectContact) session.get(ProjectContact.class, Integer.valueOf(webUser.getContactId()));
                }
                copy.setContact(owner);
                copy.setContactId(Integer.valueOf(webUser.getContactId()));
                copy.setNextActionType(source.getNextActionType());
                copy.setNextDescription(source.getNextDescription());
                copy.setNextSummary(source.getNextSummary());
                copy.setNextTimeEstimate(source.getNextTimeEstimate());
                copy.setNextContactId(source.getNextContactId());
                copy.setNextActionStatus(ProjectNextActionStatus.READY);
                copy.setNextActionDate(source.getNextActionDate());
                copy.setNextDeadlineDate(source.getNextDeadlineDate());
                copy.setNextTargetDate(source.getNextTargetDate());
                copy.setLinkUrl(source.getLinkUrl());
                copy.setPerformedByAgent(source.getPerformedByAgent());
                copy.setAttentionMode(source.getAttentionMode());
                copy.setPriorityLevel(source.getPriorityLevel());
                copy.setNextChangeDate(source.getNextChangeDate() == null ? new Date() : source.getNextChangeDate());
                boolean billable = ProjectActionDao.isBillable(session, project);
                copy.setBillable(billable);
                copy.setTimeSlot(billable ? null : source.getTimeSlot());
                return copy;
            }
        };
    }

    /**
     * The private project's links for MCP: one entry per link, with the open
     * shared projects it currently resolves to. Empty when it has no links.
     */
    public List<Map<String, Object>> describeLinks(Session session, WebUser webUser, Project privateProject) {
        List<Map<String, Object>> links = new ArrayList<Map<String, Object>>();
        if (privateProject == null || privateProject.getLinkedPatchWorkspaceId() == null) {
            return links;
        }
        int patchWorkspaceId = privateProject.getLinkedPatchWorkspaceId().intValue();
        Workspace workspace = (Workspace) session.get(Workspace.class, Integer.valueOf(patchWorkspaceId));
        boolean usable = canUseLinkedWorkspace(session, webUser, privateProject);
        ProjectFolderService folderService = new ProjectFolderService();
        for (ProjectPatchLink link : new ProjectPatchLinkDao(session).listLinksForProject(privateProject.getProjectId())) {
            if (link == null || link.getPatchWorkspaceId() != patchWorkspaceId) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("linkType", link.getLinkType());
            entry.put("sharedWorkspaceId", Integer.valueOf(patchWorkspaceId));
            entry.put("sharedWorkspaceName", workspace == null ? null : workspace.getWorkspaceName());
            if (ProjectPatchLink.LINK_TYPE_PATCH_TAG.equals(link.getLinkType()) && link.getLinkedPatchTagId() != null) {
                ProjectTag tag = (ProjectTag) session.get(ProjectTag.class, link.getLinkedPatchTagId());
                entry.put("tag", tag == null ? null : tag.getTagName());
            }
            entry.put("canShareActions", Boolean.valueOf(usable));
            List<Map<String, Object>> projects = new ArrayList<Map<String, Object>>();
            for (Project project : resolveLink(session, privateProject, link)) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("projectId", Integer.valueOf(project.getProjectId()));
                item.put("projectName", project.getProjectName());
                item.put("projectStatus", project.getProjectStatus());
                item.put("externalSourceKey", project.getExternalSourceKey());
                item.put("externalProjectId", project.getExternalProjectId());
                Object primary = folderService.describe(session, project.getProjectId()).get("primaryFolder");
                item.put("primaryFolder", primary);
                projects.add(item);
            }
            entry.put("projects", projects);
            links.add(entry);
        }
        return links;
    }

    /** The caller's projects among {@code candidates} that link to {@code sharedProject}, in candidate order. */
    public List<Project> listPrivateProjectsReaching(Session session, Project sharedProject, List<Project> candidates) {
        Set<Project> reaching = new LinkedHashSet<Project>();
        if (candidates == null) {
            return new ArrayList<Project>();
        }
        for (Project candidate : candidates) {
            if (reaches(session, candidate, sharedProject)) {
                reaching.add(candidate);
            }
        }
        return new ArrayList<Project>(reaching);
    }

    private List<Project> resolveLink(Session session, Project privateProject, ProjectPatchLink link) {
        // resolveLinkedPatchProjects works per project, so resolve the full set
        // and keep the projects this one link reaches.
        List<Project> all = projectDisplayLabelService.resolveLinkedPatchProjects(session, privateProject);
        if (ProjectPatchLink.LINK_TYPE_PATCH_ALL.equals(link.getLinkType())) {
            return all;
        }
        List<Project> matched = new ArrayList<Project>();
        for (Project project : all) {
            if (ProjectPatchLink.LINK_TYPE_DIRECT_PROJECT.equals(link.getLinkType())) {
                if (link.getLinkedPatchProjectId() != null
                        && link.getLinkedPatchProjectId().intValue() == project.getProjectId()) {
                    matched.add(project);
                }
            } else if (ProjectPatchLink.LINK_TYPE_PATCH_TAG.equals(link.getLinkType())
                    && link.getLinkedPatchTagId() != null && hasTag(session, project, link.getLinkedPatchTagId())) {
                matched.add(project);
            }
        }
        return matched;
    }

    private boolean hasTag(Session session, Project project, Integer tagId) {
        Number count = (Number) session.createQuery("select count(*) from ProjectTagMap ptm"
                + " where ptm.projectId = :projectId and ptm.projectTagId = :tagId")
                .setParameter("projectId", Integer.valueOf(project.getProjectId()))
                .setParameter("tagId", tagId)
                .uniqueResult();
        return count != null && count.intValue() > 0;
    }

    private boolean canUseLinkedWorkspace(Session session, WebUser webUser, Project privateProject) {
        if (session == null || webUser == null || privateProject == null
                || privateProject.getLinkedPatchWorkspaceId() == null) {
            return false;
        }
        int patchWorkspaceId = privateProject.getLinkedPatchWorkspaceId().intValue();
        return projectPatchLinkService.validatePatchAllLink(session, patchWorkspaceId) == null
                && WorkspaceRegistry.hasActiveMembership(session, patchWorkspaceId, webUser.getWebUserId());
    }
}
