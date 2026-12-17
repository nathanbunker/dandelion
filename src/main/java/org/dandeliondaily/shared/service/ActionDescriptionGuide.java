package org.dandeliondaily.shared.service;

import java.util.ArrayList;
import java.util.List;

/**
 * How an agent should write an action it creates: a short phrase that completes "I will ___" from
 * the person's point of view, with no project-name prefix (the project is already shown), and an
 * estimate of the person's attention time. One place for the rule so MCP close_out_action,
 * apply_changes and the session commands say and check the same thing.
 */
public final class ActionDescriptionGuide {

    /** Estimate given to an action an agent creates without one: the person's attention time. */
    public static final int DEFAULT_ESTIMATE_MINUTES = 15;

    /** Descriptions longer than this get a warning (never an error). */
    public static final int SHORT_DESCRIPTION = 40;

    /** Tool-description text for an action description field. */
    public static final String DESCRIPTION_HINT = "A short phrase that completes \"I will ___\" for the person, "
            + "under about " + SHORT_DESCRIPTION + " characters, e.g. \"Review Topic Space proposal\". No "
            + "project-name prefix (the project is already shown); no conditions, \"then\" steps or file names: "
            + "put those in notes.";

    /** Tool-description text for an estimateMinutes field. */
    public static final String ESTIMATE_HINT = "0-480; default " + DEFAULT_ESTIMATE_MINUTES + ". The person's "
            + "attention time only, never an agent's run time. Start an agent: 5. Review an agent's work and "
            + "give feedback: 10-15. Focus work: what it takes them, agreed with them; if it is over 60, ask "
            + "whether it should be split.";

    private ActionDescriptionGuide() {
    }

    /**
     * Warnings (never errors) for a description an agent wrote: too long, or starting with the
     * project's name. {@code label} names the field, e.g. "Next action 1".
     */
    public static List<String> warnings(String label, String description, String projectName) {
        List<String> warnings = new ArrayList<String>();
        if (description == null) {
            return warnings;
        }
        String text = description.trim();
        if (text.length() > SHORT_DESCRIPTION) {
            warnings.add(label + " is " + text.length() + " characters (\"" + text + "\"); aim for under "
                    + SHORT_DESCRIPTION + ": a short \"I will ___\" phrase, with the details in notes.");
        }
        if (startsWithProjectName(text, projectName)) {
            warnings.add(label + " starts with the project name \"" + projectName.trim()
                    + "\"; leave it out, the project is already shown.");
        }
        return warnings;
    }

    static boolean startsWithProjectName(String text, String projectName) {
        if (projectName == null) {
            return false;
        }
        String name = projectName.trim();
        if (name.length() < 3 || text.length() < name.length()) {
            return false;
        }
        if (!text.regionMatches(true, 0, name, 0, name.length())) {
            return false;
        }
        if (text.length() == name.length()) {
            return true;
        }
        char next = text.charAt(name.length());
        return !Character.isLetterOrDigit(next);
    }
}
