package org.dandeliondaily.shared.service;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.hibernate.Query;
import org.hibernate.Session;
import org.junit.Before;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionStatus;

public class ActionBlockerServiceTest {

    private final ActionBlockerService service = new ActionBlockerService();
    /** Stored links: blocked id to the ids it waits on. */
    private final Map<Integer, List<Integer>> stored = new HashMap<Integer, List<Integer>>();
    private Session session;

    @Before
    public void setup() {
        session = (Session) Proxy.newProxyInstance(Session.class.getClassLoader(), new Class<?>[] {Session.class},
                (proxy, method, args) -> {
                    if (!"createQuery".equals(method.getName())) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    final Integer[] id = new Integer[1];
                    return Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[] {Query.class},
                            (q, m, a) -> {
                                if ("setInteger".equals(m.getName())) {
                                    id[0] = (Integer) a[1];
                                    return q;
                                }
                                if ("list".equals(m.getName())) {
                                    List<Integer> ids = stored.get(id[0]);
                                    return ids == null ? Collections.emptyList() : ids;
                                }
                                throw new UnsupportedOperationException(m.getName());
                            });
                });
    }

    private static Set<Integer> ids(Integer... ids) {
        return new HashSet<Integer>(Arrays.asList(ids));
    }

    @Test
    public void waitingOnSomethingUnrelatedIsFine() {
        stored.put(2, Arrays.asList(3));
        assertNull(service.cycleError(session, ids(1), ids(2), null));
    }

    @Test
    public void directLoopIsRejected() {
        stored.put(2, Arrays.asList(1));
        assertNotNull(service.cycleError(session, ids(1), ids(2), null));
    }

    @Test
    public void loopThroughOtherActionsIsRejected() {
        stored.put(2, Arrays.asList(3));
        stored.put(3, Arrays.asList(4, 1));
        assertNotNull(service.cycleError(session, ids(1), ids(2), null));
    }

    @Test
    public void aTwinCountsAsTheSameAction() {
        stored.put(2, Arrays.asList(11));
        assertNotNull(service.cycleError(session, ids(1, 11), ids(2), null));
    }

    @Test
    public void earlierChangesInTheBatchReplaceStoredLinks() {
        stored.put(2, Arrays.asList(1));
        Map<Integer, Set<Integer>> pending = ActionBlockerService.newEdgeMap();
        // An earlier change clears what 2 waits on, so 1 may now wait on 2.
        pending.put(2, new HashSet<Integer>());
        assertNull(service.cycleError(session, ids(1), ids(2), pending));
        // A new action (pseudo id -1) made earlier in the batch to wait on 1.
        pending.put(-1, ids(1));
        assertNotNull(service.cycleError(session, ids(1), ids(-1), pending));
    }

    @Test
    public void blockersMustBeOpenNonTemplateActionsInTheWorkspace() {
        ActionNext blocker = new ActionNext();
        blocker.setActionNextId(7);
        blocker.setWorkspaceId(4);
        blocker.setNextActionStatus(ProjectNextActionStatus.READY);
        assertNull(service.blockerError(blocker, 7, 4, ids(1)));
        assertNotNull(service.blockerError(blocker, 7, 5, ids(1)));
        assertNotNull(service.blockerError(blocker, 7, 4, ids(7)));
        assertNotNull(service.blockerError(null, 7, 4, ids(1)));
        blocker.setNextActionStatus(ProjectNextActionStatus.COMPLETED);
        assertNotNull(service.blockerError(blocker, 7, 4, ids(1)));
    }
}
