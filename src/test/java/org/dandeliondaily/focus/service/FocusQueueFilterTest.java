package org.dandeliondaily.focus.service;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import org.dandeliondaily.focus.service.FocusQueueFilter.Category;
import org.junit.Assert;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.TimeSlot;

public class FocusQueueFilterTest {

    @Test
    public void categoriesFollowTypeForWorkAndPartOfDayForPersonal() {
        Assert.assertEquals(Category.COMMITTED, FocusQueueFilter.categoryOf(work(1, ProjectNextActionType.COMMITTED_TO)));
        Assert.assertEquals(Category.WILL, FocusQueueFilter.categoryOf(work(2, ProjectNextActionType.WILL_MEET)));
        Assert.assertEquals(Category.MIGHT, FocusQueueFilter.categoryOf(work(3, ProjectNextActionType.MIGHT)));
        Assert.assertEquals(Category.OTHER, FocusQueueFilter.categoryOf(work(4, ProjectNextActionType.WAITING)));
        Assert.assertEquals(Category.PERSONAL_AM, FocusQueueFilter.categoryOf(personal(5, TimeSlot.MORNING)));
        Assert.assertEquals(Category.PERSONAL_PM, FocusQueueFilter.categoryOf(personal(6, TimeSlot.AFTERNOON)));
        Assert.assertEquals(Category.PERSONAL_AM, FocusQueueFilter.categoryOf(personal(7, TimeSlot.WAKE)));
        Assert.assertEquals(Category.PERSONAL_PM, FocusQueueFilter.categoryOf(personal(8, TimeSlot.EVENING)));
        Assert.assertEquals(Category.PERSONAL_PM, FocusQueueFilter.categoryOf(personal(9, null)));
    }

    @Test
    public void parseAndFormatRoundTripIgnoringUnknownKeys() {
        FocusQueueFilter filter = new FocusQueueFilter(FocusQueueFilter.parse("might, personal-pm,bogus"));
        Assert.assertEquals(EnumSet.of(Category.MIGHT, Category.PERSONAL_PM), filter.getHidden());
        Assert.assertEquals("might,personal-pm", filter.format());
        Assert.assertFalse(new FocusQueueFilter(FocusQueueFilter.parse("")).isFiltering());
    }

    @Test
    public void firstShownAfterSkipsHiddenAndWraps() {
        FocusQueueFilter filter = new FocusQueueFilter(EnumSet.of(Category.PERSONAL_PM));
        List<ActionNext> queue = Arrays.asList(work(1, ProjectNextActionType.WILL), personal(2, TimeSlot.AFTERNOON),
                work(3, ProjectNextActionType.COMMITTED_TO), personal(4, TimeSlot.AFTERNOON));
        Assert.assertEquals(3, filter.firstShownAfter(queue, 1).getActionNextId());
        Assert.assertEquals(1, filter.firstShownAfter(queue, 3).getActionNextId());
        // The worked action is no longer in the queue (Done): start from the top.
        Assert.assertEquals(1, filter.firstShownAfter(queue, 99).getActionNextId());
        FocusQueueFilter hideAll = new FocusQueueFilter(EnumSet.allOf(Category.class));
        Assert.assertNull(hideAll.firstShownAfter(queue, 1));
    }

    private ActionNext work(int id, String type) {
        ActionNext action = new ActionNext();
        action.setActionNextId(id);
        action.setBillable(true);
        action.setNextActionType(type);
        return action;
    }

    private ActionNext personal(int id, TimeSlot slot) {
        ActionNext action = work(id, ProjectNextActionType.WILL);
        action.setBillable(false);
        action.setTimeSlot(slot);
        return action;
    }
}
