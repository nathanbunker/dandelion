package org.openimmunizationsoftware.pt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.sql.Date;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;

public class ActionMoveInterceptorTest {

  private static final String[] NAMES = {"nextActionDate", "nextActionStatusString",
      "templateTypeString", "templateActionNextId", "movedCount", "firstScheduledDate"};

  private static Object[] state(String date, String status, String templateType,
      Integer templateActionNextId, int movedCount, String firstDate) {
    return new Object[] {date == null ? null : Date.valueOf(date), status, templateType,
        templateActionNextId, Integer.valueOf(movedCount),
        firstDate == null ? null : Date.valueOf(firstDate)};
  }

  private static int movedAfter(Object[] previous, Object[] current) {
    ActionMoveInterceptor.apply(new ActionNext(), current, previous, NAMES);
    return ((Integer) current[4]).intValue();
  }

  @Test
  public void laterDateCounts() {
    ActionNext action = new ActionNext();
    Object[] current = state("2026-12-19", "R", "", null, 1, "2026-12-10");
    assertTrue(ActionMoveInterceptor.apply(action, current,
        state("2026-12-18", "R", "", null, 1, "2026-12-10"), NAMES));
    assertEquals(2, ((Integer) current[4]).intValue());
    assertEquals(2, action.getMovedCount());
    assertEquals(Date.valueOf("2026-12-10"), current[5]);
  }

  @Test
  public void proposedActionCounts() {
    assertEquals(1, movedAfter(state("2026-12-18", "P", "", null, 0, "2026-12-18"),
        state("2026-12-20", "P", "", null, 0, "2026-12-18")));
  }

  @Test
  public void earlierDateDoesNotCount() {
    assertEquals(0, movedAfter(state("2026-12-18", "R", "", null, 0, "2026-12-18"),
        state("2026-12-17", "R", "", null, 0, "2026-12-18")));
  }

  @Test
  public void sameDayChangeDoesNotCount() {
    Object[] previous = state("2026-12-18", "R", "", null, 0, "2026-12-18");
    Object[] current = state("2026-12-18", "R", "", null, 0, "2026-12-18");
    assertFalse(ActionMoveInterceptor.apply(new ActionNext(), current, previous, NAMES));
    assertEquals(0, ((Integer) current[4]).intValue());
  }

  @Test
  public void sameDayWithTimeOfDayDoesNotCount() {
    Object[] previous = state("2026-12-18", "R", "", null, 0, "2026-12-18");
    Object[] current = state("2026-12-18", "R", "", null, 0, "2026-12-18");
    current[0] = new java.util.Date(Date.valueOf("2026-12-18").getTime() + 15L * 3600 * 1000);
    assertEquals(0, movedAfter(previous, current));
  }

  @Test
  public void firstDateDoesNotCountButIsRecorded() {
    Object[] current = state("2026-12-20", "R", "", null, 0, null);
    assertEquals(0, movedAfter(state(null, "R", "", null, 0, null), current));
    assertEquals(Date.valueOf("2026-12-20"), current[5]);
  }

  @Test
  public void firstScheduledDateIsSetOnce() {
    Object[] current = state("2026-12-22", "R", "", null, 0, "2026-12-20");
    movedAfter(state("2026-12-20", "R", "", null, 0, "2026-12-20"), current);
    assertEquals(Date.valueOf("2026-12-20"), current[5]);
  }

  @Test
  public void clearingDateDoesNotCount() {
    Object[] current = state(null, "R", "", null, 0, "2026-12-18");
    assertEquals(0, movedAfter(state("2026-12-18", "R", "", null, 0, "2026-12-18"), current));
    assertEquals(Date.valueOf("2026-12-18"), current[5]);
  }

  @Test
  public void templateInstanceDoesNotCount() {
    assertEquals(0, movedAfter(state("2026-12-18", "R", "", 42, 0, "2026-12-18"),
        state("2026-12-21", "R", "", 42, 0, "2026-12-18")));
  }

  @Test
  public void templateDoesNotCount() {
    assertEquals(0, movedAfter(state("2026-12-18", "R", "D", null, 0, "2026-12-18"),
        state("2026-12-19", "R", "D", null, 0, "2026-12-18")));
  }

  @Test
  public void closedActionDoesNotCount() {
    assertEquals(0, movedAfter(state("2026-12-18", "R", "", null, 0, "2026-12-18"),
        state("2026-12-19", "C", "", null, 0, "2026-12-18")));
    assertEquals(0, movedAfter(state("2026-12-18", "X", "", null, 0, "2026-12-18"),
        state("2026-12-19", "X", "", null, 0, "2026-12-18")));
  }

  @Test
  public void reopeningWithLaterDateDoesNotCount() {
    assertEquals(0, movedAfter(state("2026-12-18", "C", "", null, 0, "2026-12-18"),
        state("2026-12-19", "R", "", null, 0, "2026-12-18")));
  }

  @Test
  public void newActionGetsFirstScheduledDate() {
    ActionNext action = new ActionNext();
    Object[] state = state("2026-12-18", "R", "", null, 0, null);
    assertTrue(ActionMoveInterceptor.apply(action, state, null, NAMES));
    assertEquals(Date.valueOf("2026-12-18"), state[5]);
    assertNotNull(action.getFirstScheduledDate());
    assertEquals(0, ((Integer) state[4]).intValue());
  }

  @Test
  public void newActionWithoutDateStaysEmpty() {
    Object[] state = state(null, "R", "", null, 0, null);
    assertFalse(ActionMoveInterceptor.apply(new ActionNext(), state, null, NAMES));
    assertNull(state[5]);
  }
}
