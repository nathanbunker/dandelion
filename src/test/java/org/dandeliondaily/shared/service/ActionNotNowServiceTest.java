package org.dandeliondaily.shared.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProcessStage;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

public class ActionNotNowServiceTest {

    private final WebUser webUser = new WebUser();

    @Test
    public void committedWithMoreAfterItOffersLaterTodayAndMakeItWill() {
        ActionNext committed = action(1, ProjectNextActionType.COMMITTED_TO);
        ActionNext committed2 = action(2, ProjectNextActionType.COMMITTED_TO);
        ActionNext will = action(3, ProjectNextActionType.WILL);

        Assert.assertEquals(Arrays.asList("Later today", "Make it Will", "Tomorrow", "Pick a day…"),
                labels(ActionNotNowService.optionsFor(committed, Arrays.asList(committed, committed2, will), webUser)));
    }

    @Test
    public void lastInItsBucketHasNoLaterToday() {
        ActionNext will = action(1, ProjectNextActionType.WILL_CONTACT);
        ActionNext might = action(2, ProjectNextActionType.MIGHT);

        Assert.assertEquals(Arrays.asList("Make it Might", "Tomorrow", "Pick a day…"),
                labels(ActionNotNowService.optionsFor(will, Arrays.asList(will, might), webUser)));
    }

    @Test
    public void aConcurrentActionAfterItDoesNotCountForLaterToday() {
        ActionNext might = action(1, ProjectNextActionType.MIGHT);
        ActionNext concurrent = action(2, ProjectNextActionType.MIGHT);
        concurrent.setAttentionMode(org.openimmunizationsoftware.pt.model.ActionAttentionMode.CONCURRENT);
        Assert.assertTrue(concurrent.isConcurrent());

        Assert.assertEquals(Arrays.asList("Someday", "Tomorrow", "Pick a day…"),
                labels(ActionNotNowService.optionsFor(might, Arrays.asList(might, concurrent), webUser)));
    }

    @Test
    public void processStageActionsGetNoChoices() {
        ActionNext first = action(1, ProjectNextActionType.WILL);
        first.setProcessStage(ProcessStage.FIRST);

        Assert.assertTrue(ActionNotNowService.optionsFor(first, Arrays.asList(first), webUser).isEmpty());
    }

    @Test
    public void anActionNotOnTodaysListOnlyMovesToAnotherDay() {
        ActionNext will = action(1, ProjectNextActionType.WILL);

        Assert.assertEquals(Arrays.asList("Tomorrow", "Pick a day…"),
                labels(ActionNotNowService.optionsFor(will, Collections.<ActionNext>emptyList(), webUser)));
    }

    @Test
    public void laterTodayGoesToTheEndOfItsBucket() {
        ActionNext committed = action(1, ProjectNextActionType.COMMITTED_TO);
        ActionNext will1 = action(2, ProjectNextActionType.WILL);
        ActionNext will2 = action(3, ProjectNextActionType.WILL);
        ActionNext might = action(4, ProjectNextActionType.MIGHT);
        List<ActionNext> day = Arrays.asList(committed, will1, will2, might);

        Assert.assertEquals(Arrays.asList(1, 3, 2, 4),
                ids(ActionNotNowService.moveToEndOfBucket(day, will1, Arrays.asList(will1), webUser)));
    }

    @Test
    public void oneBucketDownGoesToTheEndOfTheLowerBucket() {
        ActionNext committed = action(1, ProjectNextActionType.COMMITTED_TO);
        ActionNext committed2 = action(2, ProjectNextActionType.COMMITTED_TO);
        ActionNext will = action(3, ProjectNextActionType.WILL);
        ActionNext might = action(4, ProjectNextActionType.MIGHT);
        List<ActionNext> day = Arrays.asList(committed, committed2, will, might);

        committed.setNextActionType(ProjectNextActionType.WILL);
        Assert.assertEquals(Arrays.asList(2, 3, 1, 4),
                ids(ActionNotNowService.moveToEndOfBucket(day, committed, Arrays.asList(committed), webUser)));
    }

    @Test
    public void intoAnEmptyBucketItGoesWhereThatBucketBelongs() {
        ActionNext committed = action(1, ProjectNextActionType.COMMITTED_TO);
        ActionNext might = action(2, ProjectNextActionType.MIGHT);
        List<ActionNext> day = Arrays.asList(committed, might);

        committed.setNextActionType(ProjectNextActionType.WILL);
        Assert.assertEquals(Arrays.asList(1, 2),
                ids(ActionNotNowService.moveToEndOfBucket(day, committed, Arrays.asList(committed), webUser)));
    }

    @Test
    public void choicesParseByName() {
        Assert.assertEquals(ActionNotNowService.Choice.LATER_TODAY, ActionNotNowService.Choice.parse("later_today"));
        Assert.assertNull(ActionNotNowService.Choice.parse("NEVER"));
        Assert.assertNull(ActionNotNowService.Choice.parse(null));
    }

    private ActionNext action(int id, String type) {
        ActionNext action = new ActionNext();
        action.setActionNextId(id);
        action.setNextActionType(type);
        action.setBillable(true);
        action.setNextActionDate(java.sql.Date.valueOf(webUser.getLocalDateToday()));
        return action;
    }

    private static List<String> labels(List<ActionNotNowService.Option> options) {
        List<String> labels = new ArrayList<String>();
        for (ActionNotNowService.Option option : options) {
            labels.add(option.getLabel());
        }
        return labels;
    }

    private static List<Integer> ids(List<ActionNext> actions) {
        List<Integer> ids = new ArrayList<Integer>();
        for (ActionNext action : actions) {
            ids.add(Integer.valueOf(action.getActionNextId()));
        }
        return ids;
    }
}
