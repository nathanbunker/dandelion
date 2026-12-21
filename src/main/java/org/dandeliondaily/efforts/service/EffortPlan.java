package org.dandeliondaily.efforts.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.openimmunizationsoftware.pt.model.EffortStep;

/**
 * An Effort's plan held in memory while it is edited: every step in position order, dropped ones
 * too. Each edit keeps the rules (one Conclude step, always last and never removed; at most one
 * current step; positions 1..N) and records a log line. No database access, so the rules can be
 * tested on their own; EffortService loads the steps and saves what changed.
 *
 * <p>Step numbers people see count only the steps that are not dropped. Positions given to
 * {@link #addStep} and {@link #moveStep} are such numbers.
 */
public class EffortPlan {

    public static final String STATE_TODO = "TODO";
    public static final String STATE_CURRENT = "CURRENT";
    public static final String STATE_DONE = "DONE";
    public static final String STATE_DROPPED = "DROPPED";
    public static final String KIND_STEP = "STEP";
    public static final String KIND_CONCLUDE = "CONCLUDE";

    public static final String CONCLUDE_TEXT = "Conclude: confirm \"done when\" is met, write the outcome, "
            + "and settle each follow-up";

    public static final int MAX_STEP_TEXT = 1200;
    public static final int MAX_STEPS = 200;

    /** A log line the edit produced; the step may not have an id yet. */
    public static class LogLine {
        private final String kind;
        private final String text;
        private final EffortStep step;

        LogLine(String kind, String text, EffortStep step) {
            this.kind = kind;
            this.text = text;
            this.step = step;
        }

        public String getKind() {
            return kind;
        }

        public String getText() {
            return text;
        }

        public EffortStep getStep() {
            return step;
        }
    }

    private final int effortId;
    private final List<EffortStep> steps;
    private final List<EffortStep> added = new ArrayList<EffortStep>();
    private final List<LogLine> log = new ArrayList<LogLine>();

    public EffortPlan(int effortId, List<EffortStep> steps) {
        this.effortId = effortId;
        this.steps = new ArrayList<EffortStep>(steps);
    }

    /**
     * A detached copy of the steps (same ids, new objects), for a preview that must not change the
     * loaded rows: edits to the copy are never saved.
     */
    public static EffortPlan copyOf(int effortId, List<EffortStep> steps) {
        List<EffortStep> copies = new ArrayList<EffortStep>();
        for (EffortStep step : steps) {
            EffortStep copy = new EffortStep();
            copy.setEffortStepId(step.getEffortStepId());
            copy.setEffortId(step.getEffortId());
            copy.setPosition(step.getPosition());
            copy.setStepText(step.getStepText());
            copy.setStepState(step.getStepState());
            copy.setStepKind(step.getStepKind());
            copy.setActionNextId(step.getActionNextId());
            copy.setDoneDate(step.getDoneDate());
            copy.setDropReason(step.getDropReason());
            copies.add(copy);
        }
        return new EffortPlan(effortId, copies);
    }

    /** A new plan holding only the Conclude step. */
    public static EffortPlan empty(int effortId) {
        EffortPlan plan = new EffortPlan(effortId, new ArrayList<EffortStep>());
        EffortStep conclude = plan.newStep(CONCLUDE_TEXT, STATE_TODO, KIND_CONCLUDE);
        plan.steps.add(conclude);
        plan.renumber();
        return plan;
    }

    // ---- reads ----

    public List<EffortStep> getSteps() {
        return steps;
    }

    /** Steps created by edits, to be saved. */
    public List<EffortStep> getAdded() {
        return added;
    }

    public List<LogLine> getLog() {
        return log;
    }

    /** The steps not dropped, in order; Conclude is last. */
    public List<EffortStep> visible() {
        List<EffortStep> list = new ArrayList<EffortStep>();
        for (EffortStep step : steps) {
            if (!STATE_DROPPED.equals(step.getStepState())) {
                list.add(step);
            }
        }
        return list;
    }

    /** The step's number among the steps not dropped, or null when it is dropped. */
    public Integer number(EffortStep step) {
        int n = 0;
        for (EffortStep each : steps) {
            if (STATE_DROPPED.equals(each.getStepState())) {
                continue;
            }
            n++;
            if (each == step) {
                return Integer.valueOf(n);
            }
        }
        return null;
    }

    public EffortStep current() {
        for (EffortStep step : steps) {
            if (STATE_CURRENT.equals(step.getStepState())) {
                return step;
            }
        }
        return null;
    }

    public EffortStep conclude() {
        for (EffortStep step : steps) {
            if (KIND_CONCLUDE.equals(step.getStepKind())) {
                return step;
            }
        }
        return null;
    }

    /** Steps still to do before the goal: the plan steps (not Conclude) that are to do or current. */
    public int stepsToGoal() {
        int count = 0;
        for (EffortStep step : steps) {
            if (KIND_STEP.equals(step.getStepKind()) && (STATE_TODO.equals(step.getStepState())
                    || STATE_CURRENT.equals(step.getStepState()))) {
                count++;
            }
        }
        return count;
    }

    /** The to-do steps after the current one (or from the start when none is current), up to max. */
    public List<EffortStep> upcoming(int max) {
        List<EffortStep> list = new ArrayList<EffortStep>();
        EffortStep current = current();
        boolean past = current == null;
        for (EffortStep step : steps) {
            if (step == current) {
                past = true;
                continue;
            }
            if (past && STATE_TODO.equals(step.getStepState()) && list.size() < max) {
                list.add(step);
            }
        }
        return list;
    }

    public EffortStep find(int effortStepId) {
        for (EffortStep step : steps) {
            if (step.getEffortStepId() == effortStepId && effortStepId != 0) {
                return step;
            }
        }
        return null;
    }

    // ---- edits ----

    /** Adds a to-do step at the given number (null: just before Conclude). */
    public EffortStep addStep(String text, Integer position) {
        String value = requireText(text);
        checkRoom(1);
        EffortStep step = newStep(value, STATE_TODO, KIND_STEP);
        insertAt(step, position);
        log.add(new LogLine("STEP_ADDED", "Added step " + number(step) + ": " + value, step));
        return step;
    }

    /** Adds a step that is already done (a converted thread's earlier steps), before Conclude. */
    public EffortStep addDoneStep(String text, Integer actionNextId, Date doneDate) {
        checkRoom(1);
        EffortStep step = newStep(requireText(text), STATE_DONE, KIND_STEP);
        step.setActionNextId(actionNextId);
        step.setDoneDate(doneDate);
        insertAt(step, null);
        return step;
    }

    /** Adds a dropped step (a converted thread's cancelled steps), before Conclude. */
    public EffortStep addDroppedStep(String text, Integer actionNextId, String reason) {
        checkRoom(1);
        EffortStep step = newStep(requireText(text), STATE_DROPPED, KIND_STEP);
        step.setActionNextId(actionNextId);
        step.setDropReason(truncate(reason));
        insertAt(step, null);
        return step;
    }

    /**
     * Replaces a step with several: the step keeps its id (and any action pointing at it) and takes
     * the first text; the rest follow it as new to-do steps, and the steps after move along.
     */
    public List<EffortStep> splitStep(EffortStep step, List<String> texts) {
        requireEditable(step, "split");
        if (texts == null || texts.size() < 2) {
            throw new IllegalArgumentException("split_step needs at least two texts.");
        }
        List<String> values = new ArrayList<String>();
        for (String text : texts) {
            values.add(requireText(text));
        }
        checkRoom(values.size() - 1);
        String before = step.getStepText();
        step.setStepText(values.get(0));
        List<EffortStep> result = new ArrayList<EffortStep>();
        result.add(step);
        int index = steps.indexOf(step);
        for (int i = 1; i < values.size(); i++) {
            EffortStep piece = newStep(values.get(i), STATE_TODO, KIND_STEP);
            steps.add(index + i, piece);
            result.add(piece);
        }
        renumber();
        log.add(new LogLine("STEP_SPLIT", "Split \"" + before + "\" into " + values.size() + " steps: "
                + String.join("; ", values), step));
        return result;
    }

    public void rewordStep(EffortStep step, String text) {
        requireStep(step);
        if (KIND_CONCLUDE.equals(step.getStepKind())) {
            throw new IllegalArgumentException("The Conclude step can't be reworded.");
        }
        if (STATE_DROPPED.equals(step.getStepState())) {
            throw new IllegalArgumentException("Step " + step.getEffortStepId() + " is dropped.");
        }
        String value = requireText(text);
        String before = step.getStepText();
        if (value.equals(before)) {
            return;
        }
        step.setStepText(value);
        log.add(new LogLine("STEP_REWORDED", "Reworded step " + number(step) + ": \"" + before + "\" is now \""
                + value + "\"", step));
    }

    /** Moves a step to a new number; Conclude stays last. */
    public void moveStep(EffortStep step, int position) {
        requireEditable(step, "moved");
        Integer from = number(step);
        steps.remove(step);
        insertAt(step, Integer.valueOf(position));
        Integer to = number(step);
        if (!to.equals(from)) {
            log.add(new LogLine("STEP_MOVED", "Moved \"" + step.getStepText() + "\" from step " + from + " to step "
                    + to, step));
        }
    }

    public void dropStep(EffortStep step, String reason) {
        requireEditable(step, "dropped");
        String value = reason == null || reason.trim().isEmpty() ? null : reason.trim();
        log.add(new LogLine("STEP_DROPPED", "Dropped step " + number(step) + ": \"" + step.getStepText() + "\""
                + (value == null ? "" : " (" + value + ")"), step));
        step.setStepState(STATE_DROPPED);
        step.setDropReason(truncate(value));
        renumber();
    }

    /** Makes a step the current one; the step that was current goes back to to-do. */
    public void setCurrent(EffortStep step) {
        requireStep(step);
        if (!STATE_TODO.equals(step.getStepState()) && !STATE_CURRENT.equals(step.getStepState())) {
            throw new IllegalArgumentException("Only a to-do step can become current; step "
                    + step.getEffortStepId() + " is " + step.getStepState() + ".");
        }
        EffortStep previous = current();
        if (previous == step) {
            return;
        }
        if (previous != null) {
            previous.setStepState(STATE_TODO);
        }
        step.setStepState(STATE_CURRENT);
        log.add(new LogLine("CURRENT_SET", "Current step is now " + number(step) + ": " + step.getStepText(), step));
    }

    /** Marks a plan step done. It doesn't make another step current. */
    public void markDone(EffortStep step, Integer actionNextId, Date when) {
        requireStep(step);
        if (KIND_CONCLUDE.equals(step.getStepKind())) {
            throw new IllegalArgumentException("Conclude is done by concluding the Effort, not as a step.");
        }
        if (!STATE_TODO.equals(step.getStepState()) && !STATE_CURRENT.equals(step.getStepState())) {
            throw new IllegalArgumentException("Step " + step.getEffortStepId() + " is already "
                    + step.getStepState() + ".");
        }
        step.setStepState(STATE_DONE);
        step.setDoneDate(when);
        if (actionNextId != null) {
            step.setActionNextId(actionNextId);
        }
        log.add(new LogLine("STEP_DONE", "Done step " + number(step) + ": " + step.getStepText(), step));
    }

    /** Marks the Conclude step done: the Effort is concluding. */
    public void markConcluded(Integer actionNextId, Date when) {
        EffortStep step = conclude();
        if (step == null) {
            throw new IllegalArgumentException("This Effort has no Conclude step.");
        }
        if (STATE_DONE.equals(step.getStepState())) {
            throw new IllegalArgumentException("This Effort is already concluded.");
        }
        step.setStepState(STATE_DONE);
        step.setDoneDate(when);
        if (actionNextId != null) {
            step.setActionNextId(actionNextId);
        }
    }

    /** The first to-do step in order (Conclude included), or null. */
    public EffortStep firstTodo() {
        for (EffortStep step : steps) {
            if (STATE_TODO.equals(step.getStepState())) {
                return step;
            }
        }
        return null;
    }

    // ---- helpers ----

    /** Puts a step (not in the list) at a visible number, never after Conclude. */
    private void insertAt(EffortStep step, Integer position) {
        if (position != null && position.intValue() < 1) {
            throw new IllegalArgumentException("Step positions start at 1.");
        }
        EffortStep conclude = conclude();
        int index = conclude == null ? steps.size() : steps.indexOf(conclude);
        if (position != null) {
            int n = 0;
            for (int i = 0; i < steps.size(); i++) {
                EffortStep each = steps.get(i);
                if (STATE_DROPPED.equals(each.getStepState())) {
                    continue;
                }
                n++;
                if (n == position.intValue()) {
                    index = Math.min(i, index);
                    break;
                }
            }
        }
        steps.add(index, step);
        renumber();
    }

    private void renumber() {
        for (int i = 0; i < steps.size(); i++) {
            steps.get(i).setPosition(i + 1);
        }
    }

    private EffortStep newStep(String text, String state, String kind) {
        EffortStep step = new EffortStep();
        step.setEffortId(effortId);
        step.setStepText(text);
        step.setStepState(state);
        step.setStepKind(kind);
        added.add(step);
        return step;
    }

    private void requireStep(EffortStep step) {
        if (step == null || !steps.contains(step)) {
            throw new IllegalArgumentException("No such step in this Effort.");
        }
    }

    private void requireEditable(EffortStep step, String verb) {
        requireStep(step);
        if (KIND_CONCLUDE.equals(step.getStepKind())) {
            throw new IllegalArgumentException("The Conclude step can't be " + verb + ": it is always the last step.");
        }
        if (STATE_DONE.equals(step.getStepState()) || STATE_DROPPED.equals(step.getStepState())) {
            throw new IllegalArgumentException("Step " + step.getEffortStepId() + " is " + step.getStepState()
                    + " and can't be " + verb + ".");
        }
    }

    private void checkRoom(int more) {
        if (steps.size() + more > MAX_STEPS) {
            throw new IllegalArgumentException("An Effort holds at most " + MAX_STEPS + " steps.");
        }
    }

    static String requireText(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("A step needs text.");
        }
        if (value.length() > MAX_STEP_TEXT) {
            throw new IllegalArgumentException("A step's text is at most " + MAX_STEP_TEXT + " characters.");
        }
        return value;
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_STEP_TEXT ? value : value.substring(0, MAX_STEP_TEXT);
    }
}
