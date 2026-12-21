package org.dandeliondaily.efforts.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.EffortStep;

public class EffortPlanTest {

    private EffortPlan plan;
    private int nextId = 100;

    @Before
    public void setup() {
        plan = EffortPlan.empty(7);
        save();
        plan.addStep("Inventory", null);
        plan.addStep("Propose", null);
        plan.addStep("Build", null);
        save();
        plan.getLog().clear();
    }

    /** Gives new steps ids, as EffortService does when it saves them. */
    private void save() {
        for (EffortStep step : plan.getAdded()) {
            step.setEffortStepId(nextId++);
        }
        plan.getAdded().clear();
    }

    private List<String> texts() {
        List<String> list = new ArrayList<String>();
        for (EffortStep step : plan.visible()) {
            list.add(plan.number(step) + " " + step.getStepText());
        }
        return list;
    }

    private EffortStep step(String text) {
        for (EffortStep step : plan.getSteps()) {
            if (step.getStepText().equals(text)) {
                return step;
            }
        }
        throw new AssertionError(text);
    }

    private void assertPositions() {
        for (int i = 0; i < plan.getSteps().size(); i++) {
            assertEquals(i + 1, plan.getSteps().get(i).getPosition());
        }
        EffortStep last = plan.getSteps().get(plan.getSteps().size() - 1);
        assertEquals(EffortPlan.KIND_CONCLUDE, last.getStepKind());
    }

    @Test
    public void newPlanEndsWithConclude() {
        assertEquals(Arrays.asList("1 Inventory", "2 Propose", "3 Build", "4 " + EffortPlan.CONCLUDE_TEXT), texts());
        assertEquals(3, plan.stepsToGoal());
        assertPositions();
    }

    @Test
    public void addAtPositionAndNeverAfterConclude() {
        plan.addStep("First", Integer.valueOf(1));
        plan.addStep("Way later", Integer.valueOf(99));
        assertEquals("1 First", texts().get(0));
        assertEquals("5 Way later", texts().get(4));
        assertEquals(6, texts().size());
        assertPositions();
        assertEquals(2, plan.getLog().size());
    }

    @Test
    public void splitKeepsIdAndMovesLaterStepsAlong() {
        EffortStep propose = step("Propose");
        int id = propose.getEffortStepId();
        plan.splitStep(propose, Arrays.asList("Propose topics", "Review proposal", "Set up"));
        save();
        assertEquals(Arrays.asList("1 Inventory", "2 Propose topics", "3 Review proposal", "4 Set up", "5 Build",
                "6 " + EffortPlan.CONCLUDE_TEXT), texts());
        assertEquals(id, step("Propose topics").getEffortStepId());
        assertEquals(5, plan.stepsToGoal());
        assertTrue(plan.getLog().get(0).getText().startsWith("Split \"Propose\" into 3 steps"));
        assertPositions();
    }

    @Test
    public void droppedStepsLoseTheirNumber() {
        plan.dropStep(step("Propose"), "not needed");
        assertEquals(Arrays.asList("1 Inventory", "2 Build", "3 " + EffortPlan.CONCLUDE_TEXT), texts());
        assertNull(plan.number(step("Propose")));
        assertEquals(2, plan.stepsToGoal());
        assertEquals("Dropped step 2: \"Propose\" (not needed)", plan.getLog().get(0).getText());
        assertPositions();
    }

    @Test
    public void moveUsesVisibleNumbers() {
        plan.dropStep(step("Inventory"), null);
        plan.moveStep(step("Build"), 1);
        assertEquals(Arrays.asList("1 Build", "2 Propose", "3 " + EffortPlan.CONCLUDE_TEXT), texts());
        plan.moveStep(step("Build"), 50);
        assertEquals(Arrays.asList("1 Propose", "2 Build", "3 " + EffortPlan.CONCLUDE_TEXT), texts());
        assertPositions();
    }

    @Test
    public void concludeCantBeMovedDroppedSplitOrReworded() {
        EffortStep conclude = plan.conclude();
        expectRefused(() -> plan.moveStep(conclude, 1));
        expectRefused(() -> plan.dropStep(conclude, null));
        expectRefused(() -> plan.splitStep(conclude, Arrays.asList("a", "b")));
        expectRefused(() -> plan.rewordStep(conclude, "x"));
        expectRefused(() -> plan.markDone(conclude, null, new Date()));
    }

    @Test
    public void oneCurrentStepAtATime() {
        plan.setCurrent(step("Inventory"));
        plan.setCurrent(step("Propose"));
        assertSame(step("Propose"), plan.current());
        assertEquals(EffortPlan.STATE_TODO, step("Inventory").getStepState());
        assertEquals(Arrays.asList(step("Build"), plan.conclude()), plan.upcoming(3));
    }

    @Test
    public void doneStepsCountNoLongerAndCantBeEdited() {
        plan.setCurrent(step("Inventory"));
        plan.markDone(step("Inventory"), Integer.valueOf(5), new Date());
        assertEquals(2, plan.stepsToGoal());
        assertNull(plan.current());
        assertEquals(Integer.valueOf(5), step("Inventory").getActionNextId());
        expectRefused(() -> plan.dropStep(step("Inventory"), null));
        expectRefused(() -> plan.moveStep(step("Inventory"), 3));
        expectRefused(() -> plan.setCurrent(step("Inventory")));
        plan.rewordStep(step("Inventory"), "Inventory materials");
    }

    @Test
    public void blankTextIsRefused() {
        expectRefused(() -> plan.addStep("  ", null));
        expectRefused(() -> plan.splitStep(step("Build"), Arrays.asList("only one")));
    }

    private static void expectRefused(Runnable edit) {
        try {
            edit.run();
            fail("expected a refusal");
        } catch (IllegalArgumentException expected) {
            // refused
        }
    }

    @Test
    public void copyLeavesTheSavedStepsAlone() {
        EffortStep first = plan.visible().get(0);
        EffortPlan copy = EffortPlan.copyOf(7, plan.getSteps());
        EffortStep copied = copy.find(first.getEffortStepId());
        copy.markDone(copied, Integer.valueOf(5), new Date());
        copy.setCurrent(copy.firstTodo());
        assertEquals(EffortPlan.STATE_DONE, copied.getStepState());
        assertEquals(EffortPlan.STATE_TODO, first.getStepState());
        assertNull(plan.current());
        assertEquals("Propose", copy.current().getStepText());
    }

    @Test
    public void concludeIsDoneOnlyByConcluding() {
        try {
            plan.markDone(plan.conclude(), null, new Date());
            fail("Conclude can't be marked done as a step");
        } catch (IllegalArgumentException expected) {
        }
        plan.markConcluded(Integer.valueOf(9), new Date());
        assertEquals(EffortPlan.STATE_DONE, plan.conclude().getStepState());
        assertEquals(Integer.valueOf(9), plan.conclude().getActionNextId());
        try {
            plan.markConcluded(null, new Date());
            fail("Concluded twice");
        } catch (IllegalArgumentException expected) {
        }
    }
}
