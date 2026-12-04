package org.openimmunizationsoftware.pt.model;

/**
 * What kind of attention an action needs (action_next.attention_mode, src/db/v5.20.sql),
 * separate from its verb. FOCUS (stored as null or "FOCUS") is the normal case. CONCURRENT runs
 * alongside other work: an attended agent session, or anything else started and checked on. It
 * shows in the Agent bar's Ready group, not the switch bar, and automatic next-action selection
 * skips it. Its estimate is the person's attention time.
 */
public final class ActionAttentionMode {

    public static final String FOCUS = "FOCUS";
    public static final String CONCURRENT = "CONCURRENT";

    private ActionAttentionMode() {
    }

    /**
     * The stored value for user or MCP input: "FOCUS" or "CONCURRENT" (any case, trimmed). Blank
     * means FOCUS. Anything else is refused with an IllegalArgumentException.
     */
    public static String parse(String value) {
        String text = value == null ? "" : value.trim().toUpperCase();
        if (text.length() == 0 || FOCUS.equals(text)) {
            return FOCUS;
        }
        if (CONCURRENT.equals(text)) {
            return CONCURRENT;
        }
        throw new IllegalArgumentException("\"attentionMode\" must be FOCUS or CONCURRENT.");
    }

    /** The value for reads: FOCUS or CONCURRENT, never null. */
    public static String of(ActionNext action) {
        return action != null && action.isConcurrent() ? CONCURRENT : FOCUS;
    }

    /**
     * A follow-up takes its source's mode unless it was set on purpose: the next step of
     * concurrent work is usually concurrent too.
     */
    public static void inherit(ActionNext next, ActionNext source) {
        if (next != null && source != null && next.getAttentionMode() == null && source.isConcurrent()) {
            next.setAttentionMode(CONCURRENT);
        }
    }
}
