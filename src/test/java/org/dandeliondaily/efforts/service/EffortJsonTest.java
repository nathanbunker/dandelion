package org.dandeliondaily.efforts.service;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Map;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortStep;

public class EffortJsonTest {

    @Test
    public void briefShowsThisStepTheNextStepsAndTheBudget() {
        Effort effort = new Effort();
        effort.setEffortId(4);
        effort.setEffortName("Admin reorg");
        effort.setEffortStatus(EffortService.STATUS_ACTIVE);
        effort.setGoalText("Admin screens reorganized");
        effort.setDoneWhenText("All phases deployed");
        effort.setBudgetMinutes(Integer.valueOf(300));
        effort.setDueDate(java.sql.Date.valueOf("2027-01-15"));
        effort.setChangedDate(new Date(0));

        EffortPlan plan = EffortPlan.empty(4);
        EffortStep done = plan.addDoneStep("Plan it", Integer.valueOf(1), new Date(0));
        EffortStep build = plan.addStep("Build it", null);
        plan.addStep("Review it", null);
        int id = 10;
        for (EffortStep step : plan.getAdded()) {
            step.setEffortStepId(id++);
        }
        plan.setCurrent(build);
        EffortFollowUp followUp = new EffortFollowUp();
        followUp.setDisposition(EffortService.FOLLOW_UP_OPEN);

        EffortService.View view = new EffortService.View(effort, null, plan,
                new ArrayList<EffortFollowUp>(Arrays.asList(followUp)), 250);
        ActionNext action = new ActionNext();
        action.setEffortId(Integer.valueOf(4));
        action.setEffortStepId(Integer.valueOf(build.getEffortStepId()));

        Map<String, Object> brief = EffortJson.brief(view, action, LocalDate.parse("2027-01-05"));
        assertEquals("Admin screens reorganized", brief.get("goal"));
        assertEquals("All phases deployed", brief.get("doneWhen"));
        assertEquals(Integer.valueOf(2), brief.get("stepsToGoal"));
        assertEquals(Integer.valueOf(4), brief.get("stepCount"));
        assertEquals(Long.valueOf(10), brief.get("daysToDue"));
        assertEquals(Arrays.asList("3. Review it", "4. " + EffortPlan.CONCLUDE_TEXT), brief.get("nextSteps"));
        @SuppressWarnings("unchecked")
        Map<String, Object> mine = (Map<String, Object>) brief.get("thisActionStep");
        assertEquals(Integer.valueOf(2), mine.get("number"));
        assertEquals("Build it", mine.get("text"));
        assertEquals("4h 10m of 5h", brief.get("budgetText"));
        assertEquals(Integer.valueOf(50), brief.get("budgetLeftMinutes"));
        assertEquals(Boolean.TRUE, brief.get("budgetWarning"));
        assertEquals(Integer.valueOf(1), brief.get("openFollowUps"));
        assertEquals(Integer.valueOf(1), plan.number(done));
    }
}
