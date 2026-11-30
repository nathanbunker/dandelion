package org.dandeliondaily.focus.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.manager.TrackerKeysManager;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.TimeSlot;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * The Focused Action page's queue filter: which kinds of action show in Left today, Up next and the
 * pick after Done. The choice is saved per user and applies only to the Focus page; the dashboard
 * always shows everything. The current action always shows, whatever its kind.
 */
public class FocusQueueFilter {

    /** User key holding the hidden categories, comma separated; empty shows everything. */
    public static final String KEY_FOCUS_QUEUE_HIDDEN = "focus.queue.hidden";

    public enum Category {
        COMMITTED("committed", "Committed"),
        WILL("will", "Will"),
        MIGHT("might", "Might"),
        PERSONAL_AM("personal-am", "Personal AM"),
        PERSONAL_PM("personal-pm", "Personal PM"),
        OTHER("other", "Other");

        private final String key;
        private final String label;

        Category(String key, String label) {
            this.key = key;
            this.label = label;
        }

        public String getKey() {
            return key;
        }

        public String getLabel() {
            return label;
        }

        public static Category fromKey(String key) {
            for (Category category : values()) {
                if (category.key.equals(key)) {
                    return category;
                }
            }
            return null;
        }
    }

    private final Set<Category> hidden;

    public FocusQueueFilter(Set<Category> hidden) {
        this.hidden = hidden == null || hidden.isEmpty() ? EnumSet.noneOf(Category.class) : EnumSet.copyOf(hidden);
    }

    public static FocusQueueFilter load(WebUser webUser, Session dataSession) {
        return new FocusQueueFilter(parse(TrackerKeysManager.getUserKeyValueNoFallback(KEY_FOCUS_QUEUE_HIDDEN, "",
                webUser, dataSession)));
    }

    public void save(WebUser webUser, Session dataSession) {
        TrackerKeysManager.saveKeyValue(KEY_FOCUS_QUEUE_HIDDEN, webUser, format(), dataSession);
    }

    /** Category keys, comma separated; unknown keys are ignored. */
    public static Set<Category> parse(String value) {
        Set<Category> result = EnumSet.noneOf(Category.class);
        if (value == null) {
            return result;
        }
        for (String part : value.split(",")) {
            Category category = Category.fromKey(part.trim());
            if (category != null) {
                result.add(category);
            }
        }
        return result;
    }

    public String format() {
        List<String> keys = new ArrayList<String>();
        for (Category category : hidden) {
            keys.add(category.getKey());
        }
        return String.join(",", keys);
    }

    public boolean isFiltering() {
        return !hidden.isEmpty();
    }

    public Set<Category> getHidden() {
        return Collections.unmodifiableSet(hidden);
    }

    public boolean shows(Category category) {
        return !hidden.contains(category);
    }

    public boolean shows(ActionNext action) {
        return action != null && shows(categoryOf(action));
    }

    /**
     * Personal (non-billable) actions go by part of day: WAKE and MORNING are AM, AFTERNOON and
     * EVENING PM. Work actions go by type, as the day strip colours them.
     */
    public static Category categoryOf(ActionNext action) {
        if (action == null) {
            return Category.OTHER;
        }
        if (!action.isBillable()) {
            TimeSlot slot = action.getTimeSlot();
            if (slot == TimeSlot.WAKE || slot == TimeSlot.MORNING) {
                return Category.PERSONAL_AM;
            }
            if (slot == TimeSlot.AFTERNOON || slot == TimeSlot.EVENING) {
                return Category.PERSONAL_PM;
            }
            return Category.OTHER;
        }
        String type = action.getNextActionType();
        if (type == null) {
            return Category.OTHER;
        }
        if (type.equals(ProjectNextActionType.COMMITTED_TO) || type.equals(ProjectNextActionType.OVERDUE_TO)) {
            return Category.COMMITTED;
        }
        if (type.equals(ProjectNextActionType.WILL) || type.equals(ProjectNextActionType.WILL_CONTACT)
                || type.equals(ProjectNextActionType.WILL_MEET) || type.equals(ProjectNextActionType.WILL_REVIEW)
                || type.equals(ProjectNextActionType.WILL_DOCUMENT)
                || type.equals(ProjectNextActionType.WILL_FOLLOW_UP)) {
            return Category.WILL;
        }
        if (type.equals(ProjectNextActionType.MIGHT) || type.equals(ProjectNextActionType.WOULD_LIKE_TO)
                || type.equals(ProjectNextActionType.GOAL)) {
            return Category.MIGHT;
        }
        return Category.OTHER;
    }

    /**
     * The action to move to when the automatic pick is hidden: the first shown action after
     * {@code afterActionNextId} in the queue, wrapping round, never that action itself. Null when
     * the filter hides every other action.
     */
    public ActionNext firstShownAfter(List<ActionNext> queue, int afterActionNextId) {
        int start = 0;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).getActionNextId() == afterActionNextId) {
                start = i + 1;
                break;
            }
        }
        for (int n = 0; n < queue.size(); n++) {
            ActionNext candidate = queue.get((start + n) % queue.size());
            if (candidate.getActionNextId() != afterActionNextId && shows(candidate)) {
                return candidate;
            }
        }
        return null;
    }
}
