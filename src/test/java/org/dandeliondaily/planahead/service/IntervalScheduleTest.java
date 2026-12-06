package org.dandeliondaily.planahead.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.function.Predicate;

import org.junit.Assert;
import org.junit.Test;

/** Every-n-days templates: when the next occurrence is due. */
public class IntervalScheduleTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7); // a Monday
    private static final Predicate<LocalDate> WEEKDAYS = d -> d.getDayOfWeek() != DayOfWeek.SATURDAY
            && d.getDayOfWeek() != DayOfWeek.SUNDAY;

    @Test
    public void personalCountsCalendarDaysFromTheCloseDate() {
        Assert.assertEquals(LocalDate.of(2026, 12, 11),
                TemplateGenerationService.nextIntervalDate(TODAY, 4, false, d -> true, TODAY));
        // Backdated: taken Saturday, logged Monday: due Wednesday.
        Assert.assertEquals(LocalDate.of(2026, 12, 9),
                TemplateGenerationService.nextIntervalDate(LocalDate.of(2026, 12, 5), 4, false, d -> true, TODAY));
    }

    @Test
    public void personalIgnoresWorkAvailability() {
        Assert.assertEquals(LocalDate.of(2026, 12, 12), // a Saturday
                TemplateGenerationService.nextIntervalDate(LocalDate.of(2026, 12, 11), 1, false, WEEKDAYS, TODAY));
    }

    @Test
    public void workCountsWorkingDays() {
        // Closed Friday Dec 4, every 2 working days: Mon (1), Tue (2).
        Assert.assertEquals(LocalDate.of(2026, 12, 8),
                TemplateGenerationService.nextIntervalDate(LocalDate.of(2026, 12, 4), 2, true, WEEKDAYS, TODAY));
        // Wednesday Dec 9 off: closed Mon, every 3 working days: Tue, Thu, Fri.
        Predicate<LocalDate> wednesdayOff = WEEKDAYS.and(d -> !d.equals(LocalDate.of(2026, 12, 9)));
        Assert.assertEquals(LocalDate.of(2026, 12, 11),
                TemplateGenerationService.nextIntervalDate(TODAY, 3, true, wednesdayOff, TODAY));
    }

    @Test
    public void neverBeforeToday() {
        Assert.assertEquals(TODAY,
                TemplateGenerationService.nextIntervalDate(LocalDate.of(2026, 11, 1), 4, false, d -> true, TODAY));
        // Work, and today is off: the next working day.
        Predicate<LocalDate> mondayOff = WEEKDAYS.and(d -> !d.equals(TODAY));
        Assert.assertEquals(LocalDate.of(2026, 12, 8),
                TemplateGenerationService.nextIntervalDate(LocalDate.of(2026, 11, 1), 4, true, mondayOff, TODAY));
    }

    @Test
    public void theFirstOccurrenceStartsToday() {
        Assert.assertEquals(TODAY, TemplateGenerationService.nextIntervalDate(null, 4, false, d -> true, TODAY));
        LocalDate saturday = LocalDate.of(2026, 12, 12);
        Assert.assertEquals(LocalDate.of(2026, 12, 14),
                TemplateGenerationService.nextIntervalDate(null, 4, true, WEEKDAYS, saturday));
    }
}
