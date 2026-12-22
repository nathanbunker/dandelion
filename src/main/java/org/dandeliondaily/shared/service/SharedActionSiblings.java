package org.dandeliondaily.shared.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.hibernate.Query;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.doa.ProjectPatchLinkDao;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ActionSetType;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectPatchLink;

/**
 * A linked-project action is one action recorded on each project it is shared
 * with, joined by a SHARED action set. Every edit must reach all of the copies,
 * and no list or result shows them separately: they are an internal detail.
 *
 * <p>The copies stay together only while their projects are linked. Once a
 * project is unlinked, each side keeps its own copy and edits stop crossing.
 */
public final class SharedActionSiblings {

    private SharedActionSiblings() {
    }

    /**
     * Returns the action plus its copies on projects still linked to its own,
     * ordered by id, or just the action when it is not shared. Empty when the
     * action is null.
     */
    public static List<ActionNext> resolve(Session dataSession, ActionNext selectedAction) {
        List<ActionNext> singleAction = new ArrayList<ActionNext>();
        if (selectedAction == null) {
            return singleAction;
        }
        singleAction.add(selectedAction);
        if (selectedAction.getActionSet() == null
                || selectedAction.getActionSet().getActionSetType() != ActionSetType.SHARED) {
            return singleAction;
        }
        Query siblingQuery = dataSession.createQuery(
                "from ActionNext an where an.actionSet.actionSetId = :actionSetId order by an.actionNextId");
        siblingQuery.setParameter("actionSetId", selectedAction.getActionSet().getActionSetId());
        @SuppressWarnings("unchecked")
        List<ActionNext> siblings = siblingQuery.list();
        if (siblings == null || siblings.isEmpty()) {
            return singleAction;
        }
        return stillLinked(dataSession, selectedAction, siblings);
    }

    /**
     * Each linked action once: of several copies of one action, the one in {@code workspaceId} (or
     * the first listed). Keeps the order given.
     */
    public static List<ActionNext> onePerAction(Session dataSession, Collection<ActionNext> actions,
            int workspaceId) {
        List<ActionNext> result = new ArrayList<ActionNext>();
        Set<Integer> covered = new HashSet<Integer>();
        for (ActionNext action : actions) {
            if (covered.contains(Integer.valueOf(action.getActionNextId()))) {
                continue;
            }
            Set<Integer> copyIds = new HashSet<Integer>();
            for (ActionNext copy : resolve(dataSession, action)) {
                copyIds.add(Integer.valueOf(copy.getActionNextId()));
            }
            covered.addAll(copyIds);
            ActionNext chosen = action;
            for (ActionNext other : actions) {
                if (!inWorkspace(chosen, workspaceId) && inWorkspace(other, workspaceId)
                        && copyIds.contains(Integer.valueOf(other.getActionNextId()))) {
                    chosen = other;
                }
            }
            result.add(chosen);
        }
        return result;
    }

    /** The latest change to any copy of the action: differs once any of them is edited. */
    public static Date newestChange(Session dataSession, ActionNext action) {
        Date newest = null;
        for (ActionNext copy : resolve(dataSession, action)) {
            Date changed = copy.getNextChangeDate();
            if (changed != null && (newest == null || changed.getTime() > newest.getTime())) {
                newest = changed;
            }
        }
        return newest;
    }

    private static boolean inWorkspace(ActionNext action, int workspaceId) {
        return action.getWorkspaceId() != null && action.getWorkspaceId().intValue() == workspaceId;
    }

    /** The copies reachable from {@code selected} through project links that still exist. */
    private static List<ActionNext> stillLinked(Session session, ActionNext selected, List<ActionNext> siblings) {
        boolean crossesWorkspaces = false;
        for (ActionNext sibling : siblings) {
            crossesWorkspaces |= differentWorkspace(selected, sibling);
        }
        if (!crossesWorkspaces) {
            // Links only run from a private to a shared workspace, so there is none to have been removed.
            return siblings;
        }
        Set<Integer> reached = new HashSet<Integer>();
        reached.add(Integer.valueOf(selected.getActionNextId()));
        Deque<ActionNext> queue = new ArrayDeque<ActionNext>();
        queue.add(selected);
        while (!queue.isEmpty()) {
            ActionNext from = queue.poll();
            for (ActionNext to : siblings) {
                if (!reached.contains(Integer.valueOf(to.getActionNextId())) && differentWorkspace(from, to)
                        && (links(session, from, to) || links(session, to, from))) {
                    reached.add(Integer.valueOf(to.getActionNextId()));
                    queue.add(to);
                }
            }
        }
        List<ActionNext> linked = new ArrayList<ActionNext>();
        for (ActionNext sibling : siblings) {
            if (reached.contains(Integer.valueOf(sibling.getActionNextId()))) {
                linked.add(sibling);
            }
        }
        return linked;
    }

    private static boolean differentWorkspace(ActionNext one, ActionNext other) {
        return one.getWorkspaceId() != null && other.getWorkspaceId() != null
                && !one.getWorkspaceId().equals(other.getWorkspaceId());
    }

    /**
     * True when the private copy's project has a link that covers the shared copy's project. A
     * closed project is still linked; only removing the link (or tag, or shared workspace) unlinks it.
     */
    private static boolean links(Session session, ActionNext privateCopy, ActionNext sharedCopy) {
        Project project = (Project) session.get(Project.class, Integer.valueOf(privateCopy.getProjectId()));
        if (project == null || !sharedCopy.getWorkspaceId().equals(project.getLinkedPatchWorkspaceId())) {
            return false;
        }
        for (ProjectPatchLink link : new ProjectPatchLinkDao(session).listLinksForProject(project.getProjectId())) {
            if (link.getPatchWorkspaceId() != sharedCopy.getWorkspaceId().intValue()) {
                continue;
            }
            if (ProjectPatchLink.LINK_TYPE_PATCH_ALL.equals(link.getLinkType())) {
                return true;
            }
            if (ProjectPatchLink.LINK_TYPE_DIRECT_PROJECT.equals(link.getLinkType())
                    && link.getLinkedPatchProjectId() != null
                    && link.getLinkedPatchProjectId().intValue() == sharedCopy.getProjectId()) {
                return true;
            }
            if (ProjectPatchLink.LINK_TYPE_PATCH_TAG.equals(link.getLinkType()) && link.getLinkedPatchTagId() != null
                    && hasTag(session, sharedCopy.getProjectId(), link.getLinkedPatchTagId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTag(Session session, int projectId, Integer tagId) {
        Number count = (Number) session.createQuery("select count(*) from ProjectTagMap ptm"
                + " where ptm.projectId = :projectId and ptm.projectTagId = :tagId")
                .setParameter("projectId", Integer.valueOf(projectId))
                .setParameter("tagId", tagId)
                .uniqueResult();
        return count != null && count.intValue() > 0;
    }
}
