package org.dandeliondaily.sessions.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectContact;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * Opt-in: lifecycle, race and atomicity checks against a real MySQL schema. Never the app database.
 * Prepare a disposable schema with the current structure and v5.17 applied, e.g.
 *
 * <pre>
 * mysql -e "CREATE DATABASE as_test_m2"
 * mysqldump --no-data dandelion | mysql as_test_m2
 * mysql as_test_m2 &lt; src/db/v5.17.sql
 * DANDELION_AS_TEST_JDBC_URL="jdbc:mysql://127.0.0.1:3306/as_test_m2?useSSL=false&amp;allowPublicKeyRetrieval=true"
 * DANDELION_AS_TEST_USER=root MYSQL_PWD=... mvn test -Dtest=ActionSessionsPersistenceTest
 * </pre>
 *
 * Each test wipes and reseeds the fixture rows it needs.
 */
public class ActionSessionsPersistenceTest {

    private static SessionFactory factory;
    private static String url;
    private static String user;
    private static String password;

    static final int USER_ID = 900001;
    static final int CONTACT_ID = 900001;
    static final int OTHER_USER_ID = 900002;
    static final int OTHER_CONTACT_ID = 900002;
    static final int WORKSPACE_ID = 900001;
    static final int PROJECT_ID = 900010;
    static final int OTHER_PROJECT_ID = 900011;
    static final int PERSONAL_PROJECT_ID = 900012;
    static final int CLIENT_ID = 900001;

    private final AgentRunService runService = new AgentRunService();
    private final LaunchService launchService = new LaunchService();
    private final SessionCommandService commandService = new SessionCommandService();
    private final CloseOutService closeOutService = new CloseOutService();

    @BeforeClass
    public static void connect() {
        url = System.getenv("DANDELION_AS_TEST_JDBC_URL");
        Assume.assumeTrue("Requires an isolated local as_test_* schema.", url != null);
        if (!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/as_test_[a-z0-9]+(\\?.*)?")) {
            throw new IllegalStateException("Never run this test on the application database.");
        }
        user = System.getenv("DANDELION_AS_TEST_USER");
        password = System.getenv("MYSQL_PWD");
        Configuration config = new Configuration().configure();
        config.setProperty("hibernate.connection.url", url);
        config.setProperty("hibernate.connection.username", user);
        config.setProperty("hibernate.connection.password", password == null ? "" : password);
        config.setProperty("connection.password", password == null ? "" : password);
        config.setProperty("hibernate.show_sql", "false");
        // As in the webapp, where Bean Validation on the classpath turns Hibernate's own null checks off
        // (the timer saves bill entries with no category code).
        config.setProperty("hibernate.check_nullability", "false");
        factory = config.buildSessionFactory();
    }

    @AfterClass
    public static void close() {
        if (factory != null) {
            factory.close();
        }
    }

    // ------------------------------------------------------------------ fixtures

    @Before
    public void seed() throws SQLException {
        exec("delete from agent_run", "delete from agent_prep_target", "delete from action_agent_config",
                "delete from action_session", "delete from action_launch", "delete from project_folder",
                "delete from bill_entry", "delete from action_taken", "delete from action_change_log",
                "delete from action_next_blocker", "delete from action_next", "delete from action_set",
                "delete from project_patch_link", "delete from project", "delete from workspace_member", "delete from workspace",
                "delete from web_user", "delete from project_contact", "delete from bill_code",
                "delete from agent_account", "insert into agent_account (account_key, display_name, sort_order) values"
                        + " ('personal', 'Personal', 1), ('aira', 'AIRA', 2)", "delete from tracker_keys where key_id = 'as-fixture'");
        exec("insert into project_contact (contact_id, name_last, name_first) values (" + CONTACT_ID + ", 'Fixture', 'AS'),"
                + " (" + OTHER_CONTACT_ID + ", 'Other', 'AS')");
        exec("insert into web_user (web_user_id, username, contact_id, created_date) values (" + USER_ID
                + ", 'as-fixture', " + CONTACT_ID + ", now()), (" + OTHER_USER_ID + ", 'as-other', " + OTHER_CONTACT_ID
                + ", now())");
        exec("insert into workspace (workspace_id, workspace_name, workspace_type, created_by_web_user_id, workspace_status, created_date)"
                + " values (" + WORKSPACE_ID + ", '[AS-FIXTURE] ws', 'PRIVATE', " + USER_ID + ", 'ACTIVE', now())");
        exec("insert into project (project_id, project_name, web_user_id, workspace_id, bill_code) values ("
                + PROJECT_ID + ", '[AS-FIXTURE] Work Hygiene', " + USER_ID + ", " + WORKSPACE_ID + ", null), ("
                + OTHER_PROJECT_ID + ", '[AS-FIXTURE] Linked', " + USER_ID + ", " + WORKSPACE_ID + ", null), ("
                + PERSONAL_PROJECT_ID + ", '[AS-FIXTURE] Personal Hygene', " + USER_ID + ", " + WORKSPACE_ID + ", null)");
        exec("insert into project_folder (project_id, folder_role, primary_project_id, root_key, relative_path, sort_order) values ("
                + PROJECT_ID + ", 'PRIMARY', " + PROJECT_ID + ", 'dev', 'as-fixtures/work-hygiene', 0), ("
                + PERSONAL_PROJECT_ID + ", 'PRIMARY', " + PERSONAL_PROJECT_ID + ", 'dev', 'as-fixtures/personal-hygene', 0)");
    }

    private void exec(String... sqls) throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            Statement s = c.createStatement();
            s.execute("set foreign_key_checks = 0");
            for (String sql : sqls) {
                s.execute(sql);
            }
            s.execute("set foreign_key_checks = 1");
        } finally {
            c.close();
        }
    }

    private long count(String sql) throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            ResultSet rs = c.createStatement().executeQuery(sql);
            rs.next();
            return rs.getLong(1);
        } finally {
            c.close();
        }
    }

    private String string(String sql) throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            ResultSet rs = c.createStatement().executeQuery(sql);
            return rs.next() ? rs.getString(1) : null;
        } finally {
            c.close();
        }
    }

    /** Every action_next row as text, to prove an atomic failure changed nothing. */
    private String snapshot() throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            ResultSet rs = c.createStatement().executeQuery("select action_next_id, next_action_status, next_description, "
                    + "next_action_date, next_change_date, (select group_concat(blocker_action_next_id) from action_next_blocker "
                    + "where blocked_action_next_id = action_next.action_next_id), next_notes from action_next order by action_next_id");
            StringBuilder sb = new StringBuilder();
            while (rs.next()) {
                for (int i = 1; i <= 7; i++) {
                    sb.append(rs.getString(i)).append('|');
                }
                sb.append('\n');
            }
            sb.append(count("select count(*) from action_taken")).append(" taken\n");
            return sb.toString();
        } finally {
            c.close();
        }
    }

    private static LocalDate today() {
        return LocalDate.now(TimeZone.getTimeZone(WebUser.AMERICA_DENVER).toZoneId());
    }

    /**
     * An action; a stand-alone agent action is made unattended work (a test workload), since the
     * runner only takes agent actions with an unattended workload. See attendedAction.
     */
    private int action(int projectId, String description, LocalDate date, String agent, Integer templateId)
            throws SQLException {
        int id = action(projectId, description, date, agent, templateId, null, null);
        if (agent != null && templateId == null) {
            exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode) values (" + id
                    + ", 'test-unattended', 'SAME_PROJECT_REVIEW')");
        }
        return id;
    }

    /** An agent action with no unattended workload: the person starts it and watches. */
    private int attendedAction(String description, String workloadKey) throws SQLException {
        int id = action(PROJECT_ID, description, today(), "claude-code", null, null, null);
        if (workloadKey != null) {
            exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode) values (" + id
                    + ", '" + workloadKey + "', 'SAME_PROJECT_REVIEW')");
        }
        return id;
    }

    private int action(int projectId, String description, LocalDate date, String agent, Integer templateId,
            String templateType, Integer actionSetId) throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            PreparedStatement ps = c.prepareStatement("insert into action_next (project_id, contact_id, workspace_id, "
                    + "next_action_status, next_change_date, next_description, next_action_type, next_time_estimate, "
                    + "priority_level, billable, next_action_date, completion_order, reschedule_locked, performed_by_agent, "
                    + "template_action_next_id, template_type, action_set_id, next_notes, link_url) "
                    + "values (?, ?, ?, 'R', '2026-01-01 08:00:00', ?, 'WILL', 15, 1, 'N', ?, 0, 'N', ?, ?, ?, ?, ?, '')",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, projectId);
            ps.setInt(2, CONTACT_ID);
            ps.setInt(3, WORKSPACE_ID);
            ps.setString(4, "[AS-FIXTURE] " + description);
            ps.setDate(5, date == null ? null : java.sql.Date.valueOf(date));
            ps.setString(6, agent);
            ps.setObject(7, templateId);
            ps.setString(8, templateType);
            ps.setObject(9, actionSetId);
            ps.setString(10, "Original notes for " + description);
            ps.executeUpdate();
            ResultSet keys = ps.getGeneratedKeys();
            keys.next();
            return keys.getInt(1);
        } finally {
            c.close();
        }
    }

    interface Work<T> {
        T run(Session session, WebUser webUser);
    }

    /** One "request": its own session and transaction; refusals roll back like the resources do. */
    private <T> T request(int webUserId, Work<T> work) {
        Session session = factory.openSession();
        Transaction tx = session.beginTransaction();
        try {
            WebUser webUser = (WebUser) session.get(WebUser.class, Integer.valueOf(webUserId));
            webUser.setTimeZone(TimeZone.getTimeZone(WebUser.AMERICA_DENVER));
            webUser.setProjectContact((ProjectContact) session.get(ProjectContact.class,
                    Integer.valueOf(webUser.getContactId())));
            T result = work.run(session, webUser);
            tx.commit();
            return result;
        } catch (RuntimeException e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw e;
        } finally {
            session.close();
        }
    }

    private <T> T request(Work<T> work) {
        return request(USER_ID, work);
    }

    private AgentRunService.Outcome claim(final int actionId, final Date now) {
        return request(new Work<AgentRunService.Outcome>() {
            public AgentRunService.Outcome run(Session session, WebUser webUser) {
                return runService.claim(session, webUser, WORKSPACE_ID, CLIENT_ID, actionId, now);
            }
        });
    }

    private AgentRunService.Outcome complete(final String token, final Date now) {
        return request(new Work<AgentRunService.Outcome>() {
            public AgentRunService.Outcome run(Session session, WebUser webUser) {
                AgentRunService.Completion completion = new AgentRunService.Completion();
                completion.completionDescription = "Prepared the workday";
                completion.outcomeNote = "Found 3 meetings";
                completion.handoffNotes = "Summary: 3 meetings; proposed Outlook batch; questions.";
                return runService.complete(session, webUser, WORKSPACE_ID, token, completion, now);
            }
        });
    }

    private AgentRunService.Outcome failRun(final String token, final String error, final Date now) {
        return request(new Work<AgentRunService.Outcome>() {
            public AgentRunService.Outcome run(Session session, WebUser webUser) {
                return runService.fail(session, webUser, WORKSPACE_ID, token, error, null, now);
            }
        });
    }

    private List<Integer> eligible() {
        return request(new Work<List<Integer>>() {
            @SuppressWarnings("unchecked")
            public List<Integer> run(Session session, WebUser webUser) {
                List<Integer> ids = new ArrayList<Integer>();
                Map<String, Object> list = runService.listEligible(session, webUser, WORKSPACE_ID, null, new Date());
                for (Map<String, Object> item : (List<Map<String, Object>>) list.get("eligible")) {
                    ids.add((Integer) item.get("actionNextId"));
                }
                return ids;
            }
        });
    }

    private static String token(AgentRunService.Outcome outcome) {
        return (String) outcome.body.get("attemptToken");
    }

    // ------------------------------------------------------------------ claims (AC-73, AC-76)

    @Test
    public void neverMoreThanThreeActiveClaimsAndOneWinnerPerAction() throws Exception {
        final List<Integer> ids = new ArrayList<Integer>();
        for (int i = 0; i < 5; i++) {
            ids.add(Integer.valueOf(action(PROJECT_ID, "prep " + i, today(), "claude-code", null)));
        }
        action(PROJECT_ID, "future prep", today().plusDays(1), "claude-code", null);
        action(PROJECT_ID, "human work", today(), null, null);
        assertEquals("only due agent actions", ids, eligible());

        ExecutorService pool = Executors.newFixedThreadPool(10);
        final CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<Future<Integer>>();
        for (int i = 0; i < 10; i++) {
            final int actionId = ids.get(i % 5).intValue();
            results.add(pool.submit(new Callable<Integer>() {
                public Integer call() throws Exception {
                    start.await();
                    try {
                        return Integer.valueOf(claim(actionId, new Date()).status);
                    } catch (SessionException refused) {
                        return Integer.valueOf(refused.getStatus());
                    }
                }
            }));
        }
        start.countDown();
        int won = 0;
        for (Future<Integer> f : results) {
            if (f.get().intValue() == 200) {
                won++;
            }
        }
        pool.shutdown();
        assertEquals(3, won);
        assertEquals(3, count("select count(*) from agent_run where run_status in ('CLAIMED','RUNNING')"));
        assertEquals("one winner per action", 3,
                count("select count(distinct action_next_id) from agent_run where run_status in ('CLAIMED','RUNNING')"));
    }

    // ------------------------------------------------------------------ success, replay, no time (AC-46, AC-71, AC-88)

    @Test
    public void successHandsOffToOneReviewRecordsNoTimeAndReplaysAfterCommit() throws Exception {
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        AgentRunService.Outcome claimed = claim(prep, new Date());
        assertEquals(200, claimed.status);
        assertEquals("dev", ((Map<?, ?>) claimed.body.get("folder")).get("root"));
        AgentRunService.Outcome done = complete(token(claimed), new Date());
        assertEquals(200, done.status);
        int review = ((Integer) done.body.get("reviewActionNextId")).intValue();
        assertEquals("C", string("select next_action_status from action_next where action_next_id = " + prep));
        assertEquals(String.valueOf(prep), string("select follows_action_next_id from action_next where action_next_id = " + review));
        assertEquals(today().toString(), string("select next_action_date from action_next where action_next_id = " + review));
        assertEquals(claimed.body.get("sessionId"), string("select session_id from action_session where action_next_id = " + review));
        assertEquals(0, count("select count(*) from bill_entry"));

        // The response was lost; the retry gets the committed result and changes nothing.
        String before = snapshot();
        AgentRunService.Outcome replay = complete(token(claimed), new Date());
        assertEquals(Boolean.TRUE, replay.body.get("replayed"));
        assertEquals(Integer.valueOf(review), replay.body.get("reviewActionNextId"));
        // A crash report arriving after the commit never turns success into failure.
        AgentRunService.Outcome lateFail = failRun(token(claimed), "runner crashed after commit", new Date());
        assertEquals(409, lateFail.status);
        assertEquals(before, snapshot());
        assertEquals("SUCCEEDED", string("select run_status from agent_run where attempt_token = '" + token(claimed) + "'"));
        assertFalse(eligible().contains(Integer.valueOf(prep)));
    }

    // ------------------------------------------------------------------ attended agent work

    @Test
    public void attendedAgentWorkIsNeverClaimed() throws Exception {
        int noConfig = attendedAction("Watched work, no config", null);
        int defaultWorkload = attendedAction("Watched work, default workload", "default");
        int unattended = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        assertEquals(java.util.Arrays.asList(Integer.valueOf(unattended)), eligible());
        for (int id : new int[] { noConfig, defaultWorkload }) {
            try {
                claim(id, new Date());
                fail("attended action " + id + " was claimed");
            } catch (SessionException refused) {
                assertEquals(409, refused.getStatus());
            }
        }
        assertEquals(0, count("select count(*) from agent_run where action_next_id in (" + noConfig + ", "
                + defaultWorkload + ")"));
        // The agent-key work list (MCP) still shows attended work for a person to start.
        List<Integer> listed = request(new Work<List<Integer>>() {
            public List<Integer> run(Session session, WebUser webUser) {
                List<Integer> ids = new ArrayList<Integer>();
                for (org.openimmunizationsoftware.pt.model.ActionNext a : new EligibleAgentWorkService()
                        .eligibleWithoutSync(session, webUser, WORKSPACE_ID, "claude-code", today())) {
                    ids.add(Integer.valueOf(a.getActionNextId()));
                }
                return ids;
            }
        });
        assertTrue(listed.containsAll(java.util.Arrays.asList(Integer.valueOf(noConfig),
                Integer.valueOf(defaultWorkload), Integer.valueOf(unattended))));
    }

    // ------------------------------------------------------------------ failure, retry (AC-69, AC-70)

    @Test
    public void failureIsRecordedOnTheSourceWithRetryAndCreatesNoAction() throws Exception {
        int prep = action(PROJECT_ID, "Prepare daily triage", today().minusDays(1), "claude-code", null);
        long actionsBefore = count("select count(*) from action_next");
        AgentRunService.Outcome claimed = claim(prep, new Date());
        AgentRunService.Outcome failed = failRun(token(claimed),
                "Feed fetch failed for https://calendar.example.com/secret/feed.ics?k=abc", new Date());
        assertEquals(200, failed.status);
        assertNull(failed.body.get("failureActionNextId"));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + prep));
        String notes = string("select next_notes from action_next where action_next_id = " + prep);
        assertTrue(notes, notes.startsWith("Original notes"));
        assertTrue(notes, notes.contains("Agent run failed"));
        assertTrue(notes, notes.contains("Retry"));
        assertFalse("redacted", notes.contains("feed.ics"));
        assertEquals("no new action", actionsBefore, count("select count(*) from action_next"));
        assertEquals(0, count("select count(*) from agent_run where run_status in ('CLAIMED','RUNNING')"));
        // Repeating the report adds nothing.
        failRun(token(claimed), "again", new Date());
        assertEquals(actionsBefore, count("select count(*) from action_next"));
        assertFalse("no reclaim before Retry", eligible().contains(Integer.valueOf(prep)));
        final int source = prep;
        Map<String, Object> lastRun = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return runService.describeLastRun(session, webUser, source);
            }
        });
        assertEquals(Boolean.TRUE, lastRun.get("retryable"));
        request(new Work<Integer>() {
            public Integer run(Session session, WebUser webUser) {
                return Integer.valueOf(runService.retry(session, webUser, WORKSPACE_ID, source, new Date()));
            }
        });
        assertTrue("Retry makes it eligible", eligible().contains(Integer.valueOf(prep)));
        assertEquals(200, claim(prep, new Date()).status);
    }

    @Test
    public void successAfterRetryResolvesTheEarlierFailureNotice() throws Exception {
        // A failure action left by an older version (before failures stayed on the source).
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        AgentRunService.Outcome first = claim(prep, new Date());
        failRun(token(first), "temporary problem", new Date());
        final int notice = action(PROJECT_ID, "Prepare daily triage - agent run failed, see notes", today(), null, null);
        exec("update agent_run set failure_action_next_id = " + notice + " where attempt_token = '" + token(first) + "'");
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + notice));
        request(new Work<Integer>() {
            public Integer run(Session session, WebUser webUser) {
                return Integer.valueOf(runService.retry(session, webUser, WORKSPACE_ID, notice, new Date()));
            }
        });
        AgentRunService.Outcome second = claim(prep, new Date());
        AgentRunService.Outcome done = complete(token(second), new Date());
        assertEquals(java.util.Arrays.asList(Integer.valueOf(notice)), done.body.get("resolvedFailureActionNextIds"));
        assertEquals("C", string("select next_action_status from action_next where action_next_id = " + notice));
        assertTrue(string("select action_description from action_taken where action_set_id = (select action_set_id "
                + "from action_next where action_next_id = " + notice + ")").startsWith("Resolved by agent run "));
        assertEquals(0, count("select count(*) from bill_entry"));
    }

    @Test
    public void resumingAHandoffKeepsItMarkedAsTheHandoff() throws Exception {
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        AgentRunService.Outcome claimed = claim(prep, new Date());
        AgentRunService.Outcome done = complete(token(claimed), new Date());
        final int review = ((Integer) done.body.get("reviewActionNextId")).intValue();
        final String sessionId = (String) claimed.body.get("sessionId");
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return new ActionSessionService().save(session, review, "claude-code", "personal", sessionId, "dev", "x",
                        Integer.valueOf(42), null, ActionSessionService.SOURCE_LAUNCH, new Date());
            }
        });
        assertEquals("HANDOFF", string("select source from action_session where action_next_id = " + review));
        assertEquals(42, count("select launch_id from action_session where action_next_id = " + review));
    }

    // ------------------------------------------------------------------ expiry (AC-72)

    @Test
    public void expiredLeaseIsVisibleAndLateWritesAreRejected() throws Exception {
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        Date claimedAt = new Date();
        AgentRunService.Outcome claimed = claim(prep, claimedAt);
        Date late = new Date(claimedAt.getTime() + AgentRunService.LEASE_MS + 60000L);
        AgentRunService.Outcome result = complete(token(claimed), late);
        assertEquals(409, result.status);
        assertEquals("EXPIRED", string("select run_status from agent_run where attempt_token = '" + token(claimed) + "'"));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + prep));
        assertEquals("no failure action", 0, count("select count(*) from action_next where follows_action_next_id = "
                + prep));
        assertTrue(string("select next_notes from action_next where action_next_id = " + prep)
                .contains("Agent run expired"));
        try {
            complete(token(claimed), new Date(late.getTime() + 1000));
            fail("late write accepted");
        } catch (SessionException refused) {
            assertEquals(409, refused.getStatus());
        }
        assertEquals(0, count("select count(*) from bill_entry"));
    }

    // ------------------------------------------------------------------ attach to a human instance (AC-46, AC-47, AC-56, AC-57)

    private int[] attachFixture(LocalDate prepDate, LocalDate targetDate) throws SQLException {
        int humanTemplate = action(PROJECT_ID, "plan work for today", null, null, null, "D", null);
        int prepTemplate = action(PROJECT_ID, "Prepare my workday", null, "claude-code", null, "D", null);
        exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode, handoff_project_id, handoff_template_id)"
                + " values (" + prepTemplate + ", 'work-hygiene-prep', 'ATTACH_TEMPLATE_INSTANCE', " + PROJECT_ID + ", "
                + humanTemplate + ")");
        int target = action(PROJECT_ID, "plan work for today", targetDate, null, Integer.valueOf(humanTemplate));
        int prep = action(PROJECT_ID, "Prepare my workday", prepDate, "claude-code", Integer.valueOf(prepTemplate));
        return new int[] { prep, target, humanTemplate };
    }

    @Test
    public void attachKeepsTheHumanInstanceAndAddsOneHandoff() throws Exception {
        int[] f = attachFixture(today(), today());
        int prep = f[0];
        int target = f[1];
        String targetBefore = string("select concat_ws('|', action_next_id, next_description, next_action_date, contact_id,"
                + " next_time_estimate, link_url, coalesce(follows_action_next_id,'-')) from action_next where action_next_id = " + target);
        AgentRunService.Outcome claimed = claim(prep, new Date());
        assertEquals(Integer.valueOf(target), ((Map<?, ?>) claimed.body.get("handoff")).get("targetActionNextId"));
        AgentRunService.Outcome done = complete(token(claimed), new Date());
        assertEquals(Integer.valueOf(target), done.body.get("reviewActionNextId"));
        assertEquals(targetBefore, string("select concat_ws('|', action_next_id, next_description, next_action_date, contact_id,"
                + " next_time_estimate, link_url, coalesce(follows_action_next_id,'-')) from action_next where action_next_id = " + target));
        String notes = string("select next_notes from action_next where action_next_id = " + target);
        assertTrue(notes, notes.startsWith("Original notes for plan work for today"));
        assertTrue(notes.contains("Summary: 3 meetings"));
        assertEquals("no new review action", 0, count("select count(*) from action_next where follows_action_next_id = " + prep));
        assertEquals("HANDOFF", string("select source from action_session where action_next_id = " + target));
        // Running the prep again finds nothing to do: one handoff, same id, no duplicated notes.
        assertFalse(eligible().contains(Integer.valueOf(prep)));
        complete(token(claimed), new Date());
        assertEquals(notes, string("select next_notes from action_next where action_next_id = " + target));
        assertEquals(0, count("select count(*) from bill_entry"));
    }

    @Test
    public void liveAttemptReadsItsPlanningSnapshotOnly() throws Exception {
        int[] f = attachFixture(today(), today());
        final AgentRunService.Outcome claimed = claim(f[0], new Date());
        Map<String, Object> ctx = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return new RunScopedReadsService().context(session, webUser, WORKSPACE_ID, token(claimed), new Date());
            }
        });
        assertEquals(today().toString(), ctx.get("planningDate"));
        assertNotNull(ctx.get("planning"));
        assertNotNull(ctx.get("dayAvailability"));
        complete(token(claimed), new Date());
        try {
            request(new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    return new RunScopedReadsService().context(session, webUser, WORKSPACE_ID, token(claimed), new Date());
                }
            });
            fail("finished attempt read the snapshot");
        } catch (SessionException expected) {
            assertEquals(409, expected.getStatus());
        }
    }

    @Test
    public void missingClosedOrOccupiedTargetFailsAndLeavesItAlone() throws Exception {
        int[] f = attachFixture(today(), today());
        exec("update action_next set next_action_status = 'C' where action_next_id = " + f[1]);
        AgentRunService.Outcome closed = claim(f[0], new Date());
        assertEquals(422, closed.status);
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + f[0]));

        seed();
        f = attachFixture(today(), today());
        exec("insert into action_session (action_next_id, agent_key, session_id, root_key, relative_path, saved_date, launch_id,"
                + " session_state, source) values (" + f[1] + ", 'claude-code', '11111111-1111-1111-1111-111111111111', 'dev', 'x', now(), 7,"
                + " 'ACTIVE', 'LAUNCH')");
        AgentRunService.Outcome occupied = claim(f[0], new Date());
        assertEquals(422, occupied.status);
        assertEquals("his link untouched", "11111111-1111-1111-1111-111111111111",
                string("select session_id from action_session where action_next_id = " + f[1]));
    }

    @Test
    public void yesterdaysPrepNeverTakesTodaysInstance() throws Exception {
        int[] f = attachFixture(today().minusDays(1), today());
        AgentRunService.Outcome claimed = claim(f[0], new Date());
        assertEquals(422, claimed.status);
        assertNull(string("select session_id from action_session where action_next_id = " + f[1]));
        assertTrue(string("select error_text from agent_run").contains(today().minusDays(1).toString()));
    }

    // ------------------------------------------------------------------ per-target preps (AC-59, AC-60)

    @Test
    public void oneGmailPrepPerOpenOccurrenceFollowingItsTarget() throws Exception {
        int clearEmail = action(PROJECT_ID, "clear personal email", null, null, null, "W", null);
        int gmailPrep = action(PERSONAL_PROJECT_ID, "Triage personal Gmail", null, "claude-code", null, "W", null);
        exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode, handoff_template_id)"
                + " values (" + gmailPrep + ", 'gmail-triage', 'PER_TARGET_INSTANCE', " + clearEmail + ")");
        int todays = action(PROJECT_ID, "clear personal email", today(), null, Integer.valueOf(clearEmail));
        int tomorrows = action(PROJECT_ID, "clear personal email", today().plusDays(1), null, Integer.valueOf(clearEmail));
        eligible();
        eligible();
        assertEquals("exactly one prep, only for the due occurrence", 1, count("select count(*) from agent_prep_target"));
        assertEquals(todays, count("select target_action_next_id from agent_prep_target"));
        long prep = count("select prep_action_next_id from agent_prep_target");
        assertEquals("claude-code", string("select performed_by_agent from action_next where action_next_id = " + prep));
        assertEquals(PERSONAL_PROJECT_ID, count("select project_id from action_next where action_next_id = " + prep));
        assertTrue(eligible().contains(Integer.valueOf((int) prep)));

        exec("update action_next set next_action_date = '" + today().plusDays(2) + "' where action_next_id = " + todays);
        eligible();
        assertEquals("prep moves with its occurrence", today().plusDays(2).toString(),
                string("select next_action_date from action_next where action_next_id = " + prep));
        exec("update action_next set next_action_status = 'X' where action_next_id = " + todays);
        eligible();
        assertEquals("cancelled occurrence has no prep", "X",
                string("select next_action_status from action_next where action_next_id = " + prep));
        assertEquals(1, count("select count(*) from agent_prep_target"));
        assertTrue(tomorrows > 0);
    }

    @Test
    public void gmailTasksOnlyInAllowedProjectsAndValidDeadlines() throws Exception {
        int clearEmail = action(PROJECT_ID, "clear personal email", null, null, null, "W", null);
        int gmailPrep = action(PERSONAL_PROJECT_ID, "Triage personal Gmail", null, "claude-code", null, "W", null);
        exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode, handoff_template_id)"
                + " values (" + gmailPrep + ", 'gmail-triage', 'PER_TARGET_INSTANCE', " + clearEmail + ")");
        int occurrence = action(PROJECT_ID, "clear personal email", today(), null, Integer.valueOf(clearEmail));
        eligible();
        int prep = (int) count("select prep_action_next_id from agent_prep_target where target_action_next_id = " + occurrence);
        final String token = token(claim(prep, new Date()));
        assertEquals("nothing allowed yet", 403, taskStatus(token, PERSONAL_PROJECT_ID, null));
        // what Agent settings saves (TrackerKeysManager user key: type 2, id = username)
        exec("insert into tracker_keys (key_name, key_type, key_id, key_value) values ('"
                + RunScopedReadsService.KEY_GMAIL_TASK_PROJECTS + "', "
                + org.openimmunizationsoftware.pt.manager.TrackerKeysManager.KEY_TYPE_USER + ", 'as-fixture', '"
                + PERSONAL_PROJECT_ID + "')");
        assertEquals("another project stays refused", 403, taskStatus(token, OTHER_PROJECT_ID, null));
        assertEquals("bad deadline", 400, taskStatus(token, PERSONAL_PROJECT_ID, "next Friday"));
        assertEquals(200, taskStatus(token, PERSONAL_PROJECT_ID, today().plusDays(3).toString()));
        assertEquals(1, count("select count(*) from action_next where project_id = " + PERSONAL_PROJECT_ID
                + " and next_description = '[AS-FIXTURE] Pay the water bill'"));
    }

    private int taskStatus(final String token, final int projectId, final String deadline) {
        try {
            request(new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    RunScopedReadsService.TaskRequest task = new RunScopedReadsService.TaskRequest();
                    task.requestKey = java.util.UUID.randomUUID().toString();
                    task.projectId = projectId;
                    task.description = "[AS-FIXTURE] Pay the water bill";
                    task.scheduledDate = today().plusDays(1).toString();
                    task.deadlineDate = deadline;
                    try {
                        return new RunScopedReadsService().createTask(session, webUser, WORKSPACE_ID, CLIENT_ID, token,
                                task, new Date());
                    } catch (SessionException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }
            });
            return 200;
        } catch (SessionException e) {
            return e.getStatus();
        }
    }

    @Test
    public void primaryFolderCannotBeABareRoot() throws Exception {
        for (final String spec : new String[] { "dev:", "brain:", "dropbox:", "aira:" }) {
            try {
                request(new Work<Object>() {
                    public Object run(Session session, WebUser webUser) {
                        new ProjectFolderService().replace(session, PROJECT_ID, spec,
                                new ArrayList<ProjectFolderService.RelatedInput>());
                        return null;
                    }
                });
                fail(spec + " accepted");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().contains("not the whole root"));
            }
        }
        assertEquals("as-fixtures/work-hygiene", string("select relative_path from project_folder where project_id = "
                + PROJECT_ID + " and folder_role = 'PRIMARY'"));
    }

    @Test
    public void gmailPrepAttachesToItsOwnOccurrenceAndPartialFailureReachesIt() throws Exception {
        int clearEmail = action(PROJECT_ID, "clear personal email", null, null, null, "W", null);
        int gmailPrep = action(PERSONAL_PROJECT_ID, "Triage personal Gmail", null, "claude-code", null, "W", null);
        exec("insert into action_agent_config (action_next_id, workload_key, handoff_mode, handoff_template_id)"
                + " values (" + gmailPrep + ", 'gmail-triage', 'PER_TARGET_INSTANCE', " + clearEmail + ")");
        int today = action(PROJECT_ID, "clear personal email", today(), null, Integer.valueOf(clearEmail));
        int yesterday = action(PROJECT_ID, "clear personal email", today().minusDays(1), null, Integer.valueOf(clearEmail));
        eligible();
        int prepToday = (int) count("select prep_action_next_id from agent_prep_target where target_action_next_id = " + today);
        int prepYesterday = (int) count("select prep_action_next_id from agent_prep_target where target_action_next_id = " + yesterday);
        AgentRunService.Outcome claimed = claim(prepToday, new Date());
        assertEquals(Integer.valueOf(today), ((Map<?, ?>) claimed.body.get("handoff")).get("targetActionNextId"));
        AgentRunService.Outcome done = complete(token(claimed), new Date());
        assertEquals(Integer.valueOf(today), done.body.get("reviewActionNextId"));
        assertTrue(string("select next_notes from action_next where action_next_id = " + today).contains("Summary: 3 meetings"));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + today));

        AgentRunService.Outcome other = claim(prepYesterday, new Date());
        final String otherToken = token(other);
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return runService.fail(session, webUser, WORKSPACE_ID, otherToken, "Gmail API quota",
                        "archived 4 routine messages; label step not done for thread 1234567890123", new Date());
            }
        });
        String targetNotes = string("select next_notes from action_next where action_next_id = " + yesterday);
        assertTrue(targetNotes, targetNotes.contains("stopped partway"));
        assertTrue(targetNotes.contains("archived 4 routine messages"));
        assertFalse("redacted", targetNotes.contains("1234567890123"));
        assertEquals("no failure action", 0, count("select count(*) from action_next where follows_action_next_id = "
                + prepYesterday));
        assertTrue(string("select next_notes from action_next where action_next_id = " + prepYesterday)
                .contains("Agent run failed"));
    }

    // ------------------------------------------------------------------ bail, park, launches (AC-19..21, AC-28)

    private int launch(final int actionId, final String verb) {
        final String[] uri = new String[1];
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                uri[0] = launchService.issue(session, webUser, WORKSPACE_ID, actionId, verb, null, null, "local",
                        new Date()).uri;
                return null;
            }
        });
        final String nonce = uri[0].substring(uri[0].indexOf("&n=") + 3);
        assertTrue(uri[0], uri[0].matches("dandelion:" + verb + "/" + actionId + "\\?e=local&n=[A-Za-z0-9_-]{43}"));
        Map<String, Object> redeemed = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return launchService.redeem(session, webUser, WORKSPACE_ID, CLIENT_ID, nonce, verb, actionId, null,
                        "local", "test", new Date());
            }
        });
        try {
            request(new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    return launchService.redeem(session, webUser, WORKSPACE_ID, CLIENT_ID, nonce, verb, actionId, null,
                            "local", "test", new Date());
                }
            });
            fail("nonce worked twice");
        } catch (SessionException expected) {
            assertEquals("launch_used", expected.getCode());
        }
        final int launchId = ((Integer) redeemed.get("launchId")).intValue();
        final String sessionId = (String) redeemed.get("sessionId");
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return launchService.bind(session, webUser, launchId, sessionId, new Date());
            }
        });
        return launchId;
    }

    @Test
    public void startBThenClosingAKeepsBsSession() throws Exception {
        final int actionId = action(PROJECT_ID, "write the plan", today(), null, null);
        final int a = launch(actionId, "start");
        final int b = launch(actionId, "start");
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return launchService.end(session, webUser, a, new Date());
            }
        });
        assertEquals(b, count("select launch_id from action_session where action_next_id = " + actionId));
        String bSession = string("select bound_session_id from action_launch where launch_id = " + b);
        assertEquals(bSession, string("select session_id from action_session where action_next_id = " + actionId));
        // A late SessionStart from A can't take it back either.
        final String aSession = string("select bound_session_id from action_launch where launch_id = " + a);
        Map<String, Object> rebound = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return launchService.bind(session, webUser, a, aSession, new Date());
            }
        });
        assertEquals(Boolean.FALSE, rebound.get("applied"));
        assertEquals(bSession, string("select session_id from action_session where action_next_id = " + actionId));
    }

    private Map<String, Object> activity(final int launchId, final String state) {
        return request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return launchService.activity(session, webUser, launchId, state, new Date());
            }
        });
    }

    private String activityOf(int actionId) throws SQLException {
        return string("select activity_state from action_session where action_next_id = " + actionId);
    }

    @Test
    public void activityFollowsTheOwningLaunchAndEndedIsFinal() throws Exception {
        final int actionId = action(PROJECT_ID, "build the loader", today(), null, null);
        final int a = launch(actionId, "start");
        assertEquals("WORKING", activityOf(actionId));
        assertEquals(Boolean.TRUE, activity(a, "WAITING").get("applied"));
        assertEquals("WAITING", activityOf(actionId));
        // A bail leaves the session state alone; the Stop hook after it still says WAITING.
        exec("update action_session set session_state = 'BAILED' where action_next_id = " + actionId);
        assertEquals(Boolean.TRUE, activity(a, "WORKING").get("applied"));
        assertEquals("BAILED", string("select session_state from action_session where action_next_id = " + actionId));
        // A newer launch owns it now: A's reports change nothing.
        final int b = launch(actionId, "start");
        assertEquals("WORKING", activityOf(actionId));
        assertEquals(Boolean.FALSE, activity(a, "WAITING").get("applied"));
        assertEquals("WORKING", activityOf(actionId));
        // B's window closes: ENDED, and a late report from it can't revive it.
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return launchService.end(session, webUser, b, new Date());
            }
        });
        assertEquals("ENDED", activityOf(actionId));
        assertEquals(Boolean.FALSE, activity(b, "WORKING").get("applied"));
        assertEquals("ENDED", activityOf(actionId));
        try {
            activity(b, "ENDED");
            fail("ENDED is reported by session-end only");
        } catch (SessionException expected) {
            assertEquals(400, expected.getStatus());
        }
    }

    @Test
    public void resumingAnEndedSessionShowsItWorkingAgain() throws Exception {
        final int actionId = action(PROJECT_ID, "resume the loader", today(), null, null);
        final int a = launch(actionId, "start");
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return launchService.end(session, webUser, a, new Date());
            }
        });
        assertEquals("ENDED", activityOf(actionId));
        String sessionId = string("select session_id from action_session where action_next_id = " + actionId);
        // Resume: a new launch on the same session. A's ENDED must not lock it out.
        final int b = launch(actionId, "resume");
        assertEquals(sessionId, string("select session_id from action_session where action_next_id = " + actionId));
        assertEquals("WORKING", activityOf(actionId));
        assertEquals(Boolean.TRUE, activity(b, "WAITING").get("applied"));
        assertEquals("WAITING", activityOf(actionId));
        // A late report from the old launch still changes nothing.
        assertEquals(Boolean.FALSE, activity(a, "WORKING").get("applied"));
        assertEquals("WAITING", activityOf(actionId));
    }

    @Test
    public void bailWritesNotesOnlyAndParkIsOneRetrySafeHistoryEntry() throws Exception {
        final int actionId = action(PROJECT_ID, "write the plan", today(), null, null);
        final int launchId = launch(actionId, "start");
        String dateBefore = string("select next_action_date from action_next where action_next_id = " + actionId);
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                return commandService.bail(session, webUser, launchId, "Drafted section 2.\nNext: tables.", new Date());
            }
        });
        String notes = string("select next_notes from action_next where action_next_id = " + actionId);
        assertTrue(notes, notes.startsWith("Original notes for write the plan\n"));
        assertTrue(notes.endsWith("Drafted section 2.\nNext: tables."));
        assertEquals(0, count("select count(*) from action_taken"));
        assertEquals(dateBefore, string("select next_action_date from action_next where action_next_id = " + actionId));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + actionId));
        assertEquals("BAILED", string("select session_state from action_session where action_next_id = " + actionId));

        final String key = "park-" + UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            request(new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    return commandService.park(session, webUser, launchId, "Waiting on Kim's numbers.", null, key, new Date());
                }
            });
        }
        assertEquals("exactly one History entry", 1, count("select count(*) from action_taken"));
        assertEquals(today().plusDays(1).toString(),
                string("select next_action_date from action_next where action_next_id = " + actionId));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + actionId));
        assertEquals(0, count("select count(*) from bill_entry"));
        notes = string("select next_notes from action_next where action_next_id = " + actionId);
        assertEquals("handoff appended once", notes.indexOf("Waiting on Kim"), notes.lastIndexOf("Waiting on Kim"));
        // History of the still-open action shows the Park.
        Integer shown = request(new Work<Integer>() {
            public Integer run(Session session, WebUser webUser) {
                ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(actionId));
                return Integer.valueOf(new org.dandeliondaily.shared.service.ActionThreadService()
                        .historyWithCurrent(session, action, 5).getSteps().size());
            }
        });
        assertEquals(1, shown.intValue());
    }

    /** The account a launch and its session got, "launch/session". */
    private String accounts(int launchId) throws Exception {
        return string("select concat(coalesce(l.agent_account_key, '-'), '/', coalesce(s.agent_account_key, '-')) "
                + "from action_launch l join action_session s on s.action_next_id = l.action_next_id "
                + "where l.launch_id = " + launchId);
    }

    @Test
    public void accountIsTheProjectsThenTheBillCodesThenPersonalAndNeverRefuses() throws Exception {
        exec("insert into bill_code (workspace_id, bill_code, bill_label, billable, visible) values ("
                + WORKSPACE_ID + ", 'WORK', 'Work', 'Y', 'Y')");
        int id = action(PROJECT_ID, "account order", today(), null, null);
        assertEquals("no bill code", "personal/personal", accounts(launch(id, "start")));
        exec("update project set bill_code = 'WORK' where project_id = " + PROJECT_ID);
        assertEquals("billable, none set", "personal/personal", accounts(launch(id, "start")));
        exec("update bill_code set agent_account_key = 'aira' where bill_code = 'WORK'");
        assertEquals("bill code", "aira/aira", accounts(launch(id, "start")));
        exec("update project set agent_account_key = 'personal' where project_id = " + PROJECT_ID);
        assertEquals("the project's own choice", "personal/personal", accounts(launch(id, "start")));
        exec("update project set agent_account_key = null where project_id = " + PROJECT_ID);
        exec("update agent_account set active = 'N' where account_key = 'aira'");
        assertEquals("a retired account", "personal/personal", accounts(launch(id, "start")));
    }

    @Test
    public void resumeKeepsTheSessionsAccountAfterTheProjectChanges() throws Exception {
        exec("update project set agent_account_key = 'aira' where project_id = " + PROJECT_ID);
        int id = action(PROJECT_ID, "resume account", today(), null, null);
        assertEquals("aira/aira", accounts(launch(id, "start")));
        exec("update project set agent_account_key = null where project_id = " + PROJECT_ID);
        assertEquals("aira/aira", accounts(launch(id, "resume")));
        assertEquals("personal/personal", accounts(launch(id, "start")));
    }

    @Test
    public void unattendedRunsUseTheProjectsAccountAndHandItOver() throws Exception {
        exec("update project set agent_account_key = 'aira' where project_id = " + PROJECT_ID);
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        AgentRunService.Outcome claimed = claim(prep, new Date());
        assertEquals("aira", ((Map<?, ?>) claimed.body.get("account")).get("accountKey"));
        assertEquals("AIRA", ((Map<?, ?>) claimed.body.get("account")).get("name"));
        AgentRunService.Outcome done = complete(token(claimed), new Date());
        assertEquals("aira", string("select agent_account_key from action_session where action_next_id = "
                + done.body.get("reviewActionNextId")));
    }

    @Test
    public void foreignUserCannotRedeemOrUseALaunch() throws Exception {
        final int actionId = action(PROJECT_ID, "write the plan", today(), null, null);
        final String[] uri = new String[1];
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                uri[0] = launchService.issue(session, webUser, WORKSPACE_ID, actionId, "terminal", null, null, "local",
                        new Date()).uri;
                return null;
            }
        });
        final String nonce = uri[0].substring(uri[0].indexOf("&n=") + 3);
        try {
            request(OTHER_USER_ID, new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    return launchService.redeem(session, webUser, WORKSPACE_ID, CLIENT_ID, nonce, "terminal", actionId,
                            null, "local", "test", new Date());
                }
            });
            fail("another user redeemed the launch");
        } catch (SessionException expected) {
            assertEquals(404, expected.getStatus());
        }
        try {
            request(new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    return launchService.redeem(session, webUser, WORKSPACE_ID, CLIENT_ID, nonce, "terminal", actionId,
                            null, "local", "test", new Date(System.currentTimeMillis() + LaunchService.NONCE_LIFETIME_MS + 60000L));
                }
            });
            fail("expired nonce accepted");
        } catch (SessionException expected) {
            assertEquals("launch_expired", expected.getCode());
        }
    }

    /**
     * A shared action's private copy opens the linked topic project's folder, but only while the
     * user is an active member of the topic's workspace; the launch stays on the private copy.
     */
    @Test
    public void sharedActionOpensTheLinkedTopicFolderForMembersOnly() throws Exception {
        final int topicWorkspaceId = WORKSPACE_ID + 1;
        final int topicProjectId = 900013;
        exec("insert into workspace (workspace_id, workspace_name, workspace_type, created_by_web_user_id, workspace_status, created_date)"
                + " values (" + topicWorkspaceId + ", '[AS-FIXTURE] topics', 'PATCH', " + USER_ID + ", 'ACTIVE', now())",
                "insert into project (project_id, project_name, web_user_id, workspace_id, bill_code) values ("
                        + topicProjectId + ", '[AS-FIXTURE] Nigeria', " + USER_ID + ", " + topicWorkspaceId + ", null)",
                "insert into project_folder (project_id, folder_role, primary_project_id, root_key, relative_path, sort_order) values ("
                        + topicProjectId + ", 'PRIMARY', " + topicProjectId + ", 'dev', 'as-fixtures/work-hygiene/nigeria', 0)",
                "insert into action_set (action_set_id, action_set_type, created_by_web_user_id, created_date) values (900001, 'H', "
                        + USER_ID + ", now())");
        linkAll(PROJECT_ID, topicWorkspaceId);
        final int privateCopy = action(PROJECT_ID, "read the Nigeria email", today(), null, null, null, Integer.valueOf(900001));
        int topicCopy = action(topicProjectId, "read the Nigeria email", today(), null, null, null, Integer.valueOf(900001));
        exec("update action_next set workspace_id = " + topicWorkspaceId + " where action_next_id = " + topicCopy);

        // Not a member of the topic workspace: the private project's own folder.
        assertEquals("as-fixtures/work-hygiene", redeemedPath(privateCopy));

        exec("insert into workspace_member (workspace_id, web_user_id, member_role, membership_status, created_date) values ("
                + topicWorkspaceId + ", " + USER_ID + ", 'MEMBER', 'ACTIVE', now())");
        exec("update project set agent_account_key = 'aira' where project_id = " + topicProjectId);
        assertEquals("as-fixtures/work-hygiene/nigeria", redeemedPath(privateCopy));
        assertEquals(privateCopy, count("select action_next_id from action_launch order by launch_id desc limit 1"));

        // Unlinked: each side stands alone again.
        exec("delete from project_patch_link");
        assertEquals("as-fixtures/work-hygiene", redeemedPath(privateCopy));
    }

    /** Issues and redeems a terminal launch for the action and returns the folder path it opened. */
    @SuppressWarnings("unchecked")
    private String redeemedPath(final int actionId) {
        final String[] uri = new String[1];
        request(new Work<Object>() {
            public Object run(Session session, WebUser webUser) {
                uri[0] = launchService.issue(session, webUser, WORKSPACE_ID, actionId, "terminal", null, null, "local",
                        new Date()).uri;
                return null;
            }
        });
        final String nonce = uri[0].substring(uri[0].indexOf("&n=") + 3);
        Map<String, Object> redeemed = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return launchService.redeem(session, webUser, WORKSPACE_ID, CLIENT_ID, nonce, "terminal", actionId, null,
                        "local", "test", new Date());
            }
        });
        return (String) ((Map<String, Object>) redeemed.get("folder")).get("path");
    }

    // ------------------------------------------------------------------ close-out (AC-33..40)

    @Test
    public void webCloseOutBillsAndHandsOffTheTimerExactlyAsDone() throws Exception {
        exec("delete from bill_code where workspace_id = " + WORKSPACE_ID,
                "insert into bill_code (bill_code, bill_label, billable, visible, workspace_id) values ('AS-WORK', "
                        + "'[AS-FIXTURE] work', 'Y', 'Y', " + WORKSPACE_ID + ")",
                "update project set bill_code = 'AS-WORK' where project_id = " + PROJECT_ID,
                "insert into workspace_member (workspace_id, web_user_id, member_role, membership_status, created_date) values ("
                        + WORKSPACE_ID + ", " + USER_ID + ", 'OWNER', 'ACTIVE', now())");
        try {
            int replacement = action(PROJECT_ID, "Replacement for both", today(), null, null);
            exec("update action_next set billable = 'Y' where action_next_id = " + replacement); // a work action: on the work flow
            // Done on A1: ActionCompletionService (as closeActionWithHandoff does), then the handoff.
            final int a1 = action(PROJECT_ID, "Closed by Done", today(), null, null);
            String done = timerRun(a1, new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    new org.dandeliondaily.shared.service.ActionCompletionService().applyCompletion(session, webUser,
                            (ActionNext) session.get(ActionNext.class, Integer.valueOf(a1)), "Done it", null,
                            org.openimmunizationsoftware.pt.model.ProjectNextActionStatus.COMPLETED, new Date(System.currentTimeMillis() - 120 * 60000L), 25); // earlier, not overlapping
                    return null;
                }
            });
            // Close-out on A2: CloseOutService (what CloseOutServlet applies), then the same handoff.
            final int a2 = action(PROJECT_ID, "Closed by close-out", today(), null, null);
            final CloseOutService.Request request = new CloseOutService.Request();
            request.actionNextId = a2;
            request.completionDescription = "Done it";
            request.noSuccessor = true;
            request.durationMinutes = 25;
            String closedOut = timerRun(a2, new Work<Object>() {
                public Object run(Session session, WebUser webUser) {
                    confirm(request, closeOutService.preview(session, webUser, WORKSPACE_ID, request));
                    return closeOutService.apply(session, webUser, WORKSPACE_ID, request, new Date());
                }
            });
            assertEquals(done, closedOut);
            assertTrue(done, done.startsWith("timer running on " + replacement + "|"));
            // and the closed action was billed through the same path: same entries, same minutes
        } finally {
            exec("update project set bill_code = null where project_id = " + PROJECT_ID,
                    "delete from bill_code where workspace_id = " + WORKSPACE_ID);
        }
    }

    /**
     * Timer running on {@code closedId} and it is the current action; close it with {@code close}, then
     * hand off as both servlets do. Returns the timer state and the closed action's bill entries.
     */
    private String timerRun(final int closedId, Work<Object> close) throws SQLException {
        Session session = factory.openSession();
        try {
            final WebUser webUser = (WebUser) session.get(WebUser.class, Integer.valueOf(USER_ID));
            webUser.setTimeZone(TimeZone.getTimeZone(WebUser.AMERICA_DENVER));
            webUser.setProjectContact((ProjectContact) session.get(ProjectContact.class,
                    Integer.valueOf(webUser.getContactId())));
            final Session dataSession = session;
            final org.openimmunizationsoftware.pt.manager.TimeTracker tracker =
                    new org.openimmunizationsoftware.pt.manager.TimeTracker(webUser, session);
            final ActionNext[] current = { (ActionNext) session.get(ActionNext.class, Integer.valueOf(closedId)) };
            tracker.startClock(current[0].getProject(), current[0], session);
            Transaction tx = session.beginTransaction();
            close.run(session, webUser);
            tx.commit();
            new org.dandeliondaily.dashboard.service.DashboardCurrentActionService().handoffCurrentAction(
                    new org.dandeliondaily.dashboard.service.DashboardCurrentActionService.CurrentAction() {
                        public ActionNext get() {
                            return current[0];
                        }

                        public void set(ActionNext action) {
                            current[0] = action;
                        }

                        public WebUser webUser() {
                            return webUser;
                        }

                        public Session dataSession() {
                            return dataSession;
                        }

                        public org.openimmunizationsoftware.pt.manager.TimeTracker timeTracker() {
                            return tracker;
                        }
                    });
            String state = (tracker.isRunningClock() ? "timer running on " : "timer stopped; current ")
                    + (current[0] == null ? "none" : String.valueOf(current[0].getActionNextId())) + "|";
            Connection c = DriverManager.getConnection(url, user, password);
            try {
                ResultSet rs = c.createStatement().executeQuery("select bill_code, billable, bill_mins, "
                        + "end_time is not null from bill_entry where action_next_id = " + closedId + " order by bill_id");
                StringBuilder sb = new StringBuilder(state);
                while (rs.next()) {
                    sb.append(rs.getString(1)).append(',').append(rs.getString(2)).append(',')
                            .append(rs.getInt(3)).append(',').append(rs.getBoolean(4)).append(';');
                }
                return sb.toString();
            } finally {
                c.close();
            }
        } finally {
            session.close();
        }
    }

    private CloseOutService.Request closeOut(int closedId) throws SQLException {
        CloseOutService.Request request = new CloseOutService.Request();
        request.actionNextId = closedId;
        request.completionDescription = "Drafted the plan";
        request.outcomeNote = "Sections 1-3 done";
        CloseOutService.SuccessorSpec next = new CloseOutService.SuccessorSpec();
        next.description = "Review the plan with Kim";
        next.scheduledDate = today().plusDays(1);
        next.notes = "Brief: start at section 2";
        request.successors.add(next);
        return request;
    }

    private CloseOutService.ChangeSpec change(int id, String op) throws SQLException {
        CloseOutService.ChangeSpec change = new CloseOutService.ChangeSpec();
        change.actionNextId = id;
        change.op = op;
        change.asOf = asOf(id);
        return change;
    }

    private String asOf(int id) throws SQLException {
        Connection c = DriverManager.getConnection(url, user, password);
        try {
            ResultSet rs = c.createStatement().executeQuery("select next_change_date from action_next where action_next_id = " + id);
            rs.next();
            return rs.getTimestamp(1).toInstant().toString();
        } finally {
            c.close();
        }
    }

    private CloseOutService.Plan preview(final CloseOutService.Request request) {
        return request(new Work<CloseOutService.Plan>() {
            public CloseOutService.Plan run(Session session, WebUser webUser) {
                return closeOutService.preview(session, webUser, WORKSPACE_ID, request);
            }
        });
    }

    private Map<String, Object> apply(final CloseOutService.Request request, final CloseOutService.FaultInjector faults) {
        return request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                CloseOutService service = new CloseOutService();
                if (faults != null) {
                    service.setFaultInjector(faults);
                }
                return service.apply(session, webUser, WORKSPACE_ID, request, new Date());
            }
        });
    }

    private static void confirm(CloseOutService.Request request, CloseOutService.Plan plan) {
        request.confirmRows = new ArrayList<CloseOutService.RowRef>();
        for (CloseOutService.Row row : plan.rows) {
            if (row.actionNextId > 0) {
                request.confirmRows.add(new CloseOutService.RowRef(row.actionNextId, row.confirmAsOf()));
            }
        }
    }

    @Test
    public void injectedFailureOnTheThirdOfFiveChangesAppliesNothing() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        List<CloseOutService.ChangeSpec> changes = new ArrayList<CloseOutService.ChangeSpec>();
        for (int i = 0; i < 5; i++) {
            int other = action(PROJECT_ID, "other " + i, i == 4 ? null : today().plusDays(i), null, null);
            CloseOutService.ChangeSpec change = change(other, i % 2 == 0 ? "reschedule" : "cancel");
            change.scheduledDate = today().plusDays(7);
            changes.add(change);
        }
        CloseOutService.Request request = closeOut(closed);
        request.changes.addAll(changes);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        assertEquals("closed + 5 changes + 1 new", 7, plan.rows.size());
        confirm(request, plan);
        String before = snapshot();
        try {
            apply(request, new CloseOutService.FaultInjector() {
                public void at(String step) {
                    if ("change-3".equals(step)) {
                        throw new IllegalStateException("injected");
                    }
                }
            });
            fail("fault not raised");
        } catch (IllegalStateException expected) {
            assertEquals("injected", expected.getMessage());
        }
        assertEquals("nothing applied", before, snapshot());
        Map<String, Object> result = apply(request, null);
        int successor = ((List<?>) result.get("successorActionNextIds")).get(0) instanceof Integer
                ? ((Integer) ((List<?>) result.get("successorActionNextIds")).get(0)).intValue() : 0;
        assertEquals(String.valueOf(closed), string("select follows_action_next_id from action_next where action_next_id = " + successor));
        assertEquals("C", string("select next_action_status from action_next where action_next_id = " + closed));
        assertEquals("no estimate given in a personal project: none", "0",
                string("select next_time_estimate from action_next where action_next_id = " + successor));
        assertEquals("Drafted the plan", string("select action_description from action_taken where action_set_id = "
                + "(select action_set_id from action_next where action_next_id = " + closed + ") and action_note = 'Sections 1-3 done'"));
        assertEquals(0, count("select count(*) from bill_entry"));
    }

    @Test
    public void successorEstimateIsKeptAndLongOrPrefixedDescriptionsWarn() throws Exception {
        // A work (billable) project: an omitted estimate takes the default.
        exec("delete from bill_code where workspace_id = " + WORKSPACE_ID,
                "insert into bill_code (bill_code, bill_label, billable, visible, workspace_id) values ('AS-WORK', "
                        + "'[AS-FIXTURE] work', 'Y', 'Y', " + WORKSPACE_ID + ")",
                "update project set bill_code = 'AS-WORK' where project_id = " + PROJECT_ID);
        try {
            successorEstimateOnAWorkProject();
        } finally {
            exec("update project set bill_code = null where project_id = " + PROJECT_ID,
                    "delete from bill_code where workspace_id = " + WORKSPACE_ID);
        }
    }

    private void successorEstimateOnAWorkProject() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        CloseOutService.Request request = closeOut(closed);
        request.successors.get(0).estimateMinutes = Integer.valueOf(45);
        CloseOutService.SuccessorSpec wordy = new CloseOutService.SuccessorSpec();
        wordy.description = "[AS-FIXTURE] Work Hygiene: propose, then (after approval) set up the folders";
        request.successors.add(wordy);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        assertEquals(plan.warnings.toString(), 2, plan.warnings.size());
        assertTrue(plan.warnings.get(0).startsWith("Next action 2 is 76 characters"));
        assertTrue(plan.warnings.get(1).contains("starts with the project name"));
        Map<String, Object> wordyRow = CloseOutService.rowMap(plan.rows.get(plan.rows.size() - 1));
        assertEquals(Integer.valueOf(15), ((Map<?, ?>) wordyRow.get("after")).get("estimateMinutes"));
        confirm(request, plan);
        Map<String, Object> result = apply(request, null);
        List<?> ids = (List<?>) result.get("successorActionNextIds");
        assertEquals("45", string("select next_time_estimate from action_next where action_next_id = " + ids.get(0)));
        assertEquals("15", string("select next_time_estimate from action_next where action_next_id = " + ids.get(1)));

        int other = action(PROJECT_ID, "another", today(), null, null);
        CloseOutService.Request bad = closeOut(other);
        bad.successors.get(0).estimateMinutes = Integer.valueOf(481);
        assertFalse(preview(bad).isOk());
    }

    @Test
    public void previewAndApplyShowEachRowsTypeAndBucket() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        int moved = action(PROJECT_ID, "tidy notes", today(), null, null);
        CloseOutService.Request request = closeOut(closed);
        request.successors.get(0).actionType = "MIGHT";
        CloseOutService.SuccessorSpec plain = new CloseOutService.SuccessorSpec();
        plain.description = "Send the plan";
        request.successors.add(plain);
        CloseOutService.ChangeSpec reschedule = change(moved, "reschedule");
        reschedule.scheduledDate = today().plusDays(3);
        request.changes.add(reschedule);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());

        Map<String, Object> closedRow = CloseOutService.rowMap(plan.rows.get(0));
        assertEquals("WILL", ((Map<?, ?>) closedRow.get("before")).get("nextActionType"));
        assertTrue(((Map<?, ?>) closedRow.get("before")).containsKey("dashboardBucket"));
        assertNull("closed: no bucket", ((Map<?, ?>) closedRow.get("after")).get("dashboardBucket"));
        Map<?, ?> movedAfter = (Map<?, ?>) CloseOutService.rowMap(plan.rows.get(1)).get("after");
        assertEquals("WILL", movedAfter.get("nextActionType"));
        assertNotNull(movedAfter.get("dashboardBucket"));
        Map<?, ?> might = (Map<?, ?>) CloseOutService.rowMap(plan.rows.get(2)).get("after");
        assertEquals("MIGHT", might.get("nextActionType"));
        assertEquals(Boolean.FALSE, might.get("nextActionTypeDefaulted"));
        assertEquals(Integer.valueOf("Brief: start at section 2".length()), might.get("notesLength"));
        assertNotNull(might.get("attentionMode"));
        Map<?, ?> defaulted = (Map<?, ?>) CloseOutService.rowMap(plan.rows.get(3)).get("after");
        assertEquals("WILL", defaulted.get("nextActionType"));
        assertEquals(Boolean.TRUE, defaulted.get("nextActionTypeDefaulted"));
        assertEquals(Integer.valueOf(0), defaulted.get("notesLength"));

        confirm(request, plan);
        Map<String, Object> result = apply(request, null);
        assertEquals(Integer.valueOf(closed), result.get("closedActionNextId"));
        List<?> ids = (List<?>) result.get("successorActionNextIds");
        assertEquals(2, ids.size());
        assertTrue(((List<?>) result.get("changedActionNextIds")).contains(Integer.valueOf(moved)));
        List<?> rows = (List<?>) result.get("rows");
        assertEquals("closed + rescheduled + 2 new", 4, rows.size());
        Map<?, ?> closedAfter = (Map<?, ?>) rows.get(0);
        assertEquals("C", closedAfter.get("status"));
        assertNull(closedAfter.get("dashboardBucket"));
        Map<?, ?> movedRow = (Map<?, ?>) rows.get(1);
        assertEquals(today().plusDays(3).toString(), movedRow.get("scheduledDate"));
        assertEquals(asOf(moved), movedRow.get("asOf"));
        assertEquals(movedAfter.get("dashboardBucket"), movedRow.get("dashboardBucket"));
        Map<?, ?> mightRow = (Map<?, ?>) rows.get(2);
        assertEquals(ids.get(0), mightRow.get("actionNextId"));
        assertEquals("new next action", mightRow.get("role"));
        assertEquals("MIGHT", mightRow.get("nextActionType"));
        assertEquals(might.get("dashboardBucket"), mightRow.get("dashboardBucket"));
        assertEquals(today().plusDays(1).toString(), mightRow.get("scheduledDate"));
        assertEquals("R", mightRow.get("status"));
        assertEquals("personal project: no default estimate", Integer.valueOf(0), mightRow.get("estimateMinutes"));
        assertEquals("the asOf in the database", asOf(((Integer) ids.get(0)).intValue()), mightRow.get("asOf"));
        assertEquals("MIGHT", string("select next_action_type from action_next where action_next_id = " + ids.get(0)));
        assertEquals("WILL", ((Map<?, ?>) rows.get(3)).get("nextActionType"));
    }

    @Test
    public void unknownSuccessorTypeIsAnErrorListingTheValidCodes() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        CloseOutService.Request request = closeOut(closed);
        request.successors.get(0).actionType = "Might";
        CloseOutService.Plan plan = preview(request);
        assertFalse(plan.isOk());
        assertTrue(plan.errors.toString(), plan.errors.get(0).startsWith("Unknown action type \"Might\". Use one of: WILL,"));
        assertTrue(plan.errors.get(0).contains("GOAL") && plan.errors.get(0).contains("OVERDUE_TO"));
        request.successors.get(0).actionType = "GOAL";
        assertTrue(preview(request).errors.toString(), preview(request).isOk());
    }

    @Test
    public void briefShowsTheActionsTypeAndBucket() throws Exception {
        final int id = action(PROJECT_ID, "draft plan", today(), null, null);
        exec("update action_next set next_action_type = 'MIGHT' where action_next_id = " + id);
        Map<String, Object> map = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return commandService.actionMap(session, webUser, (ActionNext) session.get(ActionNext.class, id));
            }
        });
        assertEquals("MIGHT", map.get("nextActionType"));
        assertTrue(map.containsKey("dashboardBucket"));
        assertTrue(map.get("billable") instanceof Boolean);
        assertEquals(Boolean.FALSE, map.get("templateManaged"));
        assertNull(map.get("generatedFromTemplateId"));
    }

    @Test
    public void briefMarksATemplateGeneratedAction() throws Exception {
        final int root = action(PROJECT_ID, "weekly review", today(), null, null);
        final int id = action(PROJECT_ID, "weekly review", today(), null, null);
        exec("update action_next set template_action_next_id = " + root + " where action_next_id = " + id);
        Map<String, Object> map = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return commandService.actionMap(session, webUser, (ActionNext) session.get(ActionNext.class, id));
            }
        });
        assertEquals(Boolean.TRUE, map.get("templateManaged"));
        assertEquals(Integer.valueOf(root), map.get("generatedFromTemplateId"));
    }

    private List<Integer> readyIds() {
        Map<String, Object> bar = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return new AgentBarService().snapshot(session, webUser, WORKSPACE_ID, new Date());
            }
        });
        List<Integer> ids = new ArrayList<Integer>();
        for (Object tile : (List<?>) bar.get("ready")) {
            ids.add((Integer) ((Map<?, ?>) tile).get("actionNextId"));
        }
        return ids;
    }

    @Test
    public void concurrentModeCarriesThroughCloseOutAndFillsReady() throws Exception {
        int closed = action(PROJECT_ID, "build the loader", today(), null, null);
        exec("update action_next set attention_mode = 'CONCURRENT' where action_next_id = " + closed);
        assertTrue(readyIds().contains(Integer.valueOf(closed)));
        CloseOutService.Request request = closeOut(closed);
        request.successors.get(0).scheduledDate = today();
        CloseOutService.SuccessorSpec focus = new CloseOutService.SuccessorSpec();
        focus.description = "Decide on the loader design";
        focus.attentionMode = "FOCUS";
        request.successors.add(focus);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        Map<String, Object> inheritedRow = CloseOutService.rowMap(plan.rows.get(plan.rows.size() - 2));
        assertEquals("CONCURRENT", ((Map<?, ?>) inheritedRow.get("after")).get("attentionMode"));
        confirm(request, plan);
        List<?> ids = (List<?>) apply(request, null).get("successorActionNextIds");
        assertEquals("CONCURRENT", string("select attention_mode from action_next where action_next_id = " + ids.get(0)));
        assertEquals("FOCUS", string("select attention_mode from action_next where action_next_id = " + ids.get(1)));

        // Ready: open concurrent actions due today or earlier, not running; MIGHT included.
        List<Integer> ready = readyIds();
        assertFalse(ready.contains(Integer.valueOf(closed)));
        assertTrue(ready.contains(ids.get(0)));
        assertFalse(ready.contains(ids.get(1)));
        int later = action(PROJECT_ID, "next week's agent step", today().plusDays(3), null, null);
        int might = action(PROJECT_ID, "maybe an agent step", today().minusDays(1), null, null);
        exec("update action_next set attention_mode = 'CONCURRENT' where action_next_id in (" + later + ", " + might + ")",
                "update action_next set next_action_type = 'MIGHT' where action_next_id = " + might);
        ready = readyIds();
        assertFalse(ready.contains(Integer.valueOf(later)));
        assertEquals(Integer.valueOf(might), ready.get(0));
        // Running (a live session) moves it out of Ready.
        int running = ((Integer) ids.get(0)).intValue();
        launch(running, "start");
        assertFalse(readyIds().contains(Integer.valueOf(running)));
    }

    @Test
    public void dayLoadSplitsCountedMinutesByModeAndLeavesMightAndPersonalOut() throws Exception {
        int focus = action(PROJECT_ID, "write the summary", today(), null, null);
        int agent = action(PROJECT_ID, "check the loader session", today(), null, null);
        int meeting = action(PROJECT_ID, "standup", today(), null, null);
        int might = action(PROJECT_ID, "maybe tidy", today(), null, null);
        int personal = action(PROJECT_ID, "walk", today(), null, null);
        int overdue = action(PROJECT_ID, "late reply", today().minusDays(2), null, null);
        exec("update action_next set billable = 'Y' where action_next_id in (" + focus + "," + agent + "," + meeting
                + "," + might + "," + overdue + ")",
                "update action_next set next_time_estimate = 60, next_time_actual = 20 where action_next_id = " + focus,
                "update action_next set attention_mode = 'CONCURRENT', next_time_estimate = 10 where action_next_id = " + agent,
                "update action_next set next_action_type = 'WILL_MEET', next_time_estimate = 30 where action_next_id = " + meeting,
                "update action_next set next_action_type = 'MIGHT', next_time_estimate = 45 where action_next_id = " + might,
                "update action_next set next_action_type = 'COMMITTED_TO', next_time_estimate = 0 where action_next_id = " + overdue);
        Map<String, Object> read = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return new org.dandeliondaily.mcp.service.McpPlanningContextService().getPlanningContext(session,
                        WORKSPACE_ID, today(), today().plusDays(1), new ArrayList<String>(),
                        new ArrayList<Integer>(), webUser);
            }
        });
        Map<?, ?> day = (Map<?, ?>) ((List<?>) read.get("dayLoad")).get(0);
        assertEquals(today().toString(), day.get("date"));
        assertEquals(Integer.valueOf(40), day.get("focusMinutes"));
        assertEquals(Integer.valueOf(10), day.get("concurrentMinutes"));
        assertEquals(Integer.valueOf(30), day.get("meetingMinutes"));
        assertEquals(Integer.valueOf(80), day.get("plannedMinutes"));
        assertEquals(Integer.valueOf(45), day.get("mightMinutes"));
        assertEquals(Integer.valueOf(1), day.get("unestimatedCount"));
        assertEquals(Integer.valueOf(((Integer) day.get("availableMinutes")).intValue() - 80), day.get("openMinutes"));
        assertEquals(2, ((List<?>) read.get("dayLoad")).size());
        Map<String, Object> filtered = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return new org.dandeliondaily.mcp.service.McpPlanningContextService().getPlanningContext(session,
                        WORKSPACE_ID, today(), today(), java.util.Arrays.asList("WILL_MEET"),
                        new ArrayList<Integer>(), webUser);
            }
        });
        assertFalse(filtered.containsKey("dayLoad"));
    }

    @Test
    public void editAfterPreviewRefusesNamingTheRowAndNoSuccessorNeedsAChoice() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        int other = action(PROJECT_ID, "other", today(), null, null);
        CloseOutService.Request request = closeOut(closed);
        CloseOutService.ChangeSpec change = change(other, "rewrite");
        change.description = "other, rewritten";
        request.changes.add(change);
        CloseOutService.Plan plan = preview(request);
        confirm(request, plan);
        exec("update action_next set next_change_date = '2026-02-02 09:00:00' where action_next_id = " + other);
        String before = snapshot();
        try {
            apply(request, null);
            fail("stale accepted");
        } catch (SessionException refused) {
            assertEquals(409, refused.getStatus());
            assertTrue(refused.getMessage(), refused.getMessage().contains("#" + other));
        }
        assertEquals(before, snapshot());

        CloseOutService.Request none = closeOut(closed);
        none.successors.clear();
        assertFalse(preview(none).isOk());
        none.noSuccessor = true;
        CloseOutService.Plan nonePlan = preview(none);
        assertTrue(nonePlan.errors.toString(), nonePlan.isOk());
        confirm(none, nonePlan);
        apply(none, null);
        assertEquals("C", string("select next_action_status from action_next where action_next_id = " + closed));
        assertEquals(0, count("select count(*) from action_next where follows_action_next_id = " + closed));
    }

    @Test
    public void aLinkedActionIsOneRowAndItsCopyMovesWithIt() throws Exception {
        exec("insert into action_set (action_set_id, action_set_type, created_by_web_user_id, created_date) values (900500, 'H', "
                + USER_ID + ", now())");
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        int twinHere = action(PROJECT_ID, "shared task", today(), null, null, null, Integer.valueOf(900500));
        int twinThere = action(OTHER_PROJECT_ID, "shared task", today(), null, null, null, Integer.valueOf(900500));
        int bystander = action(OTHER_PROJECT_ID, "unrelated", today(), null, null);
        int blocked = action(OTHER_PROJECT_ID, "waits on draft", null, null, null);
        exec("insert into action_next_blocker (blocked_action_next_id, blocker_action_next_id, created_date) values ("
                + blocked + ", " + closed + ", now())");
        CloseOutService.Request request = closeOut(closed);
        CloseOutService.ChangeSpec change = change(twinHere, "reschedule");
        change.scheduledDate = today().plusDays(3);
        request.changes.add(change);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        List<Integer> listed = new ArrayList<Integer>();
        for (CloseOutService.Row row : plan.rows) {
            listed.add(Integer.valueOf(row.actionNextId));
        }
        assertFalse("copy not listed", listed.contains(Integer.valueOf(twinThere)));
        assertTrue("unblocked previewed", listed.contains(Integer.valueOf(blocked)));
        assertFalse(listed.contains(Integer.valueOf(bystander)));
        String bystanderBefore = string("select concat_ws('|', next_description, next_action_date, next_change_date) "
                + "from action_next where action_next_id = " + bystander);
        confirm(request, plan);
        apply(request, null);
        assertEquals(today().plusDays(3).toString(), string("select next_action_date from action_next where action_next_id = " + twinThere));
        assertEquals(bystanderBefore, string("select concat_ws('|', next_description, next_action_date, next_change_date) "
                + "from action_next where action_next_id = " + bystander));
        assertEquals(0, count("select count(*) from action_next_blocker where blocked_action_next_id = " + blocked));
        assertEquals(today().toString(), string("select next_action_date from action_next where action_next_id = " + blocked));
    }

    // ------------------------------------------------------------------ linked actions are one action

    private static final int TOPIC_WORKSPACE_ID = WORKSPACE_ID + 1;
    private static final int TOPIC_PROJECT_ID = 900013;
    private static final int TOPIC_PROJECT_2_ID = 900014;

    /** Links a private project to every project of a shared workspace. */
    private void linkAll(int projectId, int sharedWorkspaceId) throws SQLException {
        exec("update project set linked_patch_workspace_id = " + sharedWorkspaceId + " where project_id = " + projectId,
                "insert into project_patch_link (private_project_id, patch_workspace_id, link_type, created_by_web_user_id, "
                        + "created_date) values (" + projectId + ", " + sharedWorkspaceId + ", 'PATCH_ALL', " + USER_ID
                        + ", now())");
    }

    private void topicProjects() throws SQLException {
        exec("insert into workspace (workspace_id, workspace_name, workspace_type, created_by_web_user_id, workspace_status, created_date)"
                + " values (" + TOPIC_WORKSPACE_ID + ", '[AS-FIXTURE] topics', 'PATCH', " + USER_ID + ", 'ACTIVE', now())",
                "insert into workspace_member (workspace_id, web_user_id, member_role, membership_status, created_date) values ("
                        + TOPIC_WORKSPACE_ID + ", " + USER_ID + ", 'MEMBER', 'ACTIVE', now())",
                "insert into project (project_id, project_name, web_user_id, workspace_id, bill_code) values ("
                        + TOPIC_PROJECT_ID + ", '[AS-FIXTURE] Nigeria', " + USER_ID + ", " + TOPIC_WORKSPACE_ID + ", null), ("
                        + TOPIC_PROJECT_2_ID + ", '[AS-FIXTURE] Canada', " + USER_ID + ", " + TOPIC_WORKSPACE_ID + ", null)");
        linkAll(PROJECT_ID, TOPIC_WORKSPACE_ID);
    }

    /** One action on the private project and both topic projects: {private, Nigeria, Canada}. */
    private int[] linkedAction(int setId, String description) throws SQLException {
        exec("insert into action_set (action_set_id, action_set_type, created_by_web_user_id, created_date) values ("
                + setId + ", 'H', " + USER_ID + ", now())");
        Integer set = Integer.valueOf(setId);
        int[] ids = { action(PROJECT_ID, description, today(), null, null, null, set),
                action(TOPIC_PROJECT_ID, description, today(), null, null, null, set),
                action(TOPIC_PROJECT_2_ID, description, today(), null, null, null, set) };
        exec("update action_next set workspace_id = " + TOPIC_WORKSPACE_ID + " where action_next_id in (" + ids[1] + ", "
                + ids[2] + ")");
        return ids;
    }

    private long distinct(String column, int... ids) throws SQLException {
        StringBuilder in = new StringBuilder("0");
        for (int id : ids) {
            in.append(", ").append(id);
        }
        return count("select count(distinct " + column + ") from action_next where action_next_id in (" + in + ")");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mcpChange(final String json) {
        return request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                bindSession(session);
                try {
                    List<com.fasterxml.jackson.databind.JsonNode> changes = new ArrayList<com.fasterxml.jackson.databind.JsonNode>();
                    changes.add(new com.fasterxml.jackson.databind.ObjectMapper().readTree(json));
                    Map<String, Object> response = new org.dandeliondaily.mcp.service.McpApplyChangesService()
                            .applyChanges(session, WORKSPACE_ID, webUser, "test", changes);
                    assertEquals(response.toString(), Boolean.TRUE, response.get("applied"));
                    return ((List<Map<String, Object>>) response.get("results")).get(0);
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                } finally {
                    bindSession(null);
                }
            }
        });
    }

    /** The change log writes through the request's bound session, which only the API filter can set. */
    private static void bindSession(Session session) {
        try {
            java.lang.reflect.Method set = org.openimmunizationsoftware.pt.api.common.HibernateRequestContext.class
                    .getDeclaredMethod("set", Session.class);
            set.setAccessible(true);
            set.invoke(null, session);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void closingALinkedActionShowsAndConfirmsOneRowAndClosesEveryCopy() throws Exception {
        topicProjects();
        int[] ids = linkedAction(900600, "shared task");
        int[] survivor = linkedAction(900601, "survivor");
        int[] absorbed = linkedAction(900602, "absorbed");
        int[] blocked = linkedAction(900603, "waits");
        for (int id : blocked) {
            exec("insert into action_next_blocker (blocked_action_next_id, blocker_action_next_id, created_date) values ("
                    + id + ", " + ids[0] + ", now())", "update action_next set next_action_date = null where action_next_id = " + id);
        }
        // Copies' change times differ normally (order_day touches one); that alone refuses nothing.
        exec("update action_next set next_change_date = '2026-03-03 10:00:00' where action_next_id = " + ids[1]);
        CloseOutService.Request request = closeOut(ids[0]);
        CloseOutService.ChangeSpec merge = change(absorbed[0], "merge");
        merge.survivorActionNextId = Integer.valueOf(survivor[0]);
        merge.survivorAsOf = asOf(survivor[0]);
        merge.combinedDescription = "both";
        request.changes.add(merge);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        List<Integer> listed = new ArrayList<Integer>();
        for (CloseOutService.Row row : plan.rows) {
            listed.add(Integer.valueOf(row.actionNextId));
            assertFalse(row.role, row.role.contains("link"));
        }
        assertEquals(java.util.Arrays.asList(ids[0], absorbed[0], survivor[0], blocked[0], 0), listed);
        assertEquals(4, ((List<?>) CloseOutJson.planMap(plan).get("confirmRows")).size());
        assertEquals("the row keeps the action's own asOf", asOf(ids[0]), plan.rows.get(0).asOf);

        // A change to a copy after the preview refuses, naming the action and not the copy.
        confirm(request, plan);
        exec("update action_next set next_change_date = '2026-03-03 11:00:00' where action_next_id = " + ids[2]);
        String before = snapshot();
        try {
            apply(request, null);
            fail("stale copy accepted");
        } catch (SessionException refused) {
            assertEquals(409, refused.getStatus());
            assertTrue(refused.getMessage(), refused.getMessage().contains("#" + ids[0]));
            assertFalse(refused.getMessage(), refused.getMessage().contains("#" + ids[2]));
        }
        assertEquals(before, snapshot());

        confirm(request, preview(request));
        Map<String, Object> result = apply(request, null);
        assertEquals(5, ((List<?>) result.get("rows")).size());
        assertEquals(java.util.Arrays.asList(ids[0], absorbed[0], survivor[0], blocked[0]), result.get("changedActionNextIds"));
        for (int i = 0; i < 3; i++) {
            assertEquals("C", string("select next_action_status from action_next where action_next_id = " + ids[i]));
            assertEquals("X", string("select next_action_status from action_next where action_next_id = " + absorbed[i]));
            assertEquals("both", string("select next_description from action_next where action_next_id = " + survivor[i]));
            assertEquals(today().toString(), string("select next_action_date from action_next where action_next_id = " + blocked[i]));
            assertEquals(1, count("select count(*) from action_next where follows_action_next_id = " + ids[i]));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void mcpChangesReachEveryCopyAndNeverNameThem() throws Exception {
        topicProjects();
        int[] ids = linkedAction(900600, "shared task");
        mcpChange("{\"type\":\"update_action\",\"actionNextId\":" + ids[0] + ",\"asOf\":\"" + asOf(ids[0])
                + "\",\"description\":\"reworded\",\"nextActionType\":\"MIGHT\",\"estimateMinutes\":25,"
                + "\"linkUrl\":\"https://example.org/x\",\"performedBy\":\"claude-code\"}");
        assertEquals("reworded", string("select next_description from action_next where action_next_id = " + ids[2]));
        assertEquals(1, distinct("concat_ws('|', next_description, next_action_type, next_time_estimate, link_url, "
                + "performed_by_agent)", ids));
        mcpChange("{\"type\":\"reschedule_action\",\"actionNextId\":" + ids[0] + ",\"asOf\":\"" + asOf(ids[0])
                + "\",\"scheduledDate\":\"" + today().plusDays(4) + "\",\"deadlineDate\":\"" + today().plusDays(9) + "\"}");
        assertEquals(today().plusDays(4).toString(), string("select next_action_date from action_next where action_next_id = " + ids[1]));
        assertEquals(1, distinct("concat_ws('|', next_action_date, next_deadline_date, next_change_date)", ids));

        Map<String, Object> split = mcpChange("{\"type\":\"split_action\",\"actionNextId\":" + ids[0] + ",\"asOf\":\""
                + asOf(ids[0]) + "\",\"newActions\":[{\"description\":\"part one\"},{\"description\":\"part two\"}]}");
        List<Integer> parts = (List<Integer>) split.get("createdActionNextIds");
        assertEquals(2, parts.size());
        assertEquals(3, count("select count(*) from action_next where next_action_status = 'X'"));
        for (Integer part : parts) {
            assertEquals(PROJECT_ID, count("select project_id from action_next where action_next_id = " + part));
            assertEquals(3, count("select count(distinct project_id) from action_next where action_set_id = "
                    + "(select action_set_id from (select * from action_next) a where a.action_next_id = " + part + ")"));
        }
        for (int id : ids) {
            assertEquals(2, count("select count(*) from action_next where follows_action_next_id = " + id));
        }

        int first = parts.get(0).intValue();
        Map<String, Object> done = mcpChange("{\"type\":\"complete_action\",\"actionNextId\":" + first + ",\"asOf\":\""
                + asOf(first) + "\",\"followUp\":{\"description\":\"next bit\"}}");
        assertFalse(done.toString(), done.toString().contains("inked"));
        assertEquals(3, count("select count(*) from action_next where next_description = 'next bit'"));
        assertEquals(3, count("select count(*) from action_next where next_description = 'part one' and next_action_status = 'C'"));

        int second = parts.get(1).intValue();
        mcpChange("{\"type\":\"remove_action\",\"actionNextId\":" + second + ",\"asOf\":\"" + asOf(second) + "\"}");
        assertEquals(3, count("select count(*) from action_next where next_description = 'part two' and next_action_status = 'X'"));

        Map<String, Object> shared = mcpChange("{\"type\":\"create_action\",\"projectId\":" + PROJECT_ID
                + ",\"description\":\"tell them\",\"linkedProjectIds\":[" + TOPIC_PROJECT_ID + "]}");
        assertNull(shared.get("linkedActions"));
        Map<String, Object> project = ((List<Map<String, Object>>) shared.get("sharedWithProjects")).get(0);
        assertEquals(Integer.valueOf(TOPIC_PROJECT_ID), project.get("projectId"));
        assertNull(project.get("actionNextId"));
    }

    @Test
    public void unlinkedProjectsKeepTheirOwnCopies() throws Exception {
        topicProjects();
        int[] ids = linkedAction(900600, "shared task");
        // Narrow the link to Nigeria: Canada's copy is on its own.
        exec("update project_patch_link set link_type = 'DIRECT_PROJECT', linked_patch_project_id = " + TOPIC_PROJECT_ID);
        String canada = string("select concat_ws('|', next_action_date, next_change_date, next_action_status) from action_next "
                + "where action_next_id = " + ids[2]);
        mcpChange("{\"type\":\"reschedule_action\",\"actionNextId\":" + ids[0] + ",\"asOf\":\"" + asOf(ids[0])
                + "\",\"scheduledDate\":\"" + today().plusDays(4) + "\"}");
        assertEquals(today().plusDays(4).toString(), string("select next_action_date from action_next where action_next_id = " + ids[1]));

        // No link at all: closing the private action leaves both.
        exec("delete from project_patch_link");
        CloseOutService.Request request = closeOut(ids[0]);
        confirm(request, preview(request));
        apply(request, null);
        assertEquals("C", string("select next_action_status from action_next where action_next_id = " + ids[0]));
        assertEquals("R", string("select next_action_status from action_next where action_next_id = " + ids[1]));
        assertEquals(canada, string("select concat_ws('|', next_action_date, next_change_date, next_action_status) from "
                + "action_next where action_next_id = " + ids[2]));
        assertEquals(1, count("select count(*) from action_next where follows_action_next_id is not null"));
    }

    @Test
    public void mergeCancelsTheAbsorbedActionAndTheSurvivorsHistoryReachesIt() throws Exception {
        int closed = action(PROJECT_ID, "draft plan", today(), null, null);
        int olderStep = action(PROJECT_ID, "earlier step of B", today().minusDays(5), null, null);
        exec("update action_next set next_action_status = 'C' where action_next_id = " + olderStep);
        final int absorbed = action(PROJECT_ID, "B", today(), null, null);
        exec("update action_next set follows_action_next_id = " + olderStep + " where action_next_id = " + absorbed);
        final int survivor = action(PROJECT_ID, "A", today(), null, null);
        CloseOutService.Request request = closeOut(closed);
        CloseOutService.ChangeSpec change = change(absorbed, "merge");
        change.survivorActionNextId = Integer.valueOf(survivor);
        change.survivorAsOf = asOf(survivor);
        change.combinedDescription = "A and B together";
        request.changes.add(change);
        CloseOutService.Plan plan = preview(request);
        assertTrue(plan.errors.toString(), plan.isOk());
        confirm(request, plan);
        apply(request, null);
        assertEquals("X", string("select next_action_status from action_next where action_next_id = " + absorbed));
        assertEquals("A and B together", string("select next_description from action_next where action_next_id = " + survivor));
        assertEquals(survivor, count("select survivor_action_next_id from action_taken where survivor_action_next_id is not null"));
        List<Integer> steps = request(new Work<List<Integer>>() {
            public List<Integer> run(Session session, WebUser webUser) {
                ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(survivor));
                return SessionCommandService.stepIds(new org.dandeliondaily.shared.service.ActionThreadService()
                        .history(session, action, 10));
            }
        });
        assertTrue(steps.toString(), steps.contains(Integer.valueOf(absorbed)));
        assertTrue(steps.toString(), steps.contains(Integer.valueOf(olderStep)));
    }

    @Test
    public void aRetriedClaimGetsTheCommittedAttemptBack() throws Exception {
        exec("delete from api_idempotency where client_id = " + CLIENT_ID);
        final int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        Work<AgentRunService.Outcome> claimOnce = new Work<AgentRunService.Outcome>() {
            public AgentRunService.Outcome run(Session session, WebUser webUser) {
                return runService.claim(session, webUser, WORKSPACE_ID, CLIENT_ID, prep, "claim-retry-test-1", new Date());
            }
        };
        AgentRunService.Outcome first = request(claimOnce);
        AgentRunService.Outcome again = request(claimOnce); // the runner never saw the first answer
        assertEquals(200, again.status);
        assertEquals(token(first), token(again));
        assertEquals(Boolean.TRUE, again.body.get("replayed"));
        assertEquals("one attempt, not an orphan plus a refusal", 1,
                count("select count(*) from agent_run where action_next_id = " + prep));
        try {
            request(new Work<AgentRunService.Outcome>() {
                public AgentRunService.Outcome run(Session session, WebUser webUser) {
                    return runService.claim(session, webUser, WORKSPACE_ID, CLIENT_ID, prep, "claim-retry-test-2",
                            new Date());
                }
            });
            fail("a new key is a new claim");
        } catch (SessionException e) {
            assertEquals(409, e.getStatus());
        }
        exec("delete from api_idempotency where client_id = " + CLIENT_ID);
    }

    @Test
    public void thePollNeverWaitsForTheLock() throws Exception {
        int prep = action(PROJECT_ID, "Prepare daily triage", today(), "claude-code", null);
        Session holder = factory.openSession();
        Transaction tx = holder.beginTransaction();
        try {
            holder.createSQLQuery(AgentRunService.LOCK_ROW_SQL + " for update").list(); // a long claim elsewhere
            long started = System.currentTimeMillis();
            List<Integer> ids = eligible();
            assertTrue("poll waited " + (System.currentTimeMillis() - started) + " ms",
                    System.currentTimeMillis() - started < 5000);
            assertTrue(ids.contains(Integer.valueOf(prep)));
        } finally {
            tx.rollback();
            holder.close();
        }
    }

    @Test
    public void historyFollowsTheChainNotTheDates() throws Exception {
        int first = action(PROJECT_ID, "first step", today().minusDays(1), null, null);
        int second = action(PROJECT_ID, "second step", today().minusDays(9), null, null);
        int third = action(PROJECT_ID, "third step", today().minusDays(5), null, null);
        final int current = action(PROJECT_ID, "current", today(), null, null);
        exec("update action_next set next_action_status = 'C' where action_next_id in (" + first + "," + second + ","
                + third + ")",
                "update action_next set next_change_date = '2026-01-09' where action_next_id = " + first,
                "update action_next set next_change_date = '2026-01-02' where action_next_id = " + second,
                "update action_next set next_change_date = '2026-01-05' where action_next_id = " + third,
                "update action_next set follows_action_next_id = " + first + " where action_next_id = " + second,
                "update action_next set follows_action_next_id = " + second + " where action_next_id = " + third,
                "update action_next set follows_action_next_id = " + third + " where action_next_id = " + current);
        List<Integer> steps = request(new Work<List<Integer>>() {
            public List<Integer> run(Session session, WebUser webUser) {
                ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(current));
                return SessionCommandService.stepIds(new org.dandeliondaily.shared.service.ActionThreadService()
                        .history(session, action, 10));
            }
        });
        assertEquals(java.util.Arrays.asList(Integer.valueOf(third), Integer.valueOf(second), Integer.valueOf(first)),
                steps);
    }

    @Test
    public void startBriefOmitsInaccessiblePredecessors() throws Exception {
        int privateStep = action(PROJECT_ID, "someone else's step", today().minusDays(2), null, null);
        exec("update action_next set contact_id = " + OTHER_CONTACT_ID + ", next_action_status = 'C' where action_next_id = " + privateStep);
        int ownStep = action(PROJECT_ID, "my earlier step", today().minusDays(1), null, null);
        exec("update action_next set next_action_status = 'C', follows_action_next_id = " + privateStep
                + " where action_next_id = " + ownStep);
        final int current = action(PROJECT_ID, "current", today(), null, null);
        exec("update action_next set follows_action_next_id = " + ownStep + " where action_next_id = " + current);
        final int launchId = launch(current, "start");
        Map<String, Object> brief = request(new Work<Map<String, Object>>() {
            public Map<String, Object> run(Session session, WebUser webUser) {
                return commandService.brief(session, webUser, launchId);
            }
        });
        String thread = String.valueOf(brief.get("thread"));
        assertTrue(thread, thread.contains("my earlier step"));
        assertFalse(thread, thread.contains("someone else's step"));
        assertNotNull(((Map<?, ?>) brief.get("action")).get("notes"));
    }
}
