package org.dandeliondaily.shared.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.dandeliondaily.dashboard.service.DashboardActionOrdering;
import org.dandeliondaily.dashboard.service.DashboardCurrentActionService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * "Not now": put the current action off without completing it. One click moves it later today (the
 * end of its bucket), one bucket down (Committed to Will, Will to Might, still today), to Someday (a
 * Might becomes WOULD_LIKE_TO), to tomorrow, or to a chosen day. Only the choices that mean
 * something for the action are offered, and none for an action with a process stage (First,
 * Second, Penultimate, Last), whose place in the day is fixed. Linked-project twins change together.
 *
 * Changes are made inside the caller's open transaction. The caller writes the returned History
 * line and moves on to the next action, as Done does.
 */
public class ActionNotNowService {

    public enum Choice {
        LATER_TODAY, BUCKET_DOWN, SOMEDAY, TOMORROW, DAY;

        /** The choice named by {@code value} (case ignored), or null. */
        public static Choice parse(String value) {
            if (value == null) {
                return null;
            }
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException iae) {
                return null;
            }
        }
    }

    /** One choice offered for an action: what the button says and what it will do. */
    public static final class Option {
        private final Choice choice;
        private final String label;
        private final String title;

        Option(Choice choice, String label, String title) {
            this.choice = choice;
            this.label = label;
            this.title = title;
        }

        public Choice getChoice() {
            return choice;
        }

        public String getLabel() {
            return label;
        }

        public String getTitle() {
            return title;
        }
    }

    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US);

    /** The choices for this action, in menu order; empty when Not now does not apply. */
    public List<Option> options(Session dataSession, WebUser webUser, ActionNext action) {
        if (action == null || action.getProcessStage() != null) {
            return Collections.emptyList();
        }
        return optionsFor(action, orderedDay(dataSession, webUser), webUser);
    }

    /**
     * Puts the action off and returns the one-line History entry to write ("Not now: Committed →
     * Will"). {@code day} is only read for {@link Choice#DAY}.
     *
     * @throws IllegalArgumentException when the choice is not offered for this action or the day is
     *             not today or later
     */
    public String apply(Session dataSession, WebUser webUser, ActionNext action, Choice choice, LocalDate day) {
        if (action == null || choice == null) {
            throw new IllegalArgumentException("Not now: choose what to do with this action.");
        }
        if (action.getProcessStage() != null) {
            throw new IllegalArgumentException("Not now is not offered on a First, Second, Penultimate or Last action: "
                    + "its place in the day is fixed. Reschedule it instead.");
        }
        LocalDate today = webUser.getLocalDateToday();
        List<ActionNext> orderedDay = orderedDay(dataSession, webUser);
        if (choice == Choice.DAY) {
            if (day == null || day.isBefore(today)) {
                throw new IllegalArgumentException("Not now: pick today or a later day.");
            }
            if (day.equals(today)) {
                choice = Choice.LATER_TODAY;
            } else if (day.equals(today.plusDays(1))) {
                choice = Choice.TOMORROW;
            }
        }
        if (choice != Choice.DAY && !offers(optionsFor(action, orderedDay, webUser), choice)) {
            throw new IllegalArgumentException("Not now: that choice does not apply to this action any more.");
        }

        List<ActionNext> twins = SharedActionSiblings.resolve(dataSession, action);
        int bucket = DashboardActionOrdering.getCompletionBucket(action, webUser);
        String bucketLabel = DashboardActionOrdering.getBucketLabel(bucket);
        Date now = new Date();
        String history;
        switch (choice) {
            case LATER_TODAY:
                renumber(dataSession, moveToEndOfBucket(orderedDay, action, twins, webUser));
                history = "Not now: later today";
                break;
            case BUCKET_DOWN:
                String lowerType = bucket == DashboardActionOrdering.BUCKET_COMMITTED ? ProjectNextActionType.WILL
                        : ProjectNextActionType.MIGHT;
                for (ActionNext twin : twins) {
                    twin.setNextActionType(lowerType);
                    twin.setNextChangeDate(now);
                    dataSession.update(twin);
                }
                renumber(dataSession, moveToEndOfBucket(orderedDay, action, twins, webUser));
                history = "Not now: " + bucketLabel + " → "
                        + DashboardActionOrdering.getBucketLabel(DashboardActionOrdering.getCompletionBucket(action, webUser));
                break;
            case SOMEDAY:
                // Undated: a dated WOULD_LIKE_TO would come back tomorrow as overdue.
                for (ActionNext twin : twins) {
                    twin.setNextActionType(ProjectNextActionType.WOULD_LIKE_TO);
                    twin.setNextActionDate(null);
                    twin.setCompletionOrder(0);
                    twin.setNextChangeDate(now);
                    dataSession.update(twin);
                }
                history = "Not now: " + bucketLabel + " → Someday";
                break;
            case TOMORROW:
                moveTo(dataSession, twins, today.plusDays(1), now);
                history = "Not now: moved to tomorrow";
                break;
            default:
                moveTo(dataSession, twins, day, now);
                history = "Not now: moved to " + day.format(DAY_FORMAT);
                break;
        }
        return history;
    }

    private static void moveTo(Session dataSession, List<ActionNext> twins, LocalDate day, Date now) {
        for (ActionNext twin : twins) {
            twin.setNextActionDate(java.sql.Date.valueOf(day));
            twin.setCompletionOrder(0);
            twin.setNextChangeDate(now);
            dataSession.update(twin);
        }
    }

    private static boolean offers(List<Option> options, Choice choice) {
        for (Option option : options) {
            if (option.getChoice() == choice) {
                return true;
            }
        }
        return false;
    }

    private List<ActionNext> orderedDay(Session dataSession, WebUser webUser) {
        return new DashboardCurrentActionService().buildOrderedCycleList(webUser, dataSession);
    }

    /**
     * The choices for an action, given today's queue in Today column order. Later today needs
     * something else in the action's bucket after it (a Concurrent action, which Done never picks,
     * doesn't count); a bucket move needs the action on today's list.
     */
    static List<Option> optionsFor(ActionNext action, List<ActionNext> orderedDay, WebUser webUser) {
        List<Option> options = new ArrayList<Option>();
        if (action == null || action.getProcessStage() != null) {
            return options;
        }
        int bucket = DashboardActionOrdering.getCompletionBucket(action, webUser);
        int index = indexOf(orderedDay, action.getActionNextId());
        boolean onDay = index >= 0;
        if (onDay) {
            for (int i = index + 1; i < orderedDay.size(); i++) {
                ActionNext other = orderedDay.get(i);
                if (!other.isConcurrent() && !sameSet(other, action)
                        && DashboardActionOrdering.getCompletionBucket(other, webUser) == bucket) {
                    options.add(new Option(Choice.LATER_TODAY, "Later today",
                            "To the end of " + DashboardActionOrdering.getBucketLabel(bucket) + " today"));
                    break;
                }
            }
        }
        if (onDay && bucket == DashboardActionOrdering.BUCKET_COMMITTED) {
            options.add(new Option(Choice.BUCKET_DOWN, "Make it Will", "Will instead of Committed, at the end of Will today"));
        } else if (onDay && bucket == DashboardActionOrdering.BUCKET_WILL) {
            options.add(new Option(Choice.BUCKET_DOWN, "Make it Might", "Might instead of Will, at the end of Might today"));
        } else if (bucket == DashboardActionOrdering.BUCKET_MIGHT) {
            options.add(new Option(Choice.SOMEDAY, "Someday", "Off the day: kept as Would like to, with no date"));
        }
        options.add(new Option(Choice.TOMORROW, "Tomorrow", "To tomorrow, in the same bucket"));
        options.add(new Option(Choice.DAY, "Pick a day…", "Choose the day"));
        return options;
    }

    /**
     * Today's queue with the action (and any twins on the list) taken out and put at the end of the
     * action's bucket as it is now (after a bucket move, the new one). The queue is in bucket order,
     * so that is just before the first action of a later bucket.
     */
    static List<ActionNext> moveToEndOfBucket(List<ActionNext> orderedDay, ActionNext action, List<ActionNext> twins,
            WebUser webUser) {
        Set<Integer> movingIds = new HashSet<Integer>();
        movingIds.add(Integer.valueOf(action.getActionNextId()));
        for (ActionNext twin : twins) {
            movingIds.add(Integer.valueOf(twin.getActionNextId()));
        }
        List<ActionNext> rest = new ArrayList<ActionNext>();
        List<ActionNext> moving = new ArrayList<ActionNext>();
        for (ActionNext queued : orderedDay) {
            (movingIds.contains(Integer.valueOf(queued.getActionNextId())) ? moving : rest).add(queued);
        }
        if (moving.isEmpty()) {
            moving.add(action);
        }
        int bucket = DashboardActionOrdering.getCompletionBucket(action, webUser);
        int insertAt = rest.size();
        for (int i = 0; i < rest.size(); i++) {
            if (DashboardActionOrdering.getCompletionBucket(rest.get(i), webUser) > bucket) {
                insertAt = i;
                break;
            }
        }
        rest.addAll(insertAt, moving);
        return rest;
    }

    /** Numbers completionOrder 1..n down the list, as the day's rationalizing does. */
    private static void renumber(Session dataSession, List<ActionNext> ordered) {
        Date now = new Date();
        int completionOrder = 1;
        for (ActionNext queued : ordered) {
            if (queued.getCompletionOrder() != completionOrder) {
                queued.setCompletionOrder(completionOrder);
                queued.setNextChangeDate(now);
                dataSession.update(queued);
            }
            completionOrder++;
        }
    }

    private static int indexOf(List<ActionNext> list, int actionNextId) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getActionNextId() == actionNextId) {
                return i;
            }
        }
        return -1;
    }

    /** True when both actions are twins of one linked-project action (one SHARED action set). */
    private static boolean sameSet(ActionNext a, ActionNext b) {
        return a.getActionSet() != null && b.getActionSet() != null
                && a.getActionSet().getActionSetType() == org.openimmunizationsoftware.pt.model.ActionSetType.SHARED
                && a.getActionSet().getActionSetId() == b.getActionSet().getActionSetId();
    }
}
