package org.dandeliondaily.shared.render;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDate;

import org.junit.Assert;
import org.junit.Test;

public class ActionRescheduleRendererTest {

    private String render() {
        StringWriter sw = new StringWriter();
        PrintWriter out = new PrintWriter(sw);
        new ActionRescheduleRenderer().renderMarkup(out, LocalDate.of(2026, 12, 3));
        out.flush();
        return sw.toString();
    }

    @Test
    public void render_opensStraightToChoicesAndCalendarWithNoApplyStep() {
        String html = render();
        Assert.assertTrue(html.contains("id=\"arChips\""));
        Assert.assertTrue(html.contains("id=\"arCalendar\""));
        Assert.assertFalse("one click moves the action", html.contains(">Apply<"));
        Assert.assertTrue(html.contains("data-today=\"2026-12-03\""));
        Assert.assertTrue(html.contains("<input type=\"date\" id=\"arDate\" min=\"2026-12-03\" />"));
    }

    @Test
    public void render_loadsTheSharedQuickChoicesBeforeItsScript() {
        String html = render();
        Assert.assertTrue(html.contains("href=\"css/action-reschedule.css?v="));
        int choices = html.indexOf("<script src=\"js/date-choices.js?v=");
        int script = html.indexOf("<script src=\"js/action-reschedule.js?v=");
        Assert.assertTrue(choices >= 0 && script > choices);
    }
}
