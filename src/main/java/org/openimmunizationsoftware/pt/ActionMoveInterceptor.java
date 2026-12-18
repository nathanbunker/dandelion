package org.openimmunizationsoftware.pt;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import org.hibernate.EmptyInterceptor;
import org.hibernate.type.Type;
import org.openimmunizationsoftware.pt.model.ActionNext;

/**
 * Keeps action_next.moved_count and first_scheduled_date (docs/plans/Moved Count.md).
 *
 * Every date change goes through a Hibernate entity update, so this one hook sees all of them,
 * from the dashboard, Plan Ahead, Sundial and MCP alike. A move is a change of next_action_date
 * from a real date to a later day, while the action is open (Ready or Proposed) and is neither a
 * template nor a template instance. Setting a first date, pulling an action earlier, changes
 * within the same day, clearing the date (to backlog) and template carry-forward don't count.
 */
public class ActionMoveInterceptor extends EmptyInterceptor {

  private static final long serialVersionUID = 1L;

  static final String NEXT_ACTION_DATE = "nextActionDate";
  static final String STATUS = "nextActionStatusString";
  static final String TEMPLATE_TYPE = "templateTypeString";
  static final String TEMPLATE_ACTION_NEXT_ID = "templateActionNextId";
  static final String MOVED_COUNT = "movedCount";
  static final String FIRST_SCHEDULED_DATE = "firstScheduledDate";

  @Override
  public boolean onFlushDirty(Object entity, Serializable id, Object[] currentState,
      Object[] previousState, String[] propertyNames, Type[] types) {
    if (!(entity instanceof ActionNext)) {
      return false;
    }
    return apply((ActionNext) entity, currentState, previousState, propertyNames);
  }

  @Override
  public boolean onSave(Object entity, Serializable id, Object[] state, String[] propertyNames,
      Type[] types) {
    if (!(entity instanceof ActionNext)) {
      return false;
    }
    return apply((ActionNext) entity, state, null, propertyNames);
  }

  /** Updates state (and the entity, so the session sees the same values); true if changed. */
  static boolean apply(ActionNext entity, Object[] state, Object[] previousState,
      String[] propertyNames) {
    int dateIndex = indexOf(propertyNames, NEXT_ACTION_DATE);
    int countIndex = indexOf(propertyNames, MOVED_COUNT);
    int firstIndex = indexOf(propertyNames, FIRST_SCHEDULED_DATE);
    if (dateIndex < 0 || countIndex < 0 || firstIndex < 0) {
      return false;
    }
    boolean changed = false;
    Date newDate = (Date) state[dateIndex];
    if (newDate != null && state[firstIndex] == null) {
      state[firstIndex] = newDate;
      entity.setFirstScheduledDate(newDate);
      changed = true;
    }
    if (previousState != null && isMove(state, previousState, propertyNames)) {
      int count = state[countIndex] == null ? 0 : ((Integer) state[countIndex]).intValue();
      state[countIndex] = Integer.valueOf(count + 1);
      entity.setMovedCount(count + 1);
      changed = true;
    }
    return changed;
  }

  static boolean isMove(Object[] state, Object[] previousState, String[] propertyNames) {
    Date oldDate = (Date) value(previousState, propertyNames, NEXT_ACTION_DATE);
    Date newDate = (Date) value(state, propertyNames, NEXT_ACTION_DATE);
    if (oldDate == null || newDate == null) {
      return false;
    }
    if (!toLocalDate(newDate).isAfter(toLocalDate(oldDate))) {
      return false;
    }
    if (!isOpen(value(state, propertyNames, STATUS))
        || !isOpen(value(previousState, propertyNames, STATUS))) {
      return false;
    }
    if (value(state, propertyNames, TEMPLATE_ACTION_NEXT_ID) != null) {
      return false;
    }
    Object templateType = value(state, propertyNames, TEMPLATE_TYPE);
    return templateType == null || templateType.toString().isEmpty();
  }

  private static boolean isOpen(Object status) {
    return "R".equals(status) || "P".equals(status);
  }

  private static Object value(Object[] state, String[] propertyNames, String name) {
    int index = indexOf(propertyNames, name);
    return index < 0 ? null : state[index];
  }

  private static int indexOf(String[] propertyNames, String name) {
    for (int i = 0; i < propertyNames.length; i++) {
      if (name.equals(propertyNames[i])) {
        return i;
      }
    }
    return -1;
  }

  /** DATE columns are read and written in the JVM's zone, as McpActionContextSupport.toDateOnly does. */
  private static LocalDate toLocalDate(Date date) {
    if (date instanceof java.sql.Date) {
      return ((java.sql.Date) date).toLocalDate();
    }
    return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
  }
}
