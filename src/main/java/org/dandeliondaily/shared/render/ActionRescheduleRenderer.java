package org.dandeliondaily.shared.render;

import java.io.PrintWriter;
import java.time.LocalDate;

import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.SoftwareVersion;

/**
 * The one Reschedule box, used by every page. One click on a quick choice (Tomorrow, a weekday,
 * +1 week, ...) or on a calendar day moves the action; there is no separate Apply step. Prints
 * the markup and loads {@code css/action-reschedule.css}, {@code js/date-choices.js} (the quick
 * choices, shared with Edit Action) and {@code js/action-reschedule.js}. A page then calls
 * {@code ActionReschedule.configure({endpoint, onRescheduled})} and
 * {@code ActionReschedule.open(actionNextId)}.
 */
public class ActionRescheduleRenderer {

        public void render(PrintWriter out, AppReq appReq) {
                renderMarkup(out, appReq.getWebUser().getLocalDateToday());
        }

        /** Everything but the database reads, so it can be tested directly. */
        void renderMarkup(PrintWriter out, LocalDate today) {
                String version = escapeHtml(SoftwareVersion.VERSION);
                out.println("<link rel=\"stylesheet\" type=\"text/css\" href=\"css/action-reschedule.css?v=" + version + "\" />");
                out.println("<div id=\"arOverlay\" class=\"ar-overlay\" hidden data-today=\"" + today + "\">");
                out.println("  <div class=\"ar-modal\" role=\"dialog\" aria-modal=\"true\" aria-labelledby=\"arTitle\">");
                out.println("    <div class=\"ar-head\">");
                out.println("      <div class=\"ar-head-text\"><h3 id=\"arTitle\" class=\"ar-title\">Reschedule</h3>"
                                + "<div id=\"arDescription\" class=\"ar-description\"></div>"
                                + "<div id=\"arCurrent\" class=\"ar-current\"></div></div>");
                out.println("      <button type=\"button\" id=\"arClose\" class=\"ar-close\" title=\"Close (Esc)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div class=\"ar-body\">");
                out.println("      <div id=\"arError\" class=\"ar-error\" role=\"alert\" hidden></div>");
                out.println("      <div id=\"arChips\" class=\"ar-chips\"></div>");
                out.println("      <div class=\"ar-cal-nav\">");
                out.println("        <button type=\"button\" id=\"arPrev\" class=\"ar-nav\" title=\"Earlier weeks\">&lsaquo;</button>");
                out.println("        <span id=\"arRange\" class=\"ar-range\"></span>");
                out.println("        <button type=\"button\" id=\"arNext\" class=\"ar-nav\" title=\"Later weeks\">&rsaquo;</button>");
                out.println("      </div>");
                out.println("      <div id=\"arCalendar\" class=\"ar-calendar\"></div>");
                out.println("      <div class=\"ar-other\">");
                out.println("        <label for=\"arDate\">Another date</label>");
                out.println("        <input type=\"date\" id=\"arDate\" min=\"" + today + "\" />");
                out.println("        <button type=\"button\" id=\"arMove\" class=\"ar-move\">Move</button>");
                out.println("      </div>");
                out.println("      <div class=\"ar-keys\">One click on a date moves the action &middot; Esc closes</div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");
                out.println("<script src=\"js/date-choices.js?v=" + version + "\"></script>");
                out.println("<script src=\"js/action-reschedule.js?v=" + version + "\"></script>");
        }

        private String escapeHtml(String value) {
                if (value == null) {
                        return "";
                }
                return value.replace("&", "&amp;")
                                .replace("<", "&lt;")
                                .replace(">", "&gt;")
                                .replace("\"", "&quot;")
                                .replace("'", "&#39;");
        }
}
