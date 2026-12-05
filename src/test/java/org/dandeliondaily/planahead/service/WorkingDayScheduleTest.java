package org.dandeliondaily.planahead.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.Assert;
import org.junit.Test;
import org.openimmunizationsoftware.pt.model.TemplateType;

/**
 * Working-day schedule rules: weekly FWD/LWD and monthly FWD/LWD/WD{n}/WW{n}-{day}/WWL-{day}.
 * December 2026 starts on a Tuesday; its Fridays are the 4th, 11th, 18th and 25th.
 */
public class WorkingDayScheduleTest {

    private final SchedulePatternEvaluator evaluator = new SchedulePatternEvaluator();

    private static LocalDate dec(int day) {
        return LocalDate.of(2026, 12, day);
    }

    /** Weekdays are working days except the given days off. */
    private static Predicate<LocalDate> off(LocalDate... daysOff) {
        Set<LocalDate> offSet = new HashSet<LocalDate>(Arrays.asList(daysOff));
        return d -> SchedulePatternEvaluator.WEEKDAYS.test(d) && !offSet.contains(d);
    }

    private List<LocalDate> weekly(String pattern, Predicate<LocalDate> workday) {
        return evaluator.matchingDates(TemplateType.WEEKLY, pattern, dec(7), dec(13), workday);
    }

    private List<LocalDate> december(String pattern, Predicate<LocalDate> workday) {
        return evaluator.matchingDates(TemplateType.MONTHLY, pattern, dec(1), dec(31), workday);
    }

    // ---- Weekly ----

    @Test
    public void weeklyLastWorkingDay_normalWeek_isFriday() {
        Assert.assertEquals(Collections.singletonList(dec(11)), weekly("LWD", off()));
    }

    @Test
    public void weeklyLastWorkingDay_fridayOff_isThursday() {
        Assert.assertEquals(Collections.singletonList(dec(10)), weekly("LWD", off(dec(11))));
    }

    @Test
    public void weeklyLastWorkingDay_thursdayAndFridayOff_isWednesday() {
        Assert.assertEquals(Collections.singletonList(dec(9)), weekly("LWD", off(dec(10), dec(11))));
    }

    @Test
    public void weeklyLastWorkingDay_weekOff_isNone() {
        Assert.assertTrue(weekly("LWD", off(dec(7), dec(8), dec(9), dec(10), dec(11))).isEmpty());
    }

    @Test
    public void weeklyLastWorkingDay_saturdayWorked_isSaturday() {
        Predicate<LocalDate> workday = d -> SchedulePatternEvaluator.WEEKDAYS.test(d) || d.equals(dec(12));
        Assert.assertEquals(Collections.singletonList(dec(12)), weekly("LWD", workday));
    }

    @Test
    public void weeklyFirstWorkingDay_mondayOff_isTuesday() {
        Assert.assertEquals(Collections.singletonList(dec(7)), weekly("FWD", off()));
        Assert.assertEquals(Collections.singletonList(dec(8)), weekly("fwd", off(dec(7))));
    }

    @Test
    public void weeklyWorkingDay_rangeSplitsWeek_resolvesWholeWeekThenFilters() {
        // From Saturday the 12th: the week of the 7th resolves to Friday the 11th, outside the range.
        List<LocalDate> result = evaluator.matchingDates(TemplateType.WEEKLY, "LWD", dec(12), dec(20), off());
        Assert.assertEquals(Collections.singletonList(dec(18)), result);
        // To Wednesday the 16th: the week of the 14th resolves to Friday the 18th, outside the range.
        result = evaluator.matchingDates(TemplateType.WEEKLY, "LWD", dec(12), dec(16), off());
        Assert.assertTrue(result.isEmpty());
    }

    @Test
    public void weeklyFirstAndLast_bothDays() {
        Assert.assertEquals(Arrays.asList(dec(7), dec(11)), weekly("FWD,LWD", off()));
    }

    @Test
    public void weeklyWorkingDay_withoutCalendar_assumesWeekdays() {
        List<LocalDate> result = evaluator.matchingDates(TemplateType.WEEKLY, "LWD", dec(7), dec(13));
        Assert.assertEquals(Collections.singletonList(dec(11)), result);
    }

    // ---- Monthly ----

    @Test
    public void monthlyFirstWorkingDay() {
        Assert.assertEquals(Collections.singletonList(dec(1)), december("FWD", off()));
        Assert.assertEquals(Collections.singletonList(dec(2)), december("FWD", off(dec(1))));
    }

    @Test
    public void monthlyLastWorkingDay() {
        Assert.assertEquals(Collections.singletonList(dec(31)), december("LWD", off()));
        Assert.assertEquals(Collections.singletonList(dec(30)), december("LWD", off(dec(31))));
    }

    @Test
    public void monthlyNthWorkingDay() {
        Assert.assertEquals(Collections.singletonList(dec(3)), december("WD3", off()));
        Assert.assertEquals(Collections.singletonList(dec(4)), december("WD3", off(dec(2))));
        Assert.assertTrue(december("WD30", off()).isEmpty());
    }

    @Test
    public void monthlyNthWorkingWeekday() {
        Assert.assertEquals(Collections.singletonList(dec(7)), december("WW1-MON", off()));
        Assert.assertEquals(Collections.singletonList(dec(14)), december("WW1-MON", off(dec(7))));
        Assert.assertEquals(Arrays.asList(dec(7), dec(21)), december("WW1-MON,WW3-MON", off()));
        // December 2026 has four Mondays.
        Assert.assertTrue(december("WW5-MON", off()).isEmpty());
    }

    @Test
    public void monthlyLastWorkingWeekday() {
        Assert.assertEquals(Collections.singletonList(dec(25)), december("WWL-FRI", off()));
        Assert.assertEquals(Collections.singletonList(dec(18)), december("WWL-FRI", off(dec(25))));
    }

    @Test
    public void monthlyLastWorkingWeekday_allOff_isNone() {
        Assert.assertTrue(december("WWL-FRI", off(dec(4), dec(11), dec(18), dec(25))).isEmpty());
    }

    @Test
    public void monthlyExistingTokens_ignoreCalendar() {
        Assert.assertEquals(Collections.singletonList(dec(7)), december("W1-MON", off(dec(7))));
        Assert.assertEquals(Collections.singletonList(dec(25)), december("WL-FRI", off(dec(25))));
        Assert.assertEquals(Collections.singletonList(dec(15)), december("15", off(dec(15))));
    }

    @Test
    public void monthlyMalformedWorkingTokens_matchNothing() {
        for (String token : new String[] { "WD", "WD0", "WDX", "WW", "WW-MON", "WW1-XYZ", "WW6-MON", "WWX-MON" }) {
            Assert.assertTrue(token, december(token, off()).isEmpty());
        }
    }

    @Test
    public void quarterlyAndYearly_doNotAcceptWorkingTokens() {
        Assert.assertTrue(evaluator.matchingDates(TemplateType.QUARTERLY, "LWD", dec(1), dec(31).plusYears(1))
                .isEmpty());
        Assert.assertTrue(evaluator.matchingDates(TemplateType.QUARTERLY, "WD3", dec(1), dec(31).plusYears(1))
                .isEmpty());
    }

    @Test
    public void isWorkingDayToken() {
        Assert.assertTrue(SchedulePatternEvaluator.isWorkingDayToken(" lwd "));
        Assert.assertTrue(SchedulePatternEvaluator.isWorkingDayToken("FWD"));
        Assert.assertTrue(SchedulePatternEvaluator.isWorkingDayToken("WD3"));
        Assert.assertTrue(SchedulePatternEvaluator.isWorkingDayToken("WW1-MON"));
        Assert.assertTrue(SchedulePatternEvaluator.isWorkingDayToken("WWL-FRI"));
        Assert.assertFalse(SchedulePatternEvaluator.isWorkingDayToken("W1-MON"));
        Assert.assertFalse(SchedulePatternEvaluator.isWorkingDayToken("WL-FRI"));
        Assert.assertFalse(SchedulePatternEvaluator.isWorkingDayToken("FRI"));
        Assert.assertTrue(SchedulePatternEvaluator.hasWorkingDayToken("1,LWD"));
        Assert.assertFalse(SchedulePatternEvaluator.hasWorkingDayToken("MON,FRI"));
        Assert.assertFalse(SchedulePatternEvaluator.hasWorkingDayToken(null));
    }

    // ---- Moving an instance off a day that stopped being a working day ----

    @Test
    public void moveTarget_weekly_sameWeekFreeDate() {
        Set<LocalDate> scheduled = new HashSet<LocalDate>(Arrays.asList(dec(10), dec(18)));
        Assert.assertEquals(dec(10), TemplateGenerationService.findMoveTarget(TemplateType.WEEKLY,
                dec(11), dec(7), scheduled, new HashSet<LocalDate>()));
    }

    @Test
    public void moveTarget_weekly_occupiedOrPastOrOtherWeek_isNone() {
        Set<LocalDate> scheduled = new HashSet<LocalDate>(Arrays.asList(dec(10), dec(18)));
        Assert.assertNull(TemplateGenerationService.findMoveTarget(TemplateType.WEEKLY,
                dec(11), dec(7), scheduled, new HashSet<LocalDate>(Collections.singletonList(dec(10)))));
        Assert.assertNull(TemplateGenerationService.findMoveTarget(TemplateType.WEEKLY,
                dec(11), dec(11), scheduled, new HashSet<LocalDate>()));
        Assert.assertNull(TemplateGenerationService.findMoveTarget(TemplateType.WEEKLY,
                dec(11), dec(7), new HashSet<LocalDate>(Collections.singletonList(dec(18))),
                new HashSet<LocalDate>()));
    }

    @Test
    public void moveTarget_monthly_nearestFreeDateInMonth() {
        Set<LocalDate> scheduled = new HashSet<LocalDate>(Arrays.asList(dec(7), dec(14), dec(28)));
        Assert.assertEquals(dec(14), TemplateGenerationService.findMoveTarget(TemplateType.MONTHLY,
                dec(18), dec(1), scheduled, new HashSet<LocalDate>(Collections.singletonList(dec(7)))));
    }

    @Test
    public void periods_weekRunsMondayToSunday_monthIsCalendarMonth() {
        Assert.assertEquals(dec(28), TemplateGenerationService.periodStart(TemplateType.WEEKLY, dec(31)));
        Assert.assertEquals(LocalDate.of(2027, 1, 3), TemplateGenerationService.periodEnd(TemplateType.WEEKLY, dec(31)));
        Assert.assertEquals(dec(1), TemplateGenerationService.periodStart(TemplateType.MONTHLY, dec(18)));
        Assert.assertEquals(dec(31), TemplateGenerationService.periodEnd(TemplateType.MONTHLY, dec(18)));
    }

    // ---- Validation ----

    @Test
    public void personalTemplates_cannotUseWorkingDayRules() {
        try {
            TemplateEditService.checkNoWorkingDayRule(TemplateType.WEEKLY, "LWD", "");
            Assert.fail("expected a rejection");
        } catch (TemplateEditService.TemplateEditException e) {
            Assert.assertTrue(e.getMessage().contains("only work templates"));
        }
        TemplateEditService.checkNoWorkingDayRule(TemplateType.WEEKLY, "FRI", "LWD");
        TemplateEditService.checkNoWorkingDayRule(TemplateType.MONTHLY, "", "W1-MON");
    }

    @Test
    public void checkPattern_acceptsWorkingDayRules() {
        TemplateEditService service = new TemplateEditService();
        service.checkPattern(TemplateType.WEEKLY, "LWD", "", "", "", dec(5));
        service.checkPattern(TemplateType.MONTHLY, "", "FWD,LWD,WD3,WW1-MON,WWL-FRI", "", "", dec(5));
        try {
            service.checkPattern(TemplateType.MONTHLY, "", "WD0", "", "", dec(5));
            Assert.fail("expected a rejection");
        } catch (TemplateEditService.TemplateEditException e) {
            Assert.assertTrue(e.getMessage().contains("WD0"));
        }
    }
}
