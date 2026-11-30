package org.dandeliondaily.dashboard.render;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Query;
import org.hibernate.Session;
import org.dandeliondaily.dashboard.model.DashboardNowColumnModel;
import org.dandeliondaily.dashboard.model.DashboardNextColumnModel;
import org.dandeliondaily.dashboard.model.ProjectDashboardChatMessage;
import org.dandeliondaily.dashboard.model.ProjectDashboardChatState;
import org.dandeliondaily.dashboard.model.ProjectLanguageReviewChatState;
import org.dandeliondaily.dashboard.model.ProjectNextActionsChatState;
import org.dandeliondaily.dashboard.model.ProjectDashboardSuggestedAction;
import org.dandeliondaily.dashboard.model.ProjectDashboardSuggestedIssue;
import org.dandeliondaily.dashboard.model.ProjectDashboardSuggestedNarrative;
import org.dandeliondaily.dashboard.model.DashboardTodayColumnModel;
import org.dandeliondaily.dashboard.model.TimeGaugeModel;
import org.dandeliondaily.dashboard.model.TimeGaugeState;
import org.dandeliondaily.dashboard.model.TimeGaugeVariant;
import org.dandeliondaily.shared.render.ActionEditorRenderer;
import org.dandeliondaily.shared.render.QuickCaptureRenderer;
import org.dandeliondaily.shared.render.ActionRecoveryRenderer;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.model.BillCode;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectContactAssigned;
import org.openimmunizationsoftware.pt.model.ProjectContactAssignedId;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.ProjectStatus;
import org.openimmunizationsoftware.pt.model.ProjectTag;
import org.openimmunizationsoftware.pt.model.ReviewInterval;
import org.openimmunizationsoftware.pt.model.WebUser;

public class DashboardPageRenderer {

        public enum DashboardLayoutMode {
                DEFAULT,
                PROJECT_EXPANDED
        }

        // Temporary layout aid: keep true while iterating dashboard structure.
        // Set to false to disable all developer panel labels in one place.
        private static final boolean DEV_LABELS_ENABLED = false;
        private static final int TODAY_GAUGE_WARNING_PERCENT = 85;
        private static final String TODAY_SECTION_PARAM = "todaySection";
        private static final String TODAY_SECTION_ALL = "all";
        private static final String TODAY_SECTION_SESSION_KEY = "DASHBOARD_TODAY_SECTION_FILTER";
        private static final String PROJECT_SECTION_PARAM = "projectSection";
        private static final String PROJECT_SECTION_SESSION_KEY = "PROJECT_SECTION_FILTER";
        private static final String RIGHT_PANEL_MODE_PARAM = "agentMode";
        private static final String RIGHT_PANEL_MODE_SESSION_KEY = "PROJECT_RIGHT_PANEL_MODE";
        private static final String RIGHT_PANEL_MODE_LANGUAGE_REVIEW = "languageReview";
        private static final String RIGHT_PANEL_MODE_NEXT_ACTIONS = "nextActions";
        private static final String RIGHT_PANEL_MODE_OTHER = "other";

        private final TimeGaugeRenderer timeGaugeRenderer = new TimeGaugeRenderer();
        private final ActionEditorRenderer actionEditorRenderer = new ActionEditorRenderer();
        private final QuickCaptureRenderer quickCaptureRenderer = new QuickCaptureRenderer();
        private int editorOpenActionNextId = 0;
        private final ActionRecoveryRenderer actionRecoveryRenderer = new ActionRecoveryRenderer();
        private String dashboardPath = "DandelionDashboardServlet";
        private DashboardLayoutMode layoutMode = DashboardLayoutMode.DEFAULT;

        public void render(AppReq appReq, DashboardNowColumnModel nowColumnModel,
                        DashboardTodayColumnModel todayColumnModel,
                        DashboardNextColumnModel nextColumnModel,
                        TimeGaugeModel nowGaugeModel,
                        TimeGaugeModel todayGaugeModel) {
                render(appReq, nowColumnModel, todayColumnModel, nextColumnModel, nowGaugeModel, todayGaugeModel,
                                DashboardLayoutMode.DEFAULT, "DandelionDashboardServlet", null, null, null, "");
        }

        public void render(AppReq appReq, DashboardNowColumnModel nowColumnModel,
                        DashboardTodayColumnModel todayColumnModel,
                        DashboardNextColumnModel nextColumnModel,
                        TimeGaugeModel nowGaugeModel,
                        TimeGaugeModel todayGaugeModel,
                        DashboardLayoutMode layoutMode,
                        String dashboardPath,
                        ProjectDashboardChatState chatState,
                        ProjectLanguageReviewChatState languageReviewChatState,
                        ProjectNextActionsChatState nextActionsChatState,
                        String chatWarningMessage) {
                PrintWriter out = appReq.getOut();
                this.editorOpenActionNextId = todayColumnModel == null ? 0
                                : todayColumnModel.getQuickCapture().getEditActionNextId();
                this.layoutMode = layoutMode == null ? DashboardLayoutMode.DEFAULT : layoutMode;
                this.dashboardPath = (dashboardPath == null || dashboardPath.trim().length() == 0)
                                ? "DandelionDashboardServlet"
                                : dashboardPath.trim();
                String rightPanelMode = this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED
                                ? resolveRightPanelMode(appReq)
                                : RIGHT_PANEL_MODE_LANGUAGE_REVIEW;
                String rootClass = "dd-dashboard-page" + (DEV_LABELS_ENABLED ? " dd-dashboard-dev-labels-enabled" : "");

                printStyles(out);

                out.println("<div class=\"" + rootClass + "\">");
                out.println("  <div class=\"dd-intro-bar\">");
                out.println("    <div class=\"dd-dashboard-intro\">");
                if (this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED) {
                        out.println("      <h1>Project Dashboard</h1>");
                        out.println("      <div class=\"dd-back-nav-wrap\">");
                        out.println("        <a class=\"dd-back-nav\" href=\"DandelionDashboardServlet\">&#9664; Dandelion Dashboard</a>");
                        out.println("      </div>");
                } else {
                        String overClass = todayColumnModel.getTotals().isOverCommitted() ? " dd-over-under-over" : "";
                        out.println("      <h1>Dandelion Dashboard</h1>");
                        out.println("      <p class=\"dd-over-under" + overClass + "\">"
                                        + escapeHtml(todayColumnModel.getTotals().getGuidanceMessage()) + "</p>");
                }
                out.println("    </div>");
                printDashboardQuickCapture(out, todayColumnModel);
                out.println("  </div>");

                out.println("  <div class=\"dd-dashboard-shell\">");
                out.println("    <div class=\"dd-dashboard-header\">");
                out.println("      <div class=\"dd-header-cell dd-header-now dd-panel dd-panel-open\">");
                printDevLabel(out, "NOW HEADER");
                out.println("        <div class=\"dd-header-main\">");
                out.println("          <div class=\"dd-header-text\">");
                out.println("            <div class=\"dd-header-label\">"
                                + escapeHtml(buildNowHeaderLine(nowColumnModel))
                                + "</div>");
                out.println("            <div class=\"dd-header-subtitle\">"
                                + escapeHtml(buildNowHeaderProject(nowColumnModel))
                                + "</div>");
                out.println("          </div>");
                if (shouldRenderNowHeaderGauge(nowColumnModel)) {
                        out.println("          <div class=\"dd-header-gauge-wrap\">");
                        out.println("            <div id=\"ddNowHeaderGauge\">");
                        timeGaugeRenderer.render(out, nowGaugeModel);
                        out.println("            </div>");
                        out.println("          </div>");
                }
                out.println("        </div>");
                out.println("      </div>");
                out.println("      <div class=\"dd-header-cell dd-header-today dd-panel dd-panel-open\">");
                printDevLabel(out, "TODAY HEADER");
                out.println("        <div class=\"dd-header-main\">");
                out.println("          <div class=\"dd-header-text\">");
                out.println(
                                "            <div class=\"dd-header-label\">"
                                                + escapeHtml(buildCenterHeaderLabel(appReq, nowColumnModel))
                                                + "</div>");
                out.println("            <div class=\"dd-header-subtitle\" id=\"ddTodayHeaderCurrentTime\">"
                                + escapeHtml(buildCenterHeaderSubtitle(appReq, nowColumnModel)) + "</div>");
                out.println("          </div>");
                out.println("          <div class=\"dd-header-gauge-wrap\">");
                out.println("            <div id=\"ddTodayHeaderGauge\">");
                timeGaugeRenderer.render(out, todayGaugeModel);
                out.println("            </div>");
                out.println("          </div>");
                out.println("        </div>");
                out.println("      </div>");
                out.println("      <div class=\"dd-header-cell dd-header-next dd-panel dd-panel-open\">");
                printDevLabel(out, "NEXT HEADER");
                out.println("        <div class=\"dd-header-main\">");
                if (this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED) {
                        printProjectExpandedRightHeader(out, rightPanelMode);
                } else {
                        String nextHeaderLabel = nextColumnModel.getSelectedDay().getDayKey().length() > 0
                                        ? nextColumnModel.getSelectedDay().getFullDateLabel()
                                        : "Next";
                        out.println("          <div class=\"dd-header-text\">");
                        out.println("            <div class=\"dd-header-label\">"
                                        + escapeHtml(nextHeaderLabel) + "</div>");
                        String nextHeaderSubtitle = nextColumnModel.getSelectedDay().getDayKey().length() > 0
                                        ? nextColumnModel.getSelectedDay().getPlannedDisplay() + " planned"
                                        : "No planned day selected";
                        out.println("            <div class=\"dd-header-subtitle\">" + escapeHtml(nextHeaderSubtitle)
                                        + "</div>");
                        out.println("          </div>");
                        out.println("          <div class=\"dd-header-gauge-wrap\">");
                        out.println("            <div id=\"ddNextHeaderGauge\">");
                        timeGaugeRenderer.render(out, nextColumnModel.getSelectedDay().getHeaderGauge());
                        out.println("            </div>");
                        out.println("          </div>");
                }
                out.println("        </div>");
                out.println("      </div>");
                out.println("    </div>");

                out.println("    <div class=\"dd-dashboard-columns\">");
                out.println("      <div class=\"dd-dashboard-column dd-dashboard-column-now\">");
                out.println("        <!-- Real data wiring starts here for the dashboard now column. -->");
                if (this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED) {
                        printNowCurrentActionColumn(out, nowColumnModel);
                } else {
                        printNowColumn(out, nowColumnModel, appReq);
                }
                out.println("      </div>");
                out.println("      <div class=\"dd-dashboard-column dd-dashboard-column-today\">");
                out.println("        <!-- Real data wiring starts here for the dashboard today column. -->");
                if (this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED) {
                        printProjectExpandedCenterColumn(out, nowColumnModel, appReq);
                } else {
                        printTodayColumn(out, todayColumnModel, appReq);
                }
                out.println("      </div>");
                out.println("      <div class=\"dd-dashboard-column dd-dashboard-column-next\">");
                out.println("        <!-- Real data wiring starts here for the dashboard next column. -->");
                if (this.layoutMode == DashboardLayoutMode.PROJECT_EXPANDED) {
                        printProjectExpandedRightColumn(out, appReq, chatState, languageReviewChatState,
                                        nextActionsChatState, chatWarningMessage, rightPanelMode);
                } else {
                        printNextColumn(out, nextColumnModel);
                }
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                actionRecoveryRenderer.render(appReq);
                printHeaderGaugeAutoRefreshScript(out, nowColumnModel);
                out.println("</div>");
        }

        private void printHeaderGaugeAutoRefreshScript(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                out.println("<script>");
                out.println("  (function() {");
                out.println("    var ddShouldRefreshNowGauge = "
                                + (shouldRenderNowHeaderGauge(nowColumnModel) ? "true" : "false") + ";");
                out.println("    function ddRefreshHeaderGauges() {");
                out.println("      if (!ddShouldRefreshNowGauge) {");
                out.println("        return;");
                out.println("      }");
                out.println("      var body = 'action=refreshHeaderGauges';");
                out.println("      fetch('" + dashboardPath + "', {");
                out.println("        method: 'POST',");
                out.println("        headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("        body: body");
                out.println("      })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        if (!data || !data.success) {");
                out.println("          return;");
                out.println("        }");
                out.println("        var nowContainer = document.getElementById('ddNowHeaderGauge');");
                out.println("        if (nowContainer && data.nowGaugeHtml) {");
                out.println("          nowContainer.innerHTML = data.nowGaugeHtml;");
                out.println("        }");
                out.println("        var todayContainer = document.getElementById('ddTodayHeaderGauge');");
                out.println("        if (todayContainer && data.todayGaugeHtml) {");
                out.println("          todayContainer.innerHTML = data.todayGaugeHtml;");
                out.println("        }");
                out.println("        var todayTime = document.getElementById('ddTodayHeaderCurrentTime');");
                out.println("        if (todayTime && data.todayCurrentTime && '"
                                + this.layoutMode.name() + "' !== 'PROJECT_EXPANDED') {");
                out.println("          todayTime.textContent = data.todayCurrentTime;");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(function(err) {");
                out.println("        console.log('Header gauge refresh failed:', err);");
                out.println("      });");
                out.println("    }");
                out.println("    // Keep gauges and active billing minutes current without full page refresh.");
                out.println("    if (ddShouldRefreshNowGauge) {");
                out.println("      window.setInterval(ddRefreshHeaderGauges, 60000);");
                out.println("    }");
                out.println("  })();");
                out.println("</script>");
        }

        private void printStyles(PrintWriter out) {
                out.println("<style>");
                out.println("  .dd-dashboard-page {");
                out.println("    padding: 12px 18px 24px 18px;");
                out.println("    background: linear-gradient(180deg, #f4f0e8 0%, #efe7db 40%, #f8f6f1 100%);");
                out.println("    min-height: calc(100vh - 70px);");
                out.println("    box-sizing: border-box;");
                out.println("  }");
                out.println("  .dd-dashboard-intro {");
                out.println("    margin-bottom: 0;");
                out.println("  }");
                out.println("  .dd-intro-bar {");
                out.println("    display: flex;");
                out.println("    align-items: flex-start;");
                out.println("    justify-content: space-between;");
                out.println("    gap: 18px;");
                out.println("    flex-wrap: wrap;");
                out.println("    margin-bottom: 12px;");
                out.println("  }");
                out.println("  .dd-quick-capture-box {");
                out.println("    margin-left: auto;");
                out.println("    min-width: 360px;");
                out.println("    max-width: 520px;");
                out.println("    flex: 1 1 420px;");
                out.println("  }");
                out.println("  @media (max-width: 900px) { .dd-quick-capture-box { min-width: 0; max-width: none; width: 100%; } }");
                out.println("  .dd-dashboard-intro h1 {");
                out.println("    margin: 0 0 6px 0;");
                out.println("    font-size: 28px;");
                out.println("    color: #2d3a2d;");
                out.println("  }");
                out.println("  .dd-dashboard-intro p {");
                out.println("    margin: 4px 0;");
                out.println("  }");
                out.println("  .dd-back-nav-wrap {");
                out.println("    margin-top: 2px;");
                out.println("  }");
                out.println("  .dd-back-nav {");
                out.println("    display: inline-block;");
                out.println("    color: #2d3a2d;");
                out.println("    text-decoration: none;");
                out.println("    font-size: 13px;");
                out.println("    border: 1px solid #b8c8b4;");
                out.println("    background: #f2f7ef;");
                out.println("    padding: 4px 9px;");
                out.println("    border-radius: 3px;");
                out.println("  }");
                out.println("  .dd-back-nav:hover {");
                out.println("    background: #e3efdf;");
                out.println("  }");
                out.println("  .dd-dashboard-shell {");
                out.println("    border: 1px solid #cbbda7;");
                out.println("    background: rgba(255, 252, 247, 0.92);");
                out.println("    box-shadow: 0 10px 30px rgba(94, 77, 58, 0.12);");
                out.println("  }");
                // Developer labels are temporary and intentionally easy to disable.
                out.println("  .dd-panel {");
                out.println("    position: relative;");
                out.println("  }");
                out.println("  .dd-dashboard-dev-label {");
                out.println("    position: absolute;");
                out.println("    top: 4px;");
                out.println("    right: 6px;");
                out.println("    font-size: 9px;");
                out.println("    line-height: 1;");
                out.println("    font-weight: normal;");
                out.println("    letter-spacing: 0.08em;");
                out.println("    text-transform: uppercase;");
                out.println("    color: rgba(80, 80, 80, 0.52);");
                out.println("    pointer-events: none;");
                out.println("    z-index: 2;");
                out.println("  }");
                out.println("  .dd-panel-open {");
                out.println("    border: none;");
                out.println("    background: transparent;");
                out.println("    box-shadow: none;");
                out.println("  }");
                out.println("  .dd-panel-boxed {");
                out.println("    border: 1px solid #cfbea6;");
                out.println("    background: #fffdf8;");
                out.println("    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.8);");
                out.println("  }");
                out.println("  .dd-agent-toggle {");
                out.println("    display: flex;");
                out.println("    gap: 6px;");
                out.println("    margin-top: 4px;");
                out.println("  }");
                out.println("  .dd-agent-toggle-btn {");
                out.println("    padding: 3px 10px;");
                out.println("    border-radius: 999px;");
                out.println("    border: 1px solid rgba(255, 253, 248, 0.55);");
                out.println("    font-size: 12px;");
                out.println("    text-decoration: none;");
                out.println("    color: inherit;");
                out.println("    opacity: 0.75;");
                out.println("  }");
                out.println("  .dd-agent-toggle-btn:hover {");
                out.println("    opacity: 1;");
                out.println("  }");
                out.println("  .dd-agent-toggle-btn-active {");
                out.println("    background: rgba(255, 253, 248, 0.28);");
                out.println("    opacity: 1;");
                out.println("    font-weight: bold;");
                out.println("  }");
                out.println("  .dd-chat-pending {");
                out.println("    opacity: 0.75;");
                out.println("  }");
                out.println("  .dd-chat-spinner {");
                out.println("    display: inline-block;");
                out.println("    width: 10px;");
                out.println("    height: 10px;");
                out.println("    border: 2px solid rgba(80, 80, 80, 0.3);");
                out.println("    border-top-color: rgba(80, 80, 80, 0.9);");
                out.println("    border-radius: 50%;");
                out.println("    animation: dd-spin 0.8s linear infinite;");
                out.println("    margin-right: 4px;");
                out.println("  }");
                out.println("  @keyframes dd-spin {");
                out.println("    to { transform: rotate(360deg); }");
                out.println("  }");
                out.println("  .dd-dashboard-header {");
                out.println("    position: sticky;");
                out.println("    top: 0;");
                out.println("    z-index: 20;");
                out.println("    display: grid;");
                out.println("    grid-template-columns: 25% 45% 30%;");
                out.println("    background: linear-gradient(90deg, #3c5341 0%, #5b735c 45%, #7a8f70 100%);");
                out.println("    color: #fffdf8;");
                out.println("    border-bottom: 1px solid #b49f82;");
                out.println("  }");
                out.println("  .dd-header-cell {");
                out.println("    padding: 16px 18px;");
                out.println("    font-size: 20px;");
                out.println("    font-weight: bold;");
                out.println("    letter-spacing: 0.04em;");
                out.println("    text-transform: uppercase;");
                out.println("    display: block;");
                out.println("  }");
                out.println("  .dd-header-main {");
                out.println("    display: flex;");
                out.println("    align-items: flex-start;");
                out.println("    gap: 12px;");
                out.println("  }");
                out.println("  .dd-header-text {");
                out.println("    display: flex;");
                out.println("    flex-direction: column;");
                out.println("    gap: 4px;");
                out.println("    min-width: 0;");
                out.println("    flex: 1;");
                out.println("  }");
                out.println("  .dd-header-label {");
                out.println("    line-height: 1;");
                out.println("  }");
                out.println("  .dd-header-now .dd-header-label {");
                out.println("    text-transform: none;");
                out.println("    letter-spacing: normal;");
                out.println("    font-size: 16px;");
                out.println("  }");
                out.println("  .dd-header-today .dd-header-label {");
                out.println("    text-transform: none;");
                out.println("    letter-spacing: normal;");
                out.println("    font-size: 16px;");
                out.println("  }");
                out.println("  .dd-header-next .dd-header-label {");
                out.println("    text-transform: none;");
                out.println("    letter-spacing: normal;");
                out.println("    font-size: 16px;");
                out.println("  }");
                out.println("  .dd-header-subtitle {");
                out.println("    font-size: 12px;");
                out.println("    font-weight: normal;");
                out.println("    text-transform: none;");
                out.println("    letter-spacing: normal;");
                out.println("    opacity: 0.9;");
                out.println("  }");
                out.println("  .dd-header-gauge-wrap {");
                out.println("    width: 210px;");
                out.println("    flex: 0 0 210px;");
                out.println("  }");
                out.println("  .dd-header-today .dd-header-gauge-wrap {");
                out.println("    flex: 0 0 280px;");
                out.println("    width: 280px;");
                out.println("    min-width: 280px;");
                out.println("    overflow: hidden;");
                out.println("  }");
                out.println("  .dd-dashboard-columns {");
                out.println("    display: grid;");
                out.println("    grid-template-columns: 25% 45% 30%;");
                out.println("    align-items: start;");
                out.println("  }");
                out.println("  .dd-dashboard-column {");
                out.println("    min-height: 700px;");
                out.println("    padding: 16px;");
                out.println("    border-right: 1px solid #ddd0bd;");
                out.println("    box-sizing: border-box;");
                out.println("  }");
                out.println("  .dd-dashboard-column-next {");
                out.println("    border-right: none;");
                out.println("  }");
                out.println("  .dd-now-action-wrap {");
                out.println("    margin-bottom: 16px;");
                out.println("    padding: 0;");
                out.println("  }");
                // Top-level section boxes are intentionally reduced to lower visual noise while
                // layout structure is refined.
                out.println("  .dd-section {");
                out.println("    margin-bottom: 16px;");
                out.println("    padding: 4px 0 0 0;");
                out.println("  }");
                out.println("  .dd-section h2 {");
                out.println("    margin: 0 0 10px 0;");
                out.println("    font-size: 18px;");
                out.println("    color: #334235;");
                out.println("  }");
                out.println("  .dd-section p {");
                out.println("    margin: 0 0 10px 0;");
                out.println("    line-height: 1.4;");
                out.println("  }");
                out.println("  .dd-section ul {");
                out.println("    margin: 0;");
                out.println("    padding-left: 18px;");
                out.println("  }");
                out.println("  .dd-section li {");
                out.println("    margin-bottom: 8px;");
                out.println("  }");
                out.println("  .dd-emphasis {");
                out.println("    display: block;");
                out.println("    font-size: 22px;");
                out.println("    color: #3d4f41;");
                out.println("    margin-bottom: 6px;");
                out.println("  }");
                out.println("  .dd-capture-box {");
                out.println("    min-height: 90px;");
                out.println("    padding: 12px;");
                out.println("    border: 1px dashed #b89a72;");
                out.println("    background: #fcf7ee;");
                out.println("    color: #6a5a42;");
                out.println("  }");
                out.println("  .dd-planning-table {");
                out.println("    width: 100%;");
                out.println("    border-collapse: collapse;");
                out.println("    margin-top: 8px;");
                out.println("  }");
                out.println("  .dd-planning-table th,");
                out.println("  .dd-planning-table td {");
                out.println("    border: 1px solid #d9ccb8;");
                out.println("    padding: 8px;");
                out.println("    text-align: left;");
                out.println("  }");
                out.println("  .dd-planning-table th {");
                out.println("    background: #f2eadf;");
                out.println("  }");
                out.println("  .dd-status-chip {");
                out.println("    display: inline-block;");
                out.println("    padding: 2px 8px;");
                out.println("    border-radius: 12px;");
                out.println("    background: #dde9d8;");
                out.println("    color: #29402c;");
                out.println("    font-size: 12px;");
                out.println("    font-weight: bold;");
                out.println("  }");
                out.println("  .dd-meta-row {");
                out.println("    display: flex;");
                out.println("    flex-wrap: wrap;");
                out.println("    gap: 8px;");
                out.println("    margin-bottom: 10px;");
                out.println("  }");
                out.println("  .dd-meta-pill {");
                out.println("    display: inline-block;");
                out.println("    padding: 4px 8px;");
                out.println("    border: 1px solid #d6c7b1;");
                out.println("    background: #f6efe4;");
                out.println("    color: #5d4b34;");
                out.println("    font-size: 12px;");
                out.println("  }");
                out.println("  .dd-subtle {");
                out.println("    color: #6b6256;");
                out.println("  }");
                out.println("  .dd-backlog-list {");
                out.println("    list-style: none;");
                out.println("    padding-left: 0;");
                out.println("    margin: 0;");
                out.println("  }");
                out.println("  .dd-backlog-item {");
                out.println("    margin-bottom: 10px;");
                out.println("    padding: 10px;");
                out.println("    border: 1px solid #e0d4c3;");
                out.println("    background: #fcfaf6;");
                out.println("  }");
                out.println("  .dd-backlog-item-current {");
                out.println("    border-color: #9ab288;");
                out.println("    background: #f5faef;");
                out.println("  }");
                out.println("  .dd-backlog-item p {");
                out.println("    margin: 0 0 6px 0;");
                out.println("  }");
                out.println("  .dd-backlog-section-title {");
                out.println("    margin: 14px 0 4px 0;");
                out.println("    font-size: 12px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.04em;");
                out.println("    color: #4e5d50;");
                out.println("  }");
                out.println("  .dd-backlog-table {");
                out.println("    margin-bottom: 8px;");
                out.println("  }");
                out.println("  .dd-backlog-empty {");
                out.println("    margin: 2px 0 10px 0;");
                out.println("    font-size: 12px;");
                out.println("  }");
                out.println("  .dd-backlog-col-date {");
                out.println("    width: 90px;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-backlog-col-desc {");
                out.println("  }");
                out.println("  .dd-backlog-col-action {");
                out.println("    width: 28px;");
                out.println("    text-align: center;");
                out.println("  }");
                out.println("  .dd-backlog-row-current td {");
                out.println("    background: #f0f6eb;");
                out.println("  }");
                out.println("  tr.dd-row-clickable:hover td {");
                out.println("    background-color: #eee8da;");
                out.println("    cursor: pointer;");
                out.println("  }");
                out.println("  tr.dd-row-clickable.dd-backlog-row-current:hover td {");
                out.println("    background-color: #ddebd0;");
                out.println("  }");
                out.println("  .dd-capture-input-container {");
                out.println("    position: relative;");
                out.println("    flex: 1;");
                out.println("  }");
                out.println("  .dd-capture-suggestions {");
                out.println("    position: absolute;");
                out.println("    left: 0;");
                out.println("    right: 0;");
                out.println("    top: calc(100% + 2px);");
                out.println("    z-index: 40;");
                out.println("    display: none;");
                out.println("    background: #fffdf8;");
                out.println("    border: 1px solid #d9ccb8;");
                out.println("    box-shadow: 0 4px 10px rgba(0, 0, 0, 0.08);");
                out.println("    max-height: 220px;");
                out.println("    overflow-y: auto;");
                out.println("  }");
                out.println("  .dd-capture-suggestions div {");
                out.println("    padding: 6px 8px;");
                out.println("    cursor: pointer;");
                out.println("  }");
                out.println("  .dd-capture-suggestions div:hover {");
                out.println("    background: #efe7db;");
                out.println("  }");
                out.println("  .dd-group-title {");
                out.println("    margin: 0 0 8px 0;");
                out.println("    font-size: 14px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.03em;");
                out.println("    color: #56664d;");
                out.println("  }");
                out.println("  .dd-action-list {");
                out.println("    list-style: none;");
                out.println("    margin: 0;");
                out.println("    padding-left: 0;");
                out.println("  }");
                out.println("  .dd-action-item {");
                out.println("    border: 1px solid #e2d7c8;");
                out.println("    background: #fffdf9;");
                out.println("    padding: 8px;");
                out.println("    margin-bottom: 8px;");
                out.println("  }");
                out.println("  .dd-action-project {");
                out.println("    font-weight: bold;");
                out.println("    margin-bottom: 3px;");
                out.println("  }");
                out.println("  .dd-action-desc {");
                out.println("    margin-bottom: 6px;");
                out.println("  }");
                out.println("  .dd-totals-grid {");
                out.println("    display: grid;");
                out.println("    grid-template-columns: repeat(2, minmax(120px, 1fr));");
                out.println("    gap: 6px;");
                out.println("    margin-bottom: 8px;");
                out.println("  }");
                out.println("  .dd-totals-cell {");
                out.println("    border: 1px solid #ddceb7;");
                out.println("    background: #f8f2e8;");
                out.println("    padding: 6px 8px;");
                out.println("  }");
                out.println("  .dd-backlog-col-who {");
                out.println("    width: 90px;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-today-chips {");
                out.println("    display: grid;");
                out.println("    grid-template-columns: repeat(3, minmax(0, 1fr));");
                out.println("    gap: 6px;");
                out.println("    margin: 4px 0 14px 0;");
                out.println("  }");
                out.println("  .dd-today-chip {");
                out.println("    display: flex;");
                out.println("    justify-content: space-between;");
                out.println("    align-items: center;");
                out.println("    gap: 8px;");
                out.println("    border: 1px solid #d7ccb9;");
                out.println("    background: #faf6ef;");
                out.println("    color: #3d4f41;");
                out.println("    text-decoration: none;");
                out.println("    font-size: 12px;");
                out.println("    padding: 6px 8px;");
                out.println("    border-radius: 4px;");
                out.println("  }");
                out.println("  .dd-today-chip:hover {");
                out.println("    background: #f0e8dd;");
                out.println("  }");
                out.println("  .dd-today-chip-empty {");
                out.println("    color: #8e897f;");
                out.println("    background: #f5f2ed;");
                out.println("    border-color: #e0d8cc;");
                out.println("  }");
                out.println("  .dd-today-chip-alert {");
                out.println("    color: #fff8f5;");
                out.println("    background: #b5483f;");
                out.println("    border-color: #8f2f2f;");
                out.println("  }");
                out.println("  .dd-today-chip-alert:hover {");
                out.println("    background: #9f3d35;");
                out.println("  }");
                out.println("  .dd-today-chip-positive {");
                out.println("    color: #f8fff8;");
                out.println("    background: #3f8650;");
                out.println("    border-color: #2e6640;");
                out.println("  }");
                out.println("  .dd-today-chip-positive:hover {");
                out.println("    background: #327043;");
                out.println("  }");
                out.println("  .dd-today-chip-count {");
                out.println("    font-weight: bold;");
                out.println("    font-size: 11px;");
                out.println("    min-width: 18px;");
                out.println("    text-align: right;");
                out.println("  }");
                out.println("  .dd-health-meta { margin-bottom: 10px; }");
                out.println("  .dd-health-meta-row { margin: 2px 0; }");
                out.println("  .dd-health-success-list { margin: 4px 0 8px 18px; padding: 0; }");
                out.println("  .dd-health-success-list li { margin: 2px 0; }");
                out.println("  .dd-health-issue-critical { color: #8f2f2f; font-weight: bold; }");
                out.println("  .dd-health-issue-warning { color: #925d1a; font-weight: bold; }");
                out.println("  .dd-health-issue-info { color: #47624a; }");
                out.println("  .dd-narrative-col-text { white-space: pre-wrap; }");
                out.println("  .dd-today-show-all-wrap {");
                out.println("    margin: 8px 0 2px 0;");
                out.println("  }");
                out.println("  .dd-today-show-all-link {");
                out.println("    color: #2d4a2f;");
                out.println("    text-decoration: none;");
                out.println("    font-size: 12px;");
                out.println("    font-weight: bold;");
                out.println("  }");
                out.println("  .dd-today-show-all-link:hover {");
                out.println("    text-decoration: underline;");
                out.println("  }");
                out.println("  .dd-workday-review-note {");
                out.println("    margin: 0 0 8px 0;");
                out.println("    font-size: 12px;");
                out.println("    color: #3e5d40;");
                out.println("    font-weight: bold;");
                out.println("  }");
                out.println("  .dd-workday-review-table {");
                out.println("    width: 100%;");
                out.println("    border-collapse: collapse;");
                out.println("    table-layout: fixed;");
                out.println("  }");
                out.println("  .dd-workday-review-table th {");
                out.println("    text-align: left;");
                out.println("    font-size: 11px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.03em;");
                out.println("    color: #6f6659;");
                out.println("    padding: 4px 6px;");
                out.println("    border-bottom: 1px solid #d8cdbb;");
                out.println("  }");
                out.println("  .dd-workday-review-table td {");
                out.println("    padding: 6px;");
                out.println("    border-bottom: 1px solid #ebe2d4;");
                out.println("    vertical-align: top;");
                out.println("    font-size: 12px;");
                out.println("  }");
                out.println("  .dd-workday-review-col-project { width: 42%; }");
                out.println("  .dd-workday-review-col-completed { width: 16%; text-align: right; }");
                out.println("  .dd-workday-review-col-time { width: 22%; text-align: right; }");
                out.println("  .dd-workday-review-col-review { width: 20%; text-align: center; }");
                out.println("  td.dd-workday-review-col-review { cursor: pointer; }");
                out.println("  .dd-workday-review-trigger {");
                out.println("    background: none;");
                out.println("    border: 1px solid #d6c8b3;");
                out.println("    border-radius: 4px;");
                out.println("    padding: 3px 8px;");
                out.println("    cursor: pointer;");
                out.println("    font-size: 13px;");
                out.println("    color: #2f3a2f;");
                out.println("    background: #f8f3ea;");
                out.println("  }");
                out.println("  .dd-workday-review-trigger:hover {");
                out.println("    background: #eee6da;");
                out.println("  }");
                out.println("  .dd-workday-review-trigger-reviewed {");
                out.println("    color: #2f6b36;");
                out.println("    border-color: #8ab08f;");
                out.println("    background: #edf7ee;");
                out.println("  }");
                out.println("  .dd-workday-review-modal { max-width: 760px; max-height: 88vh; overflow-y: auto; }");
                out.println("  .dd-workday-review-modal-body { padding: 10px 14px 14px 14px; }");
                out.println("  .dd-workday-review-field { margin-bottom: 12px; }");
                out.println("  .dd-workday-review-field label {");
                out.println("    display: block;");
                out.println("    margin-bottom: 4px;");
                out.println("    font-weight: bold;");
                out.println("    color: #2d3a2d;");
                out.println("    font-size: 13px;");
                out.println("  }");
                out.println("  .dd-workday-review-field p {");
                out.println("    margin: 0 0 4px 0;");
                out.println("    color: #5d5448;");
                out.println("    font-size: 12px;");
                out.println("  }");
                out.println("  .dd-workday-review-field textarea {");
                out.println("    width: 100%;");
                out.println("    box-sizing: border-box;");
                out.println("    border: 1px solid #cfbea6;");
                out.println("    border-radius: 3px;");
                out.println("    padding: 6px 8px;");
                out.println("    font-family: inherit;");
                out.println("    font-size: 13px;");
                out.println("  }");
                out.println("  #ddWorkdayReviewCompletedActionsList {");
                out.println("    list-style-type: disc;");
                out.println("    margin: 0 0 0 20px;");
                out.println("    padding: 0;");
                out.println("    color: #4f4a42;");
                out.println("    font-size: 13px;");
                out.println("  }");
                out.println("  #ddWorkdayReviewCompletedActionsList li {");
                out.println("    margin-bottom: 4px;");
                out.println("  }");
                out.println("  .dd-workday-review-actions {");
                out.println("    display: flex;");
                out.println("    gap: 8px;");
                out.println("    margin-top: 12px;");
                out.println("  }");
                out.println("  .dd-next-day-chips {");
                out.println("    display: grid;");
                out.println("    grid-template-columns: repeat(4, minmax(0, 1fr));");
                out.println("    gap: 6px;");
                out.println("    margin: 4px 0 14px 0;");
                out.println("  }");
                out.println("  .dd-next-day-chip {");
                out.println("    display: flex;");
                out.println("    flex-direction: column;");
                out.println("    gap: 2px;");
                out.println("    border: 1px solid #d7ccb9;");
                out.println("    background: #faf6ef;");
                out.println("    color: #3d4f41;");
                out.println("    text-decoration: none;");
                out.println("    padding: 6px 8px;");
                out.println("    border-radius: 4px;");
                out.println("    min-height: 42px;");
                out.println("  }");
                out.println("  .dd-next-day-chip:hover {");
                out.println("    background: #f0e8dd;");
                out.println("  }");
                out.println("  .dd-next-day-chip-selected {");
                out.println("    border-color: #6b8c72;");
                out.println("    background: #ecf3ed;");
                out.println("  }");
                out.println("  .dd-next-day-chip-title {");
                out.println("    font-size: 13px;");
                out.println("    font-weight: bold;");
                out.println("    line-height: 1.2;");
                out.println("  }");
                out.println("  .dd-next-day-chip-date {");
                out.println("    font-size: 11px;");
                out.println("    color: #7a7060;");
                out.println("  }");
                out.println("  .dd-today-section {");
                out.println("    margin: 0 0 18px 0;");
                out.println("    padding: 0;");
                out.println("  }");
                out.println("  .dd-today-section-title {");
                out.println("    margin: 0 0 6px 0;");
                out.println("    font-size: 13px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.04em;");
                out.println("    color: #4e5d50;");
                out.println("  }");
                out.println("  .dd-today-section-count {");
                out.println("    color: #8d8374;");
                out.println("    font-size: 11px;");
                out.println("    margin-left: 6px;");
                out.println("  }");
                out.println("  .dd-today-table {");
                out.println("    width: 100%;");
                out.println("    border-collapse: collapse;");
                out.println("    table-layout: fixed;");
                out.println("  }");
                out.println("  .dd-today-table th {");
                out.println("    text-align: left;");
                out.println("    font-size: 11px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.03em;");
                out.println("    color: #6f6659;");
                out.println("    padding: 4px 6px;");
                out.println("    border-bottom: 1px solid #d8cdbb;");
                out.println("  }");
                out.println("  .dd-today-table td {");
                out.println("    padding: 4px 6px;");
                out.println("    border-bottom: 1px solid #ebe2d4;");
                out.println("    vertical-align: top;");
                out.println("    font-size: 12px;");
                out.println("  }");
                out.println("  .dd-today-cell-action-main {");
                out.println("    width: 42%;");
                out.println("  }");
                out.println("  .dd-bill-code-dot {");
                out.println("    display: inline-block;");
                out.println("    width: 9px;");
                out.println("    height: 9px;");
                out.println("    border-radius: 50%;");
                out.println("    border: 1px solid #000;");
                out.println("    vertical-align: baseline;");
                out.println("    margin-right: 6px;");
                out.println("    box-sizing: border-box;");
                out.println("  }");
                out.println("  .dd-today-cell-project {");
                out.println("    width: 20%;");
                out.println("    color: #756b5e;");
                out.println("  }");
                out.println("  .dd-today-cell-gauge {");
                out.println("    width: 22%;");
                out.println("  }");
                out.println("  .dd-today-cell-time {");
                out.println("    width: 8%;");
                out.println("    text-align: center;");
                out.println("    color: #6f6659;");
                out.println("    font-weight: 500;");
                out.println("  }");
                out.println("  .dd-today-cell-time-slot {");
                out.println("    width: 30%;");
                out.println("    color: #6f6659;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-today-cell-action-placeholder {");
                out.println("    width: 8%;");
                out.println("  }");
                out.println("  .dd-issues-table {");
                out.println("    table-layout: fixed;");
                out.println("  }");
                out.println("  .dd-issues-col-type {");
                out.println("    width: 44px;");
                out.println("    text-align: center;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-issues-col-text {");
                out.println("    width: auto;");
                out.println("    word-break: break-word;");
                out.println("  }");
                out.println("  .dd-issues-col-date {");
                out.println("    width: 86px;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-row-actions {");
                out.println("    display: inline-flex;");
                out.println("    align-items: center;");
                out.println("    gap: 4px;");
                out.println("    white-space: nowrap;");
                out.println("  }");
                out.println("  .dd-row-action-btn {");
                out.println("    background: none;");
                out.println("    border: none;");
                out.println("    padding: 0;");
                out.println("    margin: 0;");
                out.println("    font-size: 12px;");
                out.println("    line-height: 1;");
                out.println("    cursor: pointer;");
                out.println("    opacity: 0.8;");
                out.println("  }");
                out.println("  .dd-row-action-btn:hover {");
                out.println("    opacity: 1;");
                out.println("  }");
                out.println("  .dd-current-action-tools {");
                out.println("    display: inline-flex;");
                out.println("    align-items: center;");
                out.println("    gap: 8px;");
                out.println("    margin: 0 0 8px 12px;");
                out.println("    float: right;");
                out.println("    flex-shrink: 0;");
                out.println("  }");
                out.println("  .dd-current-action-tool {");
                out.println("    display: inline-flex;");
                out.println("    align-items: center;");
                out.println("    justify-content: center;");
                out.println("    width: 26px;");
                out.println("    height: 26px;");
                out.println("    text-decoration: none;");
                out.println("    background: #f0ebe0;");
                out.println("    border: 1px solid #cfbea6;");
                out.println("    border-radius: 4px;");
                out.println("    cursor: pointer;");
                out.println("    font-size: 15px;");
                out.println("    line-height: 1;");
                out.println("    color: #2d3a2d;");
                out.println("  }");
                out.println("  .dd-current-action-tool:hover {");
                out.println("    background: #e8e1d3;");
                out.println("    border-color: #bfa982;");
                out.println("  }");
                out.println("  .dd-current-action-form-main {");
                out.println("    clear: both;");
                out.println("  }");
                out.println("  .dd-work-progress-label {");
                out.println("    margin: 0 0 6px 0;");
                out.println("    font-size: 16px;");
                out.println("    font-weight: bold;");
                out.println("    color: #2d3a2d;");
                out.println("  }");
                out.println("  .dd-work-progress-input {");
                out.println("    width: 100%;");
                out.println("    box-sizing: border-box;");
                out.println("    font-size: 18px;");
                out.println("    padding: 8px 10px;");
                out.println("    border: 1px solid #cfbea6;");
                out.println("    background: #fffdf8;");
                out.println("  }");
                out.println("  .dd-work-status-toggle {");
                out.println("    margin-top: 10px;");
                out.println("    display: flex;");
                out.println("    flex-wrap: wrap;");
                out.println("    gap: 8px;");
                out.println("  }");
                out.println("  .dd-work-status-toggle input[type='radio'] {");
                out.println("    position: absolute;");
                out.println("    opacity: 0;");
                out.println("    pointer-events: none;");
                out.println("  }");
                out.println("  .dd-work-status-toggle label {");
                out.println("    display: inline-block;");
                out.println("    padding: 6px 10px;");
                out.println("    border: 1px solid #d5d5d5;");
                out.println("    background: #efefef;");
                out.println("    color: #5e5e5e;");
                out.println("    border-radius: 4px;");
                out.println("    cursor: pointer;");
                out.println("    font-weight: bold;");
                out.println("    user-select: none;");
                out.println("  }");
                out.println("  .dd-work-status-toggle input[type='radio']:checked + label {");
                out.println("    border: 2px solid #58734f;");
                out.println("    background: #e6f1df;");
                out.println("    color: #23361e;");
                out.println("    padding: 5px 9px;");
                out.println("  }");
                out.println("  .dd-modal-overlay {");
                out.println("    position: fixed;");
                out.println("    inset: 0;");
                out.println("    background: rgba(0, 0, 0, 0.45);");
                out.println("    display: none;");
                out.println("    align-items: center;");
                out.println("    justify-content: center;");
                out.println("    z-index: 12000;");
                out.println("  }");
                out.println("  .dd-modal-overlay.dd-modal-open {");
                out.println("    display: flex;");
                out.println("  }");
                out.println("  .dd-modal {");
                out.println("    width: min(420px, calc(100vw - 40px));");
                out.println("    background: #ffffff;");
                out.println("    border-radius: 6px;");
                out.println("    box-shadow: 0 10px 28px rgba(0, 0, 0, 0.2);");
                out.println("    border: 1px solid #e4dbcd;");
                out.println("    padding: 12px 14px 14px 14px;");
                out.println("  }");
                out.println("  .dd-modal-head {");
                out.println("    display: flex;");
                out.println("    align-items: center;");
                out.println("    justify-content: space-between;");
                out.println("    margin-bottom: 8px;");
                out.println("  }");
                out.println("  .dd-modal-title {");
                out.println("    margin: 0;");
                out.println("    font-size: 16px;");
                out.println("    color: #2f3a2f;");
                out.println("  }");
                out.println("  .dd-modal-close {");
                out.println("    background: none;");
                out.println("    border: none;");
                out.println("    font-size: 20px;");
                out.println("    line-height: 1;");
                out.println("    cursor: pointer;");
                out.println("    color: #6f6659;");
                out.println("  }");
                out.println("  .dd-modal-body {");
                out.println("    margin: 0;");
                out.println("    color: #4f4a42;");
                out.println("    font-size: 13px;");
                out.println("  }");
                out.println("  .dd-today-empty-row {");
                out.println("    color: #8b8377;");
                out.println("  }");
                out.println("  .dd-over-under {");
                out.println("    font-weight: bold;");
                out.println("  }");
                out.println("  .dd-over-under-over {");
                out.println("    color: #8f2f2f;");
                out.println("  }");
                out.println("  .dd-next-summary-table {");
                out.println("    width: 100%;");
                out.println("    border-collapse: collapse;");
                out.println("    margin-top: 8px;");
                out.println("  }");
                out.println("  .dd-next-summary-table th,");
                out.println("  .dd-next-summary-table td {");
                out.println("    border: 1px solid #d9ccb8;");
                out.println("    padding: 8px;");
                out.println("    vertical-align: top;");
                out.println("  }");
                out.println("  .dd-next-summary-table th {");
                out.println("    background: #f2eadf;");
                out.println("  }");
                out.println("  .dd-next-summary-row-selected {");
                out.println("    background: #f1f8ea;");
                out.println("  }");
                out.println("  .dd-next-day-link {");
                out.println("    font-weight: bold;");
                out.println("    color: #2d4a2f;");
                out.println("    text-decoration: none;");
                out.println("  }");
                out.println("  .dd-next-day-link:hover {");
                out.println("    text-decoration: underline;");
                out.println("  }");
                out.println("  .dd-next-section-title {");
                out.println("    margin: 12px 0 8px 0;");
                out.println("    font-size: 14px;");
                out.println("    text-transform: uppercase;");
                out.println("    letter-spacing: 0.03em;");
                out.println("    color: #56664d;");
                out.println("  }");
                out.println("  .dd-next-table-desc { width: 64%; }");
                out.println("  .dd-next-table-time { width: 18%; white-space: nowrap; }");
                out.println("  .dd-next-table-action { width: 18%; white-space: nowrap; text-align: center; }");
                out.println("  .dd-next-desc-link { color: #2d4a2f; text-decoration: none; }");
                out.println("  .dd-next-desc-link:hover { text-decoration: underline; }");
                out.println("  .dd-task-detail-grid { display: grid; grid-template-columns: 110px 1fr; gap: 8px 10px; }");
                out.println("  .dd-task-detail-label { font-weight: bold; color: #2d3a2d; }");
                out.println("  .dd-task-detail-value { color: #3e3a33; white-space: pre-wrap; word-break: break-word; }");
                out.println("  .dd-task-detail-empty { color: #8a8174; }");
                out.println("  .dd-chat-warning { margin: 8px 0 10px 0; padding: 8px 10px; background: #fff2e2; border: 1px solid #e5c18f; border-radius: 4px; color: #6f4b1d; }");
                out.println("  .dd-chat-header { background: #f7f1e6; border: 1px solid #d8ccb8; border-bottom: 2px solid #c9bda4; border-radius: 4px 4px 0 0; padding: 10px 12px; margin-bottom: 0; }");
                out.println("  .dd-chat-header-title { margin: 0 0 8px 0; font-size: 14px; font-weight: bold; color: #2d3a2d; }");
                out.println("  .dd-chat-quick-prompts { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 0; }");
                out.println("  .dd-chat-chip { border: 1px solid #cfbea6; background: #f4ede0; border-radius: 14px; padding: 4px 10px; cursor: pointer; color: #2d3a2d; font-size: 12px; }");
                out.println("  .dd-chat-chip:hover { background: #ebe1d0; }");
                out.println("  .dd-header-next .dd-chat-header-title { margin: 0 0 8px 0; font-size: 16px; color: #fffdf8; }");
                out.println("  .dd-header-next .dd-chat-quick-prompts { display: flex; flex-wrap: wrap; gap: 6px; }");
                out.println("  .dd-header-next .dd-chat-chip { border-color: rgba(255, 253, 248, 0.6); background: rgba(255, 253, 248, 0.16); color: #fffdf8; }");
                out.println("  .dd-header-next .dd-chat-chip:hover { background: rgba(255, 253, 248, 0.28); }");
                out.println("  .dd-chat-history { max-height: 320px; overflow-y: auto; border: 1px solid #ddd0bd; background: #fffdf9; border-radius: 4px; padding: 8px; }");
                out.println("  .dd-chat-message { margin-bottom: 8px; padding: 7px 8px; border-radius: 4px; }");
                out.println("  .dd-chat-user { background: #e8efe6; border: 1px solid #c5d5c2; }");
                out.println("  .dd-chat-assistant { background: #f7f1e6; border: 1px solid #d8ccb8; }");
                out.println("  .dd-chat-role { font-size: 11px; font-weight: bold; text-transform: uppercase; color: #576555; margin-bottom: 3px; }");
                out.println("  .dd-chat-text { color: #2d3a2d; line-height: 1.35; }");
                out.println("  .dd-chat-send { margin-top: 10px; }");
                out.println("  .dd-chat-send-row { margin-top: 8px; }");
                out.println("  .dd-chat-suggestions { margin-top: 12px; border-top: 1px solid #ddd0bd; padding-top: 10px; }");
                out.println("  .dd-chat-suggestion-card { margin-bottom: 10px; background: #faf6ef; border: 1px solid #d8ccb8; border-radius: 4px; padding: 8px; }");
                out.println("  .dd-chat-suggestion-title { font-weight: bold; margin-bottom: 4px; color: #2d3a2d; }");
                out.println("  .dd-chat-suggestion-text { white-space: normal; color: #3b3a36; margin-bottom: 8px; }");
                out.println("  .dd-chat-suggestion-meta { font-size: 11px; color: #6b6459; margin: 0 0 6px 0; }");
                out.println("  .dd-chat-suggestion-edit { margin: 2px 0 8px 0; box-sizing: border-box; }");
                out.println("  .dd-chat-suggestion-field-label { display: block; font-size: 11px; font-weight: bold; color: #6b6459; text-transform: uppercase; letter-spacing: 0.04em; margin-top: 4px; }");
                out.println("  .dd-chat-follow-up { margin: 8px 0 10px 0; color: #3b3a36; }");
                out.println("  .dd-chat-follow-up ul { margin: 6px 0 0 18px; padding: 0; }");
                out.println("  .dd-chat-apply-row { margin-top: 10px; }");
                // Future: inline variant can be reused in planning rows/future-day summaries.
                // Future: stacked or inline gauges can be reused for selected future day
                // column.
                timeGaugeRenderer.printStyles(out);
                out.println("  @media (max-width: 1200px) {");
                out.println("    .dd-dashboard-header,");
                out.println("    .dd-dashboard-columns {");
                out.println("      grid-template-columns: 1fr;");
                out.println("    }");
                out.println("    .dd-dashboard-column {");
                out.println("      min-height: auto;");
                out.println("      border-right: none;");
                out.println("      border-bottom: 1px solid #ddd0bd;");
                out.println("    }");
                out.println("    .dd-dashboard-column-next {");
                out.println("      border-bottom: none;");
                out.println("    }");
                out.println("  }");
                out.println("</style>");
        }

        private void printNowColumn(PrintWriter out, DashboardNowColumnModel nowColumnModel, AppReq appReq) {
                // Future refinement point for project backlog logic lives in the service/model
                // layer so this renderer stays focused on layout.
                printNowCurrentActionPanel(out, nowColumnModel);
                printNowCurrentProjectPanel(out, nowColumnModel, true);
                printNowOpenIssuesPanel(out, appReq, nowColumnModel);
                printNowProjectBacklogPanel(out, nowColumnModel);
                if (nowColumnModel.getCurrentProject().isAvailable()) {
                        printCurrentProjectEditModal(out, appReq, nowColumnModel.getCurrentProject());
                }
        }

        private void printNowCurrentActionColumn(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                printNowCurrentActionPanel(out, nowColumnModel);
                printLeftScheduledToday(out, nowColumnModel);
                printLeftUnscheduledActions(out, nowColumnModel);
                printLeftTakenToday(out, nowColumnModel);
        }

        private void printProjectExpandedCenterColumn(PrintWriter out, DashboardNowColumnModel nowColumnModel,
                        AppReq appReq) {
                printProjectSectionPanel(out, nowColumnModel, appReq);
                printTodayActionModalScaffolding(out, appReq);
                if (nowColumnModel.getCurrentProject().isAvailable()) {
                        printCurrentProjectEditModal(out, appReq, nowColumnModel.getCurrentProject());
                }
        }

        private void printProjectSectionPanel(PrintWriter out, DashboardNowColumnModel nowColumnModel,
                        AppReq appReq) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "PROJECT SECTIONS");
                List<ProjectChipModel> chips = buildProjectChips(nowColumnModel);
                String selectedSectionId = resolveSelectedProjectSectionId(appReq, chips);
                boolean filteredView = selectedSectionId.length() > 0;
                out.println("  <div class=\"dd-today-chips\">");
                for (ProjectChipModel chip : chips) {
                        String chipClass = "dd-today-chip"
                                        + (chip.getCount() == 0 ? " dd-today-chip-empty" : "");
                        if (chip.getColorPolicy() == ChipColorPolicy.RED_WHEN_POSITIVE && chip.getCount() > 0) {
                                chipClass += " dd-today-chip-alert";
                        } else if (chip.getColorPolicy() == ChipColorPolicy.RED_WHEN_ZERO && chip.getCount() == 0) {
                                chipClass += " dd-today-chip-alert";
                        } else if (chip.getColorPolicy() == ChipColorPolicy.GREEN_WHEN_POSITIVE
                                        && chip.getCount() > 0) {
                                chipClass += " dd-today-chip-positive";
                        }
                        if (chip.getCount() == 0) {
                                out.println("    <span class=\"" + chipClass + "\">");
                                out.println("      <span>" + escapeHtml(chip.getTitle()) + "</span>");
                                out.println("      <span class=\"dd-today-chip-count\">0</span>");
                                out.println("    </span>");
                        } else {
                                String chipLink = dashboardPath + "?" + PROJECT_SECTION_PARAM + "="
                                                + escapeHtml(chip.getId());
                                out.println("    <a class=\"" + chipClass + "\" href=\"" + chipLink + "\">");
                                out.println("      <span>" + escapeHtml(chip.getTitle()) + "</span>");
                                out.println("      <span class=\"dd-today-chip-count\">" + chip.getCount() + "</span>");
                                out.println("    </a>");
                        }
                }
                out.println("  </div>");
                out.println("</div>");
                printProjectSectionTables(out, nowColumnModel, appReq, selectedSectionId, filteredView);
        }

        private void printProjectSectionTables(PrintWriter out, DashboardNowColumnModel nowColumnModel,
                        AppReq appReq, String selectedSectionId, boolean filteredView) {
                printProjectSectionTable(out, "projectHealth", "Project Health",
                                selectedSectionId, filteredView,
                                nowColumnModel.getProjectHealth().getIssues().size(), () -> {
                                        printProjectHealthSection(out, nowColumnModel.getProjectHealth());
                                });
                printProjectSectionTable(out, "blockers", "Blockers",
                                selectedSectionId, filteredView, nowColumnModel.getOpenIssues().size(), () -> {
                                        printOpenIssuesSection(out, appReq, nowColumnModel);
                                });
                printAlwaysVisibleProjectSectionTable(out, "aiThoughts", "AI Thoughts",
                                selectedSectionId, filteredView, nowColumnModel.getAiThoughts().size(), () -> {
                                        printAiThoughtsSection(out, appReq, nowColumnModel);
                                });
                printProjectSectionTable(out, "proposals", "Proposals",
                                selectedSectionId, filteredView, nowColumnModel.getProposalActions().size(), () -> {
                                        printBacklogProposals(out, nowColumnModel.getProposalActions());
                                });
                printProjectSectionTable(out, "scheduled", "Scheduled Actions",
                                selectedSectionId, filteredView, nowColumnModel.getScheduledActions().size(), () -> {
                                        printBacklogScheduled(out, nowColumnModel.getScheduledActions());
                                });
                printProjectSectionTable(out, "templated", "Templated Actions",
                                selectedSectionId, filteredView, nowColumnModel.getTemplatedActions().size(), () -> {
                                        printBacklogTemplated(out, nowColumnModel.getTemplatedActions());
                                });
                printProjectSectionTable(out, "unscheduled", "Not Scheduled",
                                selectedSectionId, filteredView, nowColumnModel.getUnscheduledActions().size(), () -> {
                                        printBacklogUnscheduled(out, nowColumnModel.getUnscheduledActions());
                                });
                printProjectSectionTable(out, "completed", "Completed",
                                selectedSectionId, filteredView, nowColumnModel.getRecentCompleted().size(), () -> {
                                        printBacklogRecentCompleted(out, nowColumnModel.getRecentCompleted());
                                });
                printProjectSectionTable(out, "narrative", "Narrative",
                                selectedSectionId, filteredView, nowColumnModel.getNarrativeTotalCount(), () -> {
                                        printBacklogNarrative(out, nowColumnModel.getNarrativeItems(),
                                                        nowColumnModel.getNarrativeTotalCount());
                                });
                printProjectSectionTable(out, "taken", "Actions Taken",
                                selectedSectionId, filteredView, nowColumnModel.getTakenActions().size(), () -> {
                                        printBacklogTakenActions(out, nowColumnModel.getTakenActions());
                                });
        }

        private void printProjectSectionTable(PrintWriter out, String sectionId, String title,
                        String selectedSectionId, boolean filteredView, int count, Runnable tableRenderer) {
                if (count == 0) {
                        return;
                }
                printAlwaysVisibleProjectSectionTable(out, sectionId, title, selectedSectionId, filteredView, count,
                                tableRenderer);
        }

        /**
         * Like printProjectSectionTable, but never hides the section at a zero
         * count -- needed for AI Thoughts, where the "Add" entry point lives
         * inside the section itself, so hiding it at zero would make it
         * impossible to create the first one from the UI.
         */
        private void printAlwaysVisibleProjectSectionTable(PrintWriter out, String sectionId, String title,
                        String selectedSectionId, boolean filteredView, int count, Runnable tableRenderer) {
                if (filteredView && !selectedSectionId.equals(sectionId)) {
                        return;
                }
                out.println("<div id=\"dd-project-section-" + sectionId
                                + "\" class=\"dd-today-section dd-panel dd-panel-open\">");
                printDevLabel(out, "PROJECT SECTION " + title.toUpperCase());
                out.println("  <h3 class=\"dd-today-section-title\">" + escapeHtml(title)
                                + "<span class=\"dd-today-section-count\">(" + count + ")</span></h3>");
                out.println("  <div class=\"dd-panel dd-panel-open\">");
                tableRenderer.run();
                if (filteredView) {
                        out.println("    <p class=\"dd-today-show-all-wrap\"><a class=\"dd-today-show-all-link\" href=\""
                                        + dashboardPath + "?" + PROJECT_SECTION_PARAM + "=all\">Show all</a></p>");
                }
                out.println("  </div>");
                out.println("</div>");
        }

        private List<ProjectChipModel> buildProjectChips(DashboardNowColumnModel nowColumnModel) {
                List<ProjectChipModel> chips = new ArrayList<ProjectChipModel>();
                chips.add(new ProjectChipModel("projectHealth", "Project Health",
                                nowColumnModel.getProjectHealth().getActionableIssueCount(),
                                ChipColorPolicy.RED_WHEN_POSITIVE));
                chips.add(new ProjectChipModel("blockers", "Blockers",
                                nowColumnModel.getOpenIssues().size(), ChipColorPolicy.NEUTRAL));
                chips.add(new ProjectChipModel("aiThoughts", "AI Thoughts",
                                nowColumnModel.getAiThoughts().size(), ChipColorPolicy.NEUTRAL));
                chips.add(new ProjectChipModel("proposals", "Proposals",
                                nowColumnModel.getProposalActions().size(), ChipColorPolicy.GREEN_WHEN_POSITIVE));
                chips.add(new ProjectChipModel("scheduled", "Scheduled",
                                nowColumnModel.getScheduledActions().size(), ChipColorPolicy.RED_WHEN_ZERO));
                chips.add(new ProjectChipModel("templated", "Templated",
                                nowColumnModel.getTemplatedActions().size(), ChipColorPolicy.NEUTRAL));
                chips.add(new ProjectChipModel("unscheduled", "Not Scheduled",
                                nowColumnModel.getUnscheduledActions().size(), ChipColorPolicy.RED_WHEN_POSITIVE));
                chips.add(new ProjectChipModel("completed", "Completed",
                                nowColumnModel.getRecentCompleted().size(), ChipColorPolicy.NEUTRAL));
                chips.add(new ProjectChipModel("narrative", "Narrative",
                                nowColumnModel.getNarrativeTotalCount(), ChipColorPolicy.NEUTRAL));
                chips.add(new ProjectChipModel("taken", "Actions Taken",
                                nowColumnModel.getTakenActions().size(), ChipColorPolicy.NEUTRAL));
                return chips;
        }

        private String resolveSelectedProjectSectionId(AppReq appReq, List<ProjectChipModel> chips) {
                List<String> availableIds = new ArrayList<String>();
                for (ProjectChipModel chip : chips) {
                        if (chip.getCount() > 0) {
                                availableIds.add(chip.getId());
                        }
                }
                String selected = appReq.getRequest().getParameter(PROJECT_SECTION_PARAM);
                if (selected != null) {
                        selected = selected.trim();
                }
                if (selected != null && selected.length() > 0) {
                        if ("all".equals(selected)) {
                                appReq.getWebSession().removeAttribute(PROJECT_SECTION_SESSION_KEY);
                                return "";
                        }
                        if (availableIds.contains(selected)) {
                                appReq.getWebSession().setAttribute(PROJECT_SECTION_SESSION_KEY, selected);
                                return selected;
                        }
                }
                Object sessionValue = appReq.getWebSession().getAttribute(PROJECT_SECTION_SESSION_KEY);
                if (sessionValue instanceof String) {
                        String sessionSelected = ((String) sessionValue).trim();
                        if (availableIds.contains(sessionSelected)) {
                                return sessionSelected;
                        }
                        appReq.getWebSession().removeAttribute(PROJECT_SECTION_SESSION_KEY);
                }
                return "";
        }

        private void printProjectExpandedRightColumn(PrintWriter out, AppReq appReq, ProjectDashboardChatState chatState,
                        ProjectLanguageReviewChatState languageReviewChatState,
                        ProjectNextActionsChatState nextActionsChatState, String chatWarningMessage,
                        String rightPanelMode) {
                if (RIGHT_PANEL_MODE_OTHER.equals(rightPanelMode)) {
                        printOtherAiToolsPanel(out, chatState, chatWarningMessage);
                } else if (RIGHT_PANEL_MODE_NEXT_ACTIONS.equals(rightPanelMode)) {
                        printNextActionsPanel(out, appReq, nextActionsChatState, chatWarningMessage);
                } else {
                        printLanguageReviewPanel(out, appReq, languageReviewChatState, chatWarningMessage);
                }
        }

        private String resolveRightPanelMode(AppReq appReq) {
                String requested = appReq.getRequest().getParameter(RIGHT_PANEL_MODE_PARAM);
                if (requested != null) {
                        requested = requested.trim();
                }
                if (RIGHT_PANEL_MODE_LANGUAGE_REVIEW.equals(requested) || RIGHT_PANEL_MODE_NEXT_ACTIONS.equals(requested)
                                || RIGHT_PANEL_MODE_OTHER.equals(requested)) {
                        appReq.getWebSession().setAttribute(RIGHT_PANEL_MODE_SESSION_KEY, requested);
                        return requested;
                }
                Object sessionValue = appReq.getWebSession().getAttribute(RIGHT_PANEL_MODE_SESSION_KEY);
                if (RIGHT_PANEL_MODE_NEXT_ACTIONS.equals(sessionValue) || RIGHT_PANEL_MODE_OTHER.equals(sessionValue)) {
                        return (String) sessionValue;
                }
                return RIGHT_PANEL_MODE_LANGUAGE_REVIEW;
        }

        private void printLanguageReviewPanel(PrintWriter out, AppReq appReq,
                        ProjectLanguageReviewChatState languageReviewChatState, String chatWarningMessage) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "LANGUAGE REVIEW");
                if (chatWarningMessage != null && chatWarningMessage.trim().length() > 0) {
                        out.println("  <p class=\"dd-chat-warning\">" + escapeHtml(chatWarningMessage) + "</p>");
                }

                out.println("  <div id=\"ddLanguageReviewContent\">");
                printLanguageReviewContent(out, languageReviewChatState);
                out.println("  </div>");

                out.println("  <div class=\"dd-chat-send\">");
                out.println("    <textarea id=\"ddLanguageReviewPrompt\" rows=\"4\" class=\"dd-form-textarea\" placeholder=\"Answer the interview questions, or ask the assistant to reconsider something...\"></textarea>");
                out.println("    <div class=\"dd-chat-send-row\"><button type=\"button\" id=\"ddLanguageReviewSendBtn\" class=\"dd-btn dd-btn-primary\" onclick=\"ddLanguageReviewSend()\">Send</button></div>");
                out.println("  </div>");

                boolean initialPending = languageReviewChatState != null && languageReviewChatState.isPending();
                Integer projectId = appReq.getProject() == null ? null : appReq.getProject().getProjectId();
                printLanguageReviewScript(out, projectId, initialPending);
                out.println("</div>");
        }

        private void printLanguageReviewContent(PrintWriter out, ProjectLanguageReviewChatState languageReviewChatState) {
                boolean pending = languageReviewChatState != null && languageReviewChatState.isPending();
                List<ProjectDashboardChatMessage> messages = languageReviewChatState == null
                                ? new ArrayList<ProjectDashboardChatMessage>()
                                : languageReviewChatState.snapshotMessages();

                out.println("    <div class=\"dd-chat-history\">");
                if (messages.isEmpty()) {
                        out.println("      <p class=\"dd-subtle\">Start an interview about this project's description, current focus, outcome, and success criteria.</p>");
                        out.println("      <button type=\"button\" class=\"dd-btn dd-btn-primary\" onclick=\"ddLanguageReviewStart()\">Start Project Review</button>");
                } else {
                        for (ProjectDashboardChatMessage message : messages) {
                                String messageClass = message.isUser() ? "dd-chat-user" : "dd-chat-assistant";
                                out.println("      <div class=\"dd-chat-message " + messageClass + "\">");
                                out.println("        <div class=\"dd-chat-role\">"
                                                + escapeHtml(message.isUser() ? "You" : "Assistant") + "</div>");
                                out.println("        <div class=\"dd-chat-text\">"
                                                + escapeHtml(message.getText()).replace("\n", "<br/>") + "</div>");
                                out.println("      </div>");
                        }
                }
                if (pending) {
                        out.println("      <div class=\"dd-chat-message dd-chat-assistant dd-chat-pending\">");
                        out.println("        <div class=\"dd-chat-role\">Assistant</div>");
                        out.println("        <div class=\"dd-chat-text\"><span class=\"dd-chat-spinner\"></span> Thinking…</div>");
                        out.println("      </div>");
                }
                out.println("    </div>");

                out.println("    <div class=\"dd-chat-suggestions\">");
                out.println("      <h4 class=\"dd-backlog-section-title\">Proposed Language</h4>");
                boolean hasProposals = languageReviewChatState != null && languageReviewChatState.hasProposals();
                if (!hasProposals) {
                        out.println("      <p class=\"dd-subtle\">No proposal yet. Keep answering the interview questions above.</p>");
                } else {
                        out.println("      <form method=\"POST\" action=\"" + dashboardPath + "\">");
                        out.println("        <input type=\"hidden\" name=\"action\" value=\"languageReviewApply\"/>");
                        printLanguageReviewProposalField(out, "Description", "editedDescription",
                                        languageReviewChatState.getProposedDescription());
                        printLanguageReviewProposalField(out, "Current Focus", "editedCurrentFocus",
                                        languageReviewChatState.getProposedCurrentFocus());
                        printLanguageReviewProposalField(out, "Outcome", "editedOutcome",
                                        languageReviewChatState.getProposedOutcome());
                        printLanguageReviewProposalField(out, "Success Criteria", "editedSuccessCriteria",
                                        languageReviewChatState.getProposedSuccessCriteria());

                        if (languageReviewChatState.getFollowUpQuestions() != null
                                        && !languageReviewChatState.getFollowUpQuestions().isEmpty()) {
                                out.println("        <div class=\"dd-chat-follow-up\">\n          <strong>Follow-up questions:</strong><ul>");
                                for (String question : languageReviewChatState.getFollowUpQuestions()) {
                                        out.println("          <li>" + escapeHtml(question) + "</li>");
                                }
                                out.println("          </ul>\n        </div>");
                        }

                        out.println("        <div class=\"dd-chat-apply-row\">");
                        out.println("          <button type=\"submit\" class=\"dd-btn dd-btn-primary\">Apply Language Update</button>");
                        out.println("        </div>");
                        out.println("      </form>");
                        out.println("      <div class=\"dd-chat-apply-row\">");
                        out.println("        <form method=\"POST\" action=\"" + dashboardPath
                                        + "\" style=\"display:inline-block;\">\n          <input type=\"hidden\" name=\"action\" value=\"languageReviewDismissSuggestions\"/>\n          <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Dismiss Suggestions</button>\n        </form>");
                        out.println("      </div>");
                }
                out.println("    </div>");
        }

        private void printLanguageReviewProposalField(PrintWriter out, String title, String fieldName, String text) {
                if (text == null || text.trim().length() == 0) {
                        return;
                }
                out.println("        <div class=\"dd-chat-suggestion-card\">");
                out.println("          <div class=\"dd-chat-suggestion-title\">" + escapeHtml(title) + "</div>");
                out.println("          <textarea name=\"" + fieldName
                                + "\" rows=\"4\" class=\"dd-form-textarea dd-chat-suggestion-edit\">" + escapeHtml(text)
                                + "</textarea>");
                out.println("        </div>");
        }

        /**
         * Renders just the swappable chat/proposals fragment (no outer panel chrome), for AJAX responses.
         */
        public String renderLanguageReviewContentFragment(ProjectLanguageReviewChatState languageReviewChatState,
                        String dashboardPath) {
                this.dashboardPath = (dashboardPath == null || dashboardPath.trim().length() == 0)
                                ? "DandelionDashboardServlet"
                                : dashboardPath.trim();
                StringWriter stringWriter = new StringWriter();
                PrintWriter fragmentWriter = new PrintWriter(stringWriter);
                printLanguageReviewContent(fragmentWriter, languageReviewChatState);
                fragmentWriter.flush();
                return stringWriter.toString();
        }

        private void printLanguageReviewScript(PrintWriter out, Integer projectId, boolean initialPending) {
                out.println("  <script>");
                out.println("  (function() {");
                out.println("    var ddLangReviewPath = '" + escapeJsString(dashboardPath) + "';");
                out.println("    var ddLangReviewProjectId = '" + (projectId == null ? "" : projectId) + "';");
                out.println("    function ddLangReviewSetSending(isSending) {");
                out.println("      var btn = document.getElementById('ddLanguageReviewSendBtn');");
                out.println("      if (btn) { btn.disabled = isSending; }");
                out.println("    }");
                out.println("    function ddLangReviewScrollToBottom() {");
                out.println("      var content = document.getElementById('ddLanguageReviewContent');");
                out.println("      var historyEl = content ? content.querySelector('.dd-chat-history') : null;");
                out.println("      if (historyEl) { historyEl.scrollTop = historyEl.scrollHeight; }");
                out.println("    }");
                out.println("    function ddLangReviewApplyContent(data) {");
                out.println("      var content = document.getElementById('ddLanguageReviewContent');");
                out.println("      if (content && typeof data.contentHtml === 'string') { content.innerHTML = data.contentHtml; }");
                out.println("      ddLangReviewScrollToBottom();");
                out.println("    }");
                out.println("    function ddLangReviewPoll() {");
                out.println("      fetch(ddLangReviewPath, {");
                out.println("        method: 'POST',");
                out.println("        headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("        body: 'action=languageReviewStatus&projectId=' + encodeURIComponent(ddLangReviewProjectId)");
                out.println("      })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        ddLangReviewApplyContent(data);");
                out.println("        if (data.pending) {");
                out.println("          window.setTimeout(ddLangReviewPoll, 2000);");
                out.println("        } else {");
                out.println("          ddLangReviewSetSending(false);");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(function(err) {");
                out.println("        console.log('Language review poll failed:', err);");
                out.println("        window.setTimeout(ddLangReviewPoll, 4000);");
                out.println("      });");
                out.println("    }");
                out.println("    function ddLangReviewSubmit(action, prompt) {");
                out.println("      ddLangReviewSetSending(true);");
                out.println("      var body = 'action=' + encodeURIComponent(action)");
                out.println("                  + '&projectId=' + encodeURIComponent(ddLangReviewProjectId)");
                out.println("                  + '&chatPrompt=' + encodeURIComponent(prompt || '');");
                out.println("      fetch(ddLangReviewPath, {");
                out.println("        method: 'POST',");
                out.println("        headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("        body: body");
                out.println("      })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        if (!data.success) {");
                out.println("          ddLangReviewSetSending(false);");
                out.println("          if (data.message) { alert(data.message); }");
                out.println("          return;");
                out.println("        }");
                out.println("        ddLangReviewApplyContent(data);");
                out.println("        window.setTimeout(ddLangReviewPoll, 1500);");
                out.println("      })");
                out.println("      .catch(function(err) {");
                out.println("        console.log('Language review send failed:', err);");
                out.println("        ddLangReviewSetSending(false);");
                out.println("      });");
                out.println("    }");
                out.println("    window.ddLanguageReviewStart = function() {");
                out.println("      ddLangReviewSubmit('languageReviewStart', '');");
                out.println("    };");
                out.println("    window.ddLanguageReviewSend = function() {");
                out.println("      var textarea = document.getElementById('ddLanguageReviewPrompt');");
                out.println("      var prompt = textarea ? textarea.value.trim() : '';");
                out.println("      if (!prompt) { return; }");
                out.println("      if (textarea) { textarea.value = ''; }");
                out.println("      ddLangReviewSubmit('languageReviewSend', prompt);");
                out.println("    };");
                out.println("    ddLangReviewScrollToBottom();");
                out.println("    if (" + (initialPending ? "true" : "false") + ") {");
                out.println("      ddLangReviewSetSending(true);");
                out.println("      window.setTimeout(ddLangReviewPoll, 1000);");
                out.println("    }");
                out.println("  })();");
                out.println("  </script>");
        }

        private void printNextActionsPanel(PrintWriter out, AppReq appReq,
                        ProjectNextActionsChatState nextActionsChatState, String chatWarningMessage) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "NEXT ACTIONS");
                if (chatWarningMessage != null && chatWarningMessage.trim().length() > 0) {
                        out.println("  <p class=\"dd-chat-warning\">" + escapeHtml(chatWarningMessage) + "</p>");
                }

                out.println("  <div id=\"ddNextActionsContent\">");
                printNextActionsContent(out, nextActionsChatState);
                out.println("  </div>");

                out.println("  <div class=\"dd-chat-send\">");
                out.println("    <textarea id=\"ddNextActionsPrompt\" rows=\"4\" class=\"dd-form-textarea\" placeholder=\"Ask for a different angle, fewer/more actions, or a specific focus...\"></textarea>");
                out.println("    <div class=\"dd-chat-send-row\"><button type=\"button\" id=\"ddNextActionsSendBtn\" class=\"dd-btn dd-btn-primary\" onclick=\"ddNextActionsSend()\">Send</button></div>");
                out.println("  </div>");

                boolean initialPending = nextActionsChatState != null && nextActionsChatState.isPending();
                Integer projectId = appReq.getProject() == null ? null : appReq.getProject().getProjectId();
                printNextActionsScript(out, projectId, initialPending);
                out.println("</div>");
        }

        private void printNextActionsContent(PrintWriter out, ProjectNextActionsChatState nextActionsChatState) {
                boolean pending = nextActionsChatState != null && nextActionsChatState.isPending();
                List<ProjectDashboardChatMessage> messages = nextActionsChatState == null
                                ? new ArrayList<ProjectDashboardChatMessage>()
                                : nextActionsChatState.snapshotMessages();

                out.println("    <div class=\"dd-chat-history\">");
                if (messages.isEmpty()) {
                        out.println("      <p class=\"dd-subtle\">Ask the assistant to suggest candidate next actions for this project. Expect most to be discarded — that's fine, adopt the ones worth keeping.</p>");
                        out.println("      <button type=\"button\" class=\"dd-btn dd-btn-primary\" onclick=\"ddNextActionsStart()\">Suggest Next Actions</button>");
                } else {
                        for (ProjectDashboardChatMessage message : messages) {
                                String messageClass = message.isUser() ? "dd-chat-user" : "dd-chat-assistant";
                                out.println("      <div class=\"dd-chat-message " + messageClass + "\">");
                                out.println("        <div class=\"dd-chat-role\">"
                                                + escapeHtml(message.isUser() ? "You" : "Assistant") + "</div>");
                                out.println("        <div class=\"dd-chat-text\">"
                                                + escapeHtml(message.getText()).replace("\n", "<br/>") + "</div>");
                                out.println("      </div>");
                        }
                }
                if (pending) {
                        out.println("      <div class=\"dd-chat-message dd-chat-assistant dd-chat-pending\">");
                        out.println("        <div class=\"dd-chat-role\">Assistant</div>");
                        out.println("        <div class=\"dd-chat-text\"><span class=\"dd-chat-spinner\"></span> Thinking…</div>");
                        out.println("      </div>");
                }
                out.println("    </div>");

                out.println("    <div class=\"dd-chat-suggestions\">");
                out.println("      <h4 class=\"dd-backlog-section-title\">Suggested Actions</h4>");
                List<ProjectDashboardSuggestedAction> proposedActions = nextActionsChatState == null
                                ? new ArrayList<ProjectDashboardSuggestedAction>()
                                : nextActionsChatState.getProposedActions();
                if (proposedActions == null || proposedActions.isEmpty()) {
                        out.println("      <p class=\"dd-subtle\">No suggestions yet.</p>");
                } else {
                        for (int i = 0; i < proposedActions.size(); i++) {
                                printNextActionsSuggestionCard(out, i, proposedActions.get(i));
                        }
                        out.println("      <div class=\"dd-chat-apply-row\">");
                        out.println("        <form method=\"POST\" action=\"" + dashboardPath
                                        + "\" style=\"display:inline-block;\">\n          <input type=\"hidden\" name=\"action\" value=\"nextActionsDismissSuggestions\"/>\n          <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Dismiss Suggestions</button>\n        </form>");
                        out.println("      </div>");
                }
                out.println("    </div>");
        }

        private void printNextActionsSuggestionCard(PrintWriter out, int index, ProjectDashboardSuggestedAction suggestion) {
                out.println("      <div class=\"dd-chat-suggestion-card\">");
                out.println("        <form method=\"POST\" action=\"" + dashboardPath + "\">");
                out.println("          <input type=\"hidden\" name=\"action\" value=\"nextActionsAdopt\"/>");
                out.println("          <input type=\"hidden\" name=\"suggestionIndex\" value=\"" + index + "\"/>");
                out.println("          <label class=\"dd-chat-suggestion-field-label\">I will</label>");
                out.println("          <textarea name=\"editedTitle\" rows=\"2\" class=\"dd-form-textarea dd-chat-suggestion-edit\">"
                                + escapeHtml(suggestion.getTitle()) + "</textarea>");
                if (safe(suggestion.getSuggestedType()).length() > 0 || suggestion.getEstimateMinutes() != null
                                || safe(suggestion.getSuggestedScheduleHint()).length() > 0) {
                        out.println("          <div class=\"dd-chat-suggestion-meta\">"
                                        + "Type: " + escapeHtml(safe(suggestion.getSuggestedType()).length() == 0
                                                        ? "WILL" : suggestion.getSuggestedType())
                                        + " | Estimate: " + escapeHtml(suggestion.getEstimateMinutes() == null
                                                        ? "15" : String.valueOf(suggestion.getEstimateMinutes()))
                                        + " mins"
                                        + (safe(suggestion.getSuggestedScheduleHint()).length() > 0
                                                        ? " | Hint: " + escapeHtml(suggestion.getSuggestedScheduleHint())
                                                        : "")
                                        + "</div>");
                }
                if (safe(suggestion.getDescription()).length() > 0) {
                        out.println("          <div class=\"dd-chat-suggestion-text\">"
                                        + escapeHtml(suggestion.getDescription()).replace("\n", "<br/>") + "</div>");
                }
                out.println("          <label class=\"dd-chat-suggestion-field-label\">Notes</label>");
                out.println("          <textarea name=\"editedNotes\" rows=\"3\" class=\"dd-form-textarea dd-chat-suggestion-edit\">"
                                + escapeHtml(suggestion.getNotes()) + "</textarea>");
                if (safe(suggestion.getRationale()).length() > 0) {
                        out.println("          <div class=\"dd-chat-suggestion-meta\">Rationale: "
                                        + escapeHtml(suggestion.getRationale()) + "</div>");
                }
                out.println("          <div class=\"dd-chat-apply-row\">");
                out.println("            <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Adopt</button>");
                out.println("          </div>");
                out.println("        </form>");
                out.println("      </div>");
        }

        /**
         * Renders just the swappable chat/proposals fragment (no outer panel chrome), for AJAX responses.
         */
        public String renderNextActionsContentFragment(ProjectNextActionsChatState nextActionsChatState,
                        String dashboardPath) {
                this.dashboardPath = (dashboardPath == null || dashboardPath.trim().length() == 0)
                                ? "DandelionDashboardServlet"
                                : dashboardPath.trim();
                StringWriter stringWriter = new StringWriter();
                PrintWriter fragmentWriter = new PrintWriter(stringWriter);
                printNextActionsContent(fragmentWriter, nextActionsChatState);
                fragmentWriter.flush();
                return stringWriter.toString();
        }

        private void printNextActionsScript(PrintWriter out, Integer projectId, boolean initialPending) {
                out.println("  <script>");
                out.println("  (function() {");
                out.println("    var ddNextActionsPath = '" + escapeJsString(dashboardPath) + "';");
                out.println("    var ddNextActionsProjectId = '" + (projectId == null ? "" : projectId) + "';");
                out.println("    function ddNextActionsSetSending(isSending) {");
                out.println("      var btn = document.getElementById('ddNextActionsSendBtn');");
                out.println("      if (btn) { btn.disabled = isSending; }");
                out.println("    }");
                out.println("    function ddNextActionsScrollToBottom() {");
                out.println("      var content = document.getElementById('ddNextActionsContent');");
                out.println("      var historyEl = content ? content.querySelector('.dd-chat-history') : null;");
                out.println("      if (historyEl) { historyEl.scrollTop = historyEl.scrollHeight; }");
                out.println("    }");
                out.println("    function ddNextActionsApplyContent(data) {");
                out.println("      var content = document.getElementById('ddNextActionsContent');");
                out.println("      if (content && typeof data.contentHtml === 'string') { content.innerHTML = data.contentHtml; }");
                out.println("      ddNextActionsScrollToBottom();");
                out.println("    }");
                out.println("    function ddNextActionsPoll() {");
                out.println("      fetch(ddNextActionsPath, {");
                out.println("        method: 'POST',");
                out.println("        headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("        body: 'action=nextActionsStatus&projectId=' + encodeURIComponent(ddNextActionsProjectId)");
                out.println("      })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        ddNextActionsApplyContent(data);");
                out.println("        if (data.pending) {");
                out.println("          window.setTimeout(ddNextActionsPoll, 2000);");
                out.println("        } else {");
                out.println("          ddNextActionsSetSending(false);");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(function(err) {");
                out.println("        console.log('Next actions poll failed:', err);");
                out.println("        window.setTimeout(ddNextActionsPoll, 4000);");
                out.println("      });");
                out.println("    }");
                out.println("    function ddNextActionsSubmit(action, prompt) {");
                out.println("      ddNextActionsSetSending(true);");
                out.println("      var body = 'action=' + encodeURIComponent(action)");
                out.println("                  + '&projectId=' + encodeURIComponent(ddNextActionsProjectId)");
                out.println("                  + '&chatPrompt=' + encodeURIComponent(prompt || '');");
                out.println("      fetch(ddNextActionsPath, {");
                out.println("        method: 'POST',");
                out.println("        headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("        body: body");
                out.println("      })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        if (!data.success) {");
                out.println("          ddNextActionsSetSending(false);");
                out.println("          if (data.message) { alert(data.message); }");
                out.println("          return;");
                out.println("        }");
                out.println("        ddNextActionsApplyContent(data);");
                out.println("        window.setTimeout(ddNextActionsPoll, 1500);");
                out.println("      })");
                out.println("      .catch(function(err) {");
                out.println("        console.log('Next actions send failed:', err);");
                out.println("        ddNextActionsSetSending(false);");
                out.println("      });");
                out.println("    }");
                out.println("    window.ddNextActionsStart = function() {");
                out.println("      ddNextActionsSubmit('nextActionsStart', '');");
                out.println("    };");
                out.println("    window.ddNextActionsSend = function() {");
                out.println("      var textarea = document.getElementById('ddNextActionsPrompt');");
                out.println("      var prompt = textarea ? textarea.value.trim() : '';");
                out.println("      if (!prompt) { return; }");
                out.println("      if (textarea) { textarea.value = ''; }");
                out.println("      ddNextActionsSubmit('nextActionsSend', prompt);");
                out.println("    };");
                out.println("    ddNextActionsScrollToBottom();");
                out.println("    if (" + (initialPending ? "true" : "false") + ") {");
                out.println("      ddNextActionsSetSending(true);");
                out.println("      window.setTimeout(ddNextActionsPoll, 1000);");
                out.println("    }");
                out.println("  })();");
                out.println("  </script>");
        }

        private void printOtherAiToolsPanel(PrintWriter out, ProjectDashboardChatState chatState,
                        String chatWarningMessage) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "PROJECT CHAT");
                out.println("  <form method=\"POST\" action=\"" + dashboardPath + "\" class=\"dd-chat-quick-prompts\">");
                out.println("    <input type=\"hidden\" name=\"action\" value=\"projectChatQuickPrompt\" />");
                out.println("    <button type=\"submit\" name=\"quickPrompt\" value=\"Identify blockers, assumptions, and risks. Propose issues with issue type and rationale.\" class=\"dd-chat-chip\">Identify Issues</button>");
                out.println("    <button type=\"submit\" name=\"quickPrompt\" value=\"Propose project narrative entries from this context using NOTE, DECISION, INSIGHT, RISK, or OPPORTUNITY.\" class=\"dd-chat-chip\">Save Narrative</button>");
                out.println("  </form>");

                out.println("  <div class=\"dd-chat-history\" id=\"ddOtherAiChatHistory\">");
                if (chatState == null || chatState.getMessages().isEmpty()) {
                        out.println("    <p class=\"dd-subtle\">Ask the assistant to suggest next actions, issues, or narrative entries.</p>");
                } else {
                        for (ProjectDashboardChatMessage message : chatState.getMessages()) {
                                String messageClass = message.isUser() ? "dd-chat-user" : "dd-chat-assistant";
                                out.println("    <div class=\"dd-chat-message " + messageClass + "\">");
                                out.println("      <div class=\"dd-chat-role\">"
                                                + escapeHtml(message.isUser() ? "You" : "Assistant") + "</div>");
                                out.println("      <div class=\"dd-chat-text\">"
                                                + escapeHtml(message.getText()).replace("\n", "<br/>") + "</div>");
                                out.println("    </div>");
                        }
                }
                out.println("  </div>");
                out.println("  <script>");
                out.println("    (function() {");
                out.println("      var historyEl = document.getElementById('ddOtherAiChatHistory');");
                out.println("      if (historyEl) { historyEl.scrollTop = historyEl.scrollHeight; }");
                out.println("    })();");
                out.println("  </script>");

                out.println("  <form method=\"POST\" action=\"" + dashboardPath + "\" class=\"dd-chat-send\">");
                out.println("    <input type=\"hidden\" name=\"action\" value=\"projectChatSend\" />");
                out.println("    <textarea name=\"chatPrompt\" rows=\"4\" class=\"dd-form-textarea\" placeholder=\"Ask about next actions, issues, or narratives...\"></textarea>");
                out.println("    <div class=\"dd-chat-send-row\"><button type=\"submit\" class=\"dd-btn dd-btn-primary\">Send</button></div>");
                out.println("  </form>");

                out.println("  <div class=\"dd-chat-suggestions\">");
                out.println("    <h4 class=\"dd-backlog-section-title\">AI Suggestions</h4>");
                if (chatState == null || !chatState.hasSuggestions()) {
                        out.println("    <p class=\"dd-subtle\">No suggestions yet. Ask the assistant to suggest actions, identify issues, or create narratives.</p>");
                } else {
                        if (chatState.getFollowUpQuestions() != null && !chatState.getFollowUpQuestions().isEmpty()) {
                                out.println("    <div class=\"dd-chat-follow-up\">\n      <strong>Follow-up questions:</strong><ul>");
                                for (String question : chatState.getFollowUpQuestions()) {
                                        out.println("      <li>" + escapeHtml(question) + "</li>");
                                }
                                out.println("      </ul>\n    </div>");
                        }

                        out.println("    <h4 class=\"dd-backlog-section-title\">Proposed Issues</h4>");
                        if (chatState.getProposedIssues() == null || chatState.getProposedIssues().isEmpty()) {
                                out.println("    <p class=\"dd-subtle\">No issue suggestions yet.</p>");
                        } else {
                                for (int i = 0; i < chatState.getProposedIssues().size(); i++) {
                                        ProjectDashboardSuggestedIssue suggestedIssue = chatState.getProposedIssues()
                                                        .get(i);
                                        out.println("    <div class=\"dd-chat-suggestion-card\">");
                                        out.println("      <div class=\"dd-chat-suggestion-title\">"
                                                        + escapeHtml(safe(suggestedIssue.getIssueType()).length() == 0
                                                                        ? "UNKNOWN"
                                                                        : suggestedIssue.getIssueType())
                                                        + "</div>");
                                        out.println("      <div class=\"dd-chat-suggestion-text\">"
                                                        + escapeHtml(suggestedIssue.getIssueText()).replace("\n",
                                                                        "<br/>")
                                                        + "</div>");
                                        if (safe(suggestedIssue.getRationale()).length() > 0) {
                                                out.println("      <div class=\"dd-chat-suggestion-meta\">Rationale: "
                                                                + escapeHtml(suggestedIssue.getRationale()) + "</div>");
                                        }
                                        out.println("      <form method=\"POST\" action=\"" + dashboardPath
                                                        + "\">\n        <input type=\"hidden\" name=\"action\" value=\"projectChatApplyIssue\"/>\n        <input type=\"hidden\" name=\"suggestionIndex\" value=\""
                                                        + i
                                                        + "\"/>\n        <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Create Issue</button>\n      </form>");
                                        out.println("    </div>");
                                }
                        }

                        out.println("    <h4 class=\"dd-backlog-section-title\">Proposed Narratives</h4>");
                        if (chatState.getProposedNarratives() == null || chatState.getProposedNarratives().isEmpty()) {
                                out.println("    <p class=\"dd-subtle\">No narrative suggestions yet.</p>");
                        } else {
                                for (int i = 0; i < chatState.getProposedNarratives().size(); i++) {
                                        ProjectDashboardSuggestedNarrative suggestedNarrative = chatState
                                                        .getProposedNarratives().get(i);
                                        out.println("    <div class=\"dd-chat-suggestion-card\">");
                                        out.println("      <div class=\"dd-chat-suggestion-title\">"
                                                        + escapeHtml(safe(suggestedNarrative.getVerb()).length() == 0
                                                                        ? "NOTE"
                                                                        : suggestedNarrative.getVerb())
                                                        + "</div>");
                                        out.println("      <div class=\"dd-chat-suggestion-text\">"
                                                        + escapeHtml(suggestedNarrative.getText()).replace("\n",
                                                                        "<br/>")
                                                        + "</div>");
                                        if (safe(suggestedNarrative.getRationale()).length() > 0) {
                                                out.println("      <div class=\"dd-chat-suggestion-meta\">Rationale: "
                                                                + escapeHtml(suggestedNarrative.getRationale())
                                                                + "</div>");
                                        }
                                        out.println("      <form method=\"POST\" action=\"" + dashboardPath
                                                        + "\">\n        <input type=\"hidden\" name=\"action\" value=\"projectChatApplyNarrative\"/>\n        <input type=\"hidden\" name=\"suggestionIndex\" value=\""
                                                        + i
                                                        + "\"/>\n        <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Save Narrative</button>\n      </form>");
                                        out.println("    </div>");
                                }
                        }

                        out.println("    <div class=\"dd-chat-apply-row\">");
                        out.println("      <form method=\"POST\" action=\"" + dashboardPath
                                        + "\" style=\"display:inline-block;\">\n        <input type=\"hidden\" name=\"action\" value=\"projectChatDismissSuggestions\"/>\n        <button type=\"submit\" class=\"dd-btn dd-btn-secondary\">Dismiss Suggestions</button>\n      </form>");
                        out.println("    </div>");
                }
                out.println("  </div>");
                out.println("</div>");
        }

        private void printProjectExpandedRightHeader(PrintWriter out, String rightPanelMode) {
                out.println("          <div class=\"dd-header-text\">");
                out.println("            <h3 class=\"dd-chat-header-title\">Project Help</h3>");
                out.println("            <div class=\"dd-agent-toggle\">");
                printAgentToggleLink(out, rightPanelMode, RIGHT_PANEL_MODE_LANGUAGE_REVIEW, "Language Review");
                printAgentToggleLink(out, rightPanelMode, RIGHT_PANEL_MODE_NEXT_ACTIONS, "Next Actions");
                printAgentToggleLink(out, rightPanelMode, RIGHT_PANEL_MODE_OTHER, "Other");
                out.println("            </div>");
                out.println("          </div>");
        }

        private void printAgentToggleLink(PrintWriter out, String rightPanelMode, String targetMode, String label) {
                boolean active = targetMode.equals(rightPanelMode)
                                || (RIGHT_PANEL_MODE_LANGUAGE_REVIEW.equals(targetMode)
                                                && !RIGHT_PANEL_MODE_NEXT_ACTIONS.equals(rightPanelMode)
                                                && !RIGHT_PANEL_MODE_OTHER.equals(rightPanelMode));
                out.println("              <a class=\"dd-agent-toggle-btn" + (active ? " dd-agent-toggle-btn-active" : "")
                                + "\" href=\"" + dashboardPath + "?" + RIGHT_PANEL_MODE_PARAM + "=" + targetMode + "\">"
                                + escapeHtml(label) + "</a>");
        }

        private void printNowCurrentActionPanel(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                out.println("<div class=\"dd-now-action-wrap dd-panel dd-panel-open\">");
                printDevLabel(out, "CURRENT ACTION");
                if (nowColumnModel.getCurrentAction().isAvailable()) {
                        int currentActionNextId = nowColumnModel.getCurrentAction().getActionNextId();
                        out.println("  <form method=\"POST\" action=\"" + dashboardPath + "\">");
                        out.println("    <div class=\"dd-current-action-tools\">");
                        out.println(
                                        "      <a href=\"javascript:void(0);\" class=\"dd-current-action-tool\" title=\"Add note\" onclick=\"ddOpenCurrentActionNoteModal(); return false;\">📓</a>");
                        out.println(
                                        "      <button type=\"button\" class=\"dd-current-action-tool\" title=\"Change date\" onclick=\"ddOpenActionModal('rescheduleModal',"
                                                        + currentActionNextId + ",event)\">📅</button>");
                        out.println(
                                        "      <button type=\"button\" class=\"dd-current-action-tool\" title=\"Edit action\" onclick=\"ddOpenActionModal('editActionModal',"
                                                        + currentActionNextId + ",event)\">✏️</button>");
                        out.println(
                                        "      <a href=\"FocusedActionServlet?completingActionNextId="
                                                        + currentActionNextId
                                                        + "\" class=\"dd-current-action-tool\" title=\"Focused mode\">⏱</a>");
                        out.println("    </div>");
                        if (!nowColumnModel.getCurrentAction().getNotes().isEmpty()) {
                                out.println("    <ul>");
                                for (String note : nowColumnModel.getCurrentAction().getNotes()) {
                                        out.println("      <li>" + escapeHtml(note) + "</li>");
                                }
                                out.println("    </ul>");
                        }
                        if (nowColumnModel.getCurrentAction().getLinkUrl() != null
                                        && nowColumnModel.getCurrentAction().getLinkUrl().trim().length() > 0) {
                                String fullUrl = nowColumnModel.getCurrentAction().getLinkUrl().trim();
                                String displayUrl = fullUrl.length() > 30 ? fullUrl.substring(0, 30) + "..." : fullUrl;
                                out.println("    <p>Link: <a href=\"" + escapeHtml(fullUrl)
                                                + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
                                                + escapeHtml(displayUrl)
                                                + "</a></p>");
                        }
                        if (nowColumnModel.getCurrentAction().getDeadlineDisplay() != null
                                        && nowColumnModel.getCurrentAction().getDeadlineDisplay().trim().length() > 0) {
                                out.println("    <p>Deadline: "
                                                + escapeHtml(nowColumnModel.getCurrentAction().getDeadlineDisplay())
                                                + "</p>");
                        }
                        out.println("    <div class=\"dd-current-action-form-main\">");
                        out.println("    <p class=\"dd-work-progress-label\">What action was taken:</p>");
                        out.println(
                                        "    <input type=\"text\" class=\"dd-work-progress-input\" id=\"workProgressInput\" name=\"nextSummary\" value=\"\" autofocus/>");
                        out.println("    <div class=\"dd-work-status-toggle\">");
                        out.println(
                                        "      <input type=\"radio\" id=\"workStatusInProgress\" name=\"workStatus\" value=\"IN_PROGRESS\" checked/><label for=\"workStatusInProgress\">In Progress</label>");
                        out.println(
                                        "      <input type=\"radio\" id=\"workStatusComplete\" name=\"workStatus\" value=\"COMPLETE\"/><label for=\"workStatusComplete\">Complete</label>");
                        out.println(
                                        "      <input type=\"radio\" id=\"workStatusDelete\" name=\"workStatus\" value=\"DELETE\"/><label for=\"workStatusDelete\">Delete</label>");
                        out.println(
                                        "      <input type=\"radio\" id=\"workStatusBlocked\" name=\"workStatus\" value=\"BLOCKED\"/><label for=\"workStatusBlocked\">Blocked</label>");
                        out.println("    </div>");
                        out.println("    <div style=\"margin-top: 8px;\">");
                        out.println("      <span id=\"workFollowUpPrefix\">Next</span>");
                        out.println(
                                        "      <span class=\"dd-capture-input-container\" style=\"display: inline-block; width: 70%; margin-left: 8px; vertical-align: middle;\">");
                        out.println(
                                        "        <input type=\"text\" id=\"workFollowUpInput\" name=\"workFollowUp\" style=\"width: 100%;\" autocomplete=\"off\"/>");
                        out.println("        <div id=\"workFollowUpSuggestions\" class=\"dd-capture-suggestions\"></div>");
                        out.println("      </span>");
                        out.println(
                                        "      <button type=\"submit\" name=\"action\" value=\"WorkNext\" style=\"margin-left: 8px;\">Next</button>");
                        out.println("    </div>");
                        out.println("    <input type=\"hidden\" name=\"completingActionNextId\" value=\""
                                        + currentActionNextId + "\"/>");
                        out.println("    <input type=\"hidden\" name=\"editActionNextId\" value=\""
                                        + currentActionNextId + "\"/>");
                        out.println("    </div>");
                        out.println("  </form>");

                        out.println(
                                        "  <div id=\"ddCurrentActionNoteModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseCurrentActionNoteModal(event)\">");
                        out.println("    <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                        out.println("      <div class=\"dd-modal-head\">");
                        out.println("        <h3 class=\"dd-modal-title\">Add Note</h3>");
                        out.println(
                                        "        <button class=\"dd-modal-close\" onclick=\"ddCloseCurrentActionNoteModal(event)\">&times;</button>");
                        out.println("      </div>");
                        out.println("      <div style=\"padding: 16px;\">");
                        out.println(
                                        "        <textarea id=\"ddCurrentActionNoteInput\" rows=\"5\" style=\"width: 100%; box-sizing: border-box;\"></textarea>");
                        out.println("        <div style=\"margin-top: 12px; display: flex; gap: 8px;\">");
                        out.println(
                                        "          <button class=\"dd-btn dd-btn-primary\" onclick=\"ddSubmitCurrentActionNote(event, "
                                                        + currentActionNextId + ")\">Add Note</button>");
                        out.println(
                                        "          <button class=\"dd-btn dd-btn-secondary\" onclick=\"ddCloseCurrentActionNoteModal(event)\">Cancel</button>");
                        out.println("        </div>");
                        out.println("      </div>");
                        out.println("    </div>");
                        out.println("  </div>");
                        out.println("  <script>");
                        out.println("    function ddOpenCurrentActionNoteModal() {");
                        out.println("      var modal = document.getElementById('ddCurrentActionNoteModal');");
                        out.println("      if (modal) { modal.classList.add('dd-modal-open'); }");
                        out.println("      var input = document.getElementById('ddCurrentActionNoteInput');");
                        out.println("      if (input) { input.focus(); }");
                        out.println("    }");
                        out.println("    function ddCloseCurrentActionNoteModal(evt) {");
                        out.println("      if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                        out.println("      var modal = document.getElementById('ddCurrentActionNoteModal');");
                        out.println("      if (modal) { modal.classList.remove('dd-modal-open'); }");
                        out.println("    }");
                        out.println("    function ddSubmitCurrentActionNote(evt, actionNextId) {");
                        out.println("      evt.preventDefault();");
                        out.println("      var input = document.getElementById('ddCurrentActionNoteInput');");
                        out.println("      if (!input || !input.value || input.value.trim().length === 0) { return; }");
                        out.println("      var formData = new URLSearchParams();");
                        out.println("      formData.append('action', 'addCurrentActionNote');");
                        out.println("      formData.append('actionNextId', actionNextId);");
                        out.println("      formData.append('nextNote', input.value.trim());");
                        out.println(
                                        "      fetch('" + dashboardPath
                                                        + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                        out.println("        .then(function(response) { return response.json(); })");
                        out.println("        .then(function(data) {");
                        out.println("          if (data && data.success) {");
                        out.println("            window.location.reload();");
                        out.println("          } else {");
                        out.println("            alert('Unable to add note.');");
                        out.println("          }");
                        out.println("        })");
                        out.println("        .catch(function() { alert('Unable to add note.'); });");
                        out.println("    }");
                        out.println("  </script>");
                        printWorkFollowUpScript(out);
                } else {
                        out.println("  <p class=\"dd-subtle\">" + nowColumnModel.getCurrentAction().getFallbackMessage()
                                        + "</p>");
                }
                out.println("</div>");
        }

        private void printNowCurrentProjectPanel(PrintWriter out, DashboardNowColumnModel nowColumnModel,
                        boolean includeExpandButton) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "CURRENT PROJECT");
                if (nowColumnModel.getCurrentProject().isAvailable()) {
                        out.println("  <div>");
                        out.println("    <div class=\"dd-current-action-tools\">");
                        out.println(
                                        "      <button type=\"button\" class=\"dd-current-action-tool\" title=\"Edit project\" onclick=\"ddOpenCurrentProjectEditModal(event)\">✏️</button>");
                        out.println(
                                        "      <button type=\"button\" class=\"dd-current-action-tool\" title=\"Add project\" onclick=\"ddOpenCurrentProjectCreateModal(event)\">➕</button>");
                        if (includeExpandButton) {
                                out.println(
                                                "      <a href=\"ProjectDashboardServlet?projectId="
                                                                + nowColumnModel.getCurrentProject().getProjectId()
                                                                + "\" class=\"dd-current-action-tool\" title=\"Expand project view\">↗️</a>");
                        }
                        out.println("    </div>");
                        out.println("    <div>");
                        out.println(
                                        "      <span class=\"dd-emphasis\">"
                                                        + escapeHtml(nowColumnModel.getCurrentProject().getName())
                                                        + "</span>");
                        if (!nowColumnModel.getCurrentProject().getLinkedSharedProjects().isEmpty()) {
                                out.println("      <div class=\"dd-subtle\">Shared patch project(s): "
                                                + escapeHtml(joinLinkedProjectNames(
                                                                nowColumnModel.getCurrentProject()
                                                                                .getLinkedSharedProjects()))
                                                + "</div>");
                        }
                        out.println("      <p>" + escapeHtml(nowColumnModel.getCurrentProject().getDescription())
                                        + "</p>");
                        out.println("    </div>");
                        out.println("  </div>");
                } else {
                        out.println("  <p class=\"dd-subtle\">"
                                        + nowColumnModel.getCurrentProject().getFallbackMessage() + "</p>");
                }
                out.println("</div>");
        }

        private void printNowOpenIssuesPanel(PrintWriter out, AppReq appReq, DashboardNowColumnModel nowColumnModel) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "OPEN ISSUES");
                if (nowColumnModel.getCurrentProject().isAvailable()) {
                        printOpenIssuesSection(out, appReq, nowColumnModel);
                } else {
                        out.println("  <p class=\"dd-subtle\">Select a project to view issues.</p>");
                }
                out.println("</div>");
        }

        private void printNowProjectBacklogPanel(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "PROJECT BACKLOG");
                printBacklogScheduled(out, nowColumnModel.getScheduledActions());
                printBacklogIdeas(out, nowColumnModel.getIdeaActions());
                printBacklogUnscheduled(out, nowColumnModel.getUnscheduledActions());
                printBacklogTemplated(out, nowColumnModel.getTemplatedActions());
                printBacklogRecentCompleted(out, nowColumnModel.getRecentCompleted());
                out.println("</div>");
        }

        private void printCurrentProjectEditModal(PrintWriter out, AppReq appReq,
                        DashboardNowColumnModel.CurrentProject currentProjectModel) {
                if (currentProjectModel == null || currentProjectModel.getProjectId() <= 0) {
                        return;
                }

                Session dataSession = appReq.getDataSession();
                WebUser webUser = appReq.getWebUser();
                Project project = (Project) dataSession.get(Project.class, currentProjectModel.getProjectId());
                if (project == null) {
                        return;
                }
                ProjectContactAssigned projectContactAssigned = loadProjectContactAssigned(webUser, dataSession,
                                project);
                int updateEvery = projectContactAssigned != null ? projectContactAssigned.getUpdateDue() : 0;
                Query selectedTagIdQuery = dataSession
                                .createQuery("select projectTagId from ProjectTagMap where projectId = :projectId");
                selectedTagIdQuery.setParameter("projectId", project.getProjectId());
                @SuppressWarnings("unchecked")
                List<Integer> selectedProjectTagIds = selectedTagIdQuery.list();

                out.println(
                                "<div id=\"ddCurrentProjectEditModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseCurrentProjectEditModal(event)\">");
                out.println("  <div class=\"dd-modal dd-edit-action-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 id=\"ddCurrentProjectModalTitle\" class=\"dd-modal-title\">Edit Project</h3>");
                out.println(
                                "      <button class=\"dd-modal-close\" onclick=\"ddCloseCurrentProjectEditModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println(
                                "    <form id=\"ddCurrentProjectEditForm\" class=\"dd-edit-form\" method=\"POST\" action=\""
                                                + dashboardPath
                                                + "\" onsubmit=\"return ddSubmitCurrentProjectEditForm(event)\">");
                out.println(
                                "      <input id=\"ddCurrentProjectFormAction\" type=\"hidden\" name=\"action\" value=\"saveProjectEdit\">");
                out.println("      <input id=\"ddCurrentProjectId\" type=\"hidden\" name=\"projectId\" value=\""
                                + project.getProjectId() + "\">");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Project Name:</label>");
                out.println(
                                "        <input id=\"ddCurrentProjectName\" type=\"text\" name=\"projectName\" class=\"dd-form-input\" value=\""
                                                + escapeHtml(project.getProjectName()) + "\">");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Project Handle:</label>");
                out.println(
                                "        <input id=\"ddCurrentProjectHandle\" type=\"text\" name=\"projectHandle\" class=\"dd-form-input\" value=\""
                                                + escapeHtml(safe(project.getProjectHandle())) + "\">");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Tags:</label>");
                out.println(
                                "        <select id=\"ddCurrentProjectTags\" name=\"projectTagIds\" class=\"dd-form-input\" multiple size=\"6\""
                                                + (project.isExternalManaged() ? " disabled" : "") + ">");
                Query tagQuery = dataSession.createQuery(
                                "from ProjectTag where workspaceId = :workspaceId and tagStatus = :tagStatus order by sortOrder, tagName");
                tagQuery.setParameter("workspaceId", appReq.getActiveWorkspaceId());
                tagQuery.setParameter("tagStatus", ProjectTag.STATUS_ACTIVE);
                @SuppressWarnings("unchecked")
                List<ProjectTag> projectTagList = tagQuery.list();
                for (ProjectTag projectTag : projectTagList) {
                        String selected = selectedProjectTagIds.contains(projectTag.getProjectTagId()) ? " selected"
                                        : "";
                        out.println("          <option value=\"" + projectTag.getProjectTagId() + "\"" + selected
                                        + ">"
                                        + escapeHtml(projectTag.getTagName()) + "</option>");
                }
                out.println("        </select>");
                if (project.isExternalManaged()) {
                        for (Integer selectedTagId : selectedProjectTagIds) {
                                out.println("        <input type=\"hidden\" name=\"projectTagIds\" value=\""
                                                + selectedTagId + "\" />");
                        }
                        out.println(
                                        "        <div class=\"dd-subtle\">Tags are externally managed and cannot be edited here.</div>");
                }
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Priority Level:</label>");
                out.println(
                                "        <input id=\"ddCurrentProjectPriority\" type=\"text\" name=\"priorityLevel\" class=\"dd-form-input-small\" value=\""
                                                + project.getPriorityLevel() + "\">");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Project Icon:</label>");
                out.println(
                                "        <input id=\"ddCurrentProjectIcon\" type=\"text\" name=\"projectIcon\" class=\"dd-form-input\" value=\""
                                                + escapeHtml(safe(project.getProjectIcon())) + "\">");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Description:</label>");
                out.println(
                                "        <textarea id=\"ddCurrentProjectDescription\" name=\"description\" class=\"dd-form-textarea\" rows=\"4\">"
                                                + escapeHtml(safe(project.getDescription())) + "</textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Current Focus:</label>");
                out.println(
                                "        <textarea id=\"ddCurrentProjectCurrentFocusText\" name=\"currentFocusText\" class=\"dd-form-textarea\" rows=\"3\">"
                                                + escapeHtml(safe(project.getCurrentFocusText())) + "</textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Project Outcome:</label>");
                out.println(
                                "        <textarea id=\"ddCurrentProjectOutcomeText\" name=\"outcomeText\" class=\"dd-form-textarea\" rows=\"4\">"
                                                + escapeHtml(safe(project.getOutcomeText())) + "</textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Success Criteria:</label>");
                out.println(
                                "        <textarea id=\"ddCurrentProjectSuccessCriteriaText\" name=\"successCriteriaText\" class=\"dd-form-textarea\" rows=\"5\">"
                                                + escapeHtml(safe(project.getSuccessCriteriaText())) + "</textarea>");
                out.println("        <div class=\"dd-subtle\">Enter one success criterion per line.</div>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Status:</label>");
                out.println("        <select id=\"ddCurrentProjectStatus\" name=\"projectStatus\" class=\"dd-form-input\">");
                String selectedProjectStatus = project.getProjectStatusEnum().getDatabaseValue();
                for (ProjectStatus status : ProjectStatus.values()) {
                        String value = status.getDatabaseValue();
                        String selected = value.equalsIgnoreCase(selectedProjectStatus) ? " selected" : "";
                        out.println("          <option value=\"" + escapeHtml(value) + "\"" + selected + ">"
                                        + escapeHtml(value) + "</option>");
                }
                out.println("        </select>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Bill Code:</label>");
                out.println("        <select id=\"ddCurrentProjectBillCode\" name=\"billCode\" class=\"dd-form-input\">");
                out.println("          <option value=\"\">(none)</option>");
                Integer workspaceId = appReq.getActiveWorkspaceId();
                if (workspaceId == null && webUser != null) {
                        workspaceId = org.openimmunizationsoftware.pt.WorkspaceRegistry
                                        .getWorkspaceIdForWebUserId(webUser.getWebUserId());
                }
                Query billCodeQuery = dataSession.createQuery(
                                "from BillCode where workspaceId = :workspaceId and visible = 'Y' order by billLabel");
                billCodeQuery.setParameter("workspaceId", workspaceId);
                @SuppressWarnings("unchecked")
                List<BillCode> billCodeList = billCodeQuery.list();
                for (BillCode billCode : billCodeList) {
                        String selected = billCode.getBillCode() != null
                                        && billCode.getBillCode().equals(project.getBillCode())
                                                        ? " selected"
                                                        : "";
                        out.println("          <option value=\"" + escapeHtml(safe(billCode.getBillCode())) + "\""
                                        + selected
                                        + ">" + escapeHtml(billCode.getBillLabel()) + "</option>");
                }
                out.println("        </select>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Update Every:</label>");
                out.println("        <select id=\"ddCurrentProjectUpdateEvery\" name=\"updateEvery\" class=\"dd-form-input\">");
                out.println("          <option value=\"0\">none</option>");
                boolean selectedInterval = false;
                if (updateEvery == 0) {
                        selectedInterval = true;
                }
                for (ReviewInterval interval : ReviewInterval.values()) {
                        boolean selected = !selectedInterval && updateEvery > 0 && updateEvery <= interval.getDays();
                        out.println("          <option value=\"" + interval.getDays() + "\""
                                        + (selected ? " selected" : "")
                                        + ">" + escapeHtml(interval.getDescription()) + "</option>");
                        if (selected) {
                                selectedInterval = true;
                        }
                }
                out.println("        </select>");
                out.println("      </div>");

                out.println("      <div class=\"dd-form-actions\">");
                out.println(
                                "        <button id=\"ddCurrentProjectSubmitBtn\" type=\"submit\" class=\"dd-btn dd-btn-primary\">Save Project</button>");
                out.println(
                                "        <button type=\"button\" class=\"dd-btn dd-btn-secondary\" onclick=\"ddCloseCurrentProjectEditModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("  var ddCurrentProjectDefaults = {");
                out.println("    projectId: '" + project.getProjectId() + "',");
                out.println("    projectName: '" + escapeJsString(project.getProjectName()) + "',");
                out.println("    projectHandle: '" + escapeJsString(safe(project.getProjectHandle())) + "',");
                out.println("    projectTagIds: '" + escapeJsString(joinIntegerList(selectedProjectTagIds)) + "',");
                out.println("    priorityLevel: '" + project.getPriorityLevel() + "',");
                out.println("    projectIcon: '" + escapeJsString(safe(project.getProjectIcon())) + "',");
                out.println("    description: '" + escapeJsString(safe(project.getDescription())) + "',");
                out.println("    currentFocusText: '" + escapeJsString(safe(project.getCurrentFocusText())) + "',");
                out.println("    outcomeText: '" + escapeJsString(safe(project.getOutcomeText())) + "',");
                out.println(
                                "    successCriteriaText: '" + escapeJsString(safe(project.getSuccessCriteriaText()))
                                                + "',");
                out.println("    projectStatus: '" + escapeJsString(safe(selectedProjectStatus)) + "',");
                out.println("    billCode: '" + escapeJsString(safe(project.getBillCode())) + "',");
                out.println("    updateEvery: '" + updateEvery + "'");
                out.println("  };");
                out.println("  function ddSetCurrentProjectFormMode(isCreate) {");
                out.println("    var actionField = document.getElementById('ddCurrentProjectFormAction');");
                out.println("    var projectIdField = document.getElementById('ddCurrentProjectId');");
                out.println("    var title = document.getElementById('ddCurrentProjectModalTitle');");
                out.println("    var submitBtn = document.getElementById('ddCurrentProjectSubmitBtn');");
                out.println("    if (actionField) { actionField.value = isCreate ? 'saveProjectCreate' : 'saveProjectEdit'; }");
                out.println(
                                "    if (projectIdField) { projectIdField.value = isCreate ? '' : ddCurrentProjectDefaults.projectId; }");
                out.println("    if (title) { title.textContent = isCreate ? 'Add Project' : 'Edit Project'; }");
                out.println("    if (submitBtn) { submitBtn.textContent = isCreate ? 'Add Project' : 'Save Project'; }");
                out.println("  }");
                out.println("  function ddFillCurrentProjectFormFromDefaults() {");
                out.println("    var form = document.getElementById('ddCurrentProjectEditForm');");
                out.println("    if (!form) { return; }");
                out.println(
                                "    document.getElementById('ddCurrentProjectName').value = ddCurrentProjectDefaults.projectName;");
                out.println(
                                "    document.getElementById('ddCurrentProjectHandle').value = ddCurrentProjectDefaults.projectHandle;");
                out.println(
                                "    ddSetMultiSelectValues('ddCurrentProjectTags', ddCurrentProjectDefaults.projectTagIds);");
                out.println(
                                "    document.getElementById('ddCurrentProjectPriority').value = ddCurrentProjectDefaults.priorityLevel;");
                out.println(
                                "    document.getElementById('ddCurrentProjectIcon').value = ddCurrentProjectDefaults.projectIcon;");
                out.println(
                                "    document.getElementById('ddCurrentProjectDescription').value = ddCurrentProjectDefaults.description;");
                out.println(
                                "    document.getElementById('ddCurrentProjectCurrentFocusText').value = ddCurrentProjectDefaults.currentFocusText;");
                out.println(
                                "    document.getElementById('ddCurrentProjectOutcomeText').value = ddCurrentProjectDefaults.outcomeText;");
                out.println(
                                "    document.getElementById('ddCurrentProjectSuccessCriteriaText').value = ddCurrentProjectDefaults.successCriteriaText;");
                out.println("    document.getElementById('ddCurrentProjectStatus').value = ddCurrentProjectDefaults.projectStatus;");
                out.println(
                                "    document.getElementById('ddCurrentProjectBillCode').value = ddCurrentProjectDefaults.billCode;");
                out.println(
                                "    document.getElementById('ddCurrentProjectUpdateEvery').value = ddCurrentProjectDefaults.updateEvery;");
                out.println("  }");
                out.println("  function ddClearCurrentProjectFormForCreate() {");
                out.println("    var form = document.getElementById('ddCurrentProjectEditForm');");
                out.println("    if (!form) { return; }");
                out.println("    form.reset();");
                out.println("    var billCode = document.getElementById('ddCurrentProjectBillCode');");
                out.println("    if (billCode) { billCode.value = ''; }");
                out.println("    var updateEvery = document.getElementById('ddCurrentProjectUpdateEvery');");
                out.println("    if (updateEvery) { updateEvery.value = '0'; }");
                out.println("    var tags = document.getElementById('ddCurrentProjectTags');");
                out.println("    if (tags) { for (var i=0; i<tags.options.length; i++) { tags.options[i].selected = false; } }");
                out.println("  }");
                out.println("  function ddSetMultiSelectValues(id, csvValues) {");
                out.println("    var select = document.getElementById(id);");
                out.println("    if (!select) { return; }");
                out.println("    var selected = {}; ");
                out.println("    if (csvValues) { var parts = csvValues.split(','); for (var i=0;i<parts.length;i++) { var v = parts[i].trim(); if (v.length > 0) { selected[v] = true; } } }");
                out.println("    for (var j=0; j<select.options.length; j++) { var option = select.options[j]; option.selected = !!selected[option.value]; }");
                out.println("  }");
                out.println("  function ddOpenCurrentProjectEditModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    ddFillCurrentProjectFormFromDefaults();");
                out.println("    ddSetCurrentProjectFormMode(false);");
                out.println("    var modal = document.getElementById('ddCurrentProjectEditModal');");
                out.println("    if (modal) { modal.classList.add('dd-modal-open'); }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddOpenCurrentProjectCreateModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    ddClearCurrentProjectFormForCreate();");
                out.println("    ddSetCurrentProjectFormMode(true);");
                out.println("    var modal = document.getElementById('ddCurrentProjectEditModal');");
                out.println("    if (modal) { modal.classList.add('dd-modal-open'); }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddCloseCurrentProjectEditModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddCurrentProjectEditModal');");
                out.println("    if (modal) { modal.classList.remove('dd-modal-open'); }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddSubmitCurrentProjectEditForm(evt) {");
                out.println("    evt.preventDefault();");
                out.println("    var form = document.getElementById('ddCurrentProjectEditForm');");
                out.println("    if (!form) { return false; }");
                out.println("    var formData = new URLSearchParams(new FormData(form));");
                out.println(
                                "    fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(response => response.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) {");
                out.println("          ddCloseCurrentProjectEditModal();");
                out.println("          window.location.reload();");
                out.println("        } else {");
                out.println("          alert((data && data.message) ? data.message : 'Unable to save project');");
                out.println("          form.reset();");
                out.println("          ddCloseCurrentProjectEditModal();");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(() => {");
                out.println("        alert('Unable to save project');");
                out.println("        form.reset();");
                out.println("        ddCloseCurrentProjectEditModal();");
                out.println("      });");
                out.println("    return false;");
                out.println("  }");
                out.println("</script>");
        }

        private void printOpenIssuesSection(PrintWriter out, AppReq appReq,
                        DashboardNowColumnModel nowColumnModel) {
                int projectId = nowColumnModel.getCurrentProject().getProjectId();
                List<DashboardNowColumnModel.OpenIssueItem> issues = nowColumnModel.getOpenIssues();

                out.println("  <h3 class=\"dd-backlog-section-title\">BLOCKERS</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table dd-issues-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-issues-col-type\">Type</th>");
                out.println("      <th class=\"dd-issues-col-text\">Text</th>");
                out.println("      <th class=\"dd-issues-col-date\">Created</th>");
                out.println("    </tr>");
                if (!issues.isEmpty()) {
                        for (DashboardNowColumnModel.OpenIssueItem issue : issues) {
                                out.println("    <tr class=\"dd-issue-row\" onclick=\"ddOpenEditIssueModal(event, "
                                                + issue.getProjectIssueId() + ", '"
                                                + escapeJsString(issue.getIssueText()) + "', '"
                                                + issue.getIssueTypeValue() + "')\">");
                                out.println("      <td class=\"dd-issues-col-type\">" + issue.getIssueTypeEmoji()
                                                + "</td>");
                                out.println("      <td class=\"dd-issues-col-text\">" + escapeHtml(issue.getIssueText())
                                                + "</td>");
                                out.println("      <td class=\"dd-issues-col-date\">"
                                                + escapeHtml(issue.getCreatedDisplay()) + "</td>");
                                out.println("    </tr>");
                        }
                }
                out.println("    <tr class=\"dd-issue-row\" onclick=\"ddOpenAddIssueModal(event)\">");
                out.println("      <td colspan=\"3\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\""
                                + " onclick=\"ddOpenAddIssueModal(event)\">Add Issue</a></td>");
                out.println("    </tr>");
                out.println("  </table>");

                // Add Issue modal
                out.println("<div id=\"ddAddIssueModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseAddIssueModal(event)\">");
                out.println("  <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Add Issue</h3>");
                out.println("      <button class=\"dd-modal-close\" onclick=\"ddCloseAddIssueModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div style=\"padding: 16px;\">");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Issue:</label>");
                out.println("        <textarea id=\"ddAddIssueText\" rows=\"3\" class=\"dd-form-textarea\""
                                + " placeholder=\"Describe the issue...\"></textarea>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Type:</label>");
                out.println("        <select id=\"ddAddIssueType\" class=\"dd-form-input\">");
                out.println("          <option value=\"UNKNOWN\">❓ Unknown</option>");
                out.println("          <option value=\"BLOCKER\">⛔ Blocker</option>");
                out.println("          <option value=\"NOTE\">📝 Note</option>");
                out.println("        </select>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-actions\">");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-primary\""
                                + " onclick=\"ddSubmitAddIssue(event, " + projectId + ")\">Save</button>");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-secondary\""
                                + " onclick=\"ddCloseAddIssueModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                // Edit Issue modal
                out.println("<div id=\"ddEditIssueModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseEditIssueModal(event)\">");
                out.println("  <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Edit Issue</h3>");
                out.println("      <button class=\"dd-modal-close\" onclick=\"ddCloseEditIssueModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div style=\"padding: 16px;\">");
                out.println("      <input type=\"hidden\" id=\"ddEditIssueId\" value=\"\">");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Issue:</label>");
                out.println("        <textarea id=\"ddEditIssueText\" rows=\"3\" class=\"dd-form-textarea\"></textarea>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Type:</label>");
                out.println("        <select id=\"ddEditIssueType\" class=\"dd-form-input\">");
                out.println("          <option value=\"UNKNOWN\">❓ Unknown</option>");
                out.println("          <option value=\"BLOCKER\">⛔ Blocker</option>");
                out.println("          <option value=\"NOTE\">📝 Note</option>");
                out.println("        </select>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">");
                out.println("          <input type=\"checkbox\" id=\"ddEditIssueResolved\"> Mark as Resolved");
                out.println("        </label>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-actions\">");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-primary\""
                                + " onclick=\"ddSubmitEditIssue(event)\">Save</button>");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-secondary\""
                                + " onclick=\"ddCloseEditIssueModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("  function ddOpenAddIssueModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddAddIssueModal');");
                out.println("    var txt = document.getElementById('ddAddIssueText');");
                out.println("    var sel = document.getElementById('ddAddIssueType');");
                out.println("    if (txt) txt.value = '';");
                out.println("    if (sel) sel.value = 'UNKNOWN';");
                out.println("    if (modal) modal.classList.add('dd-modal-open');");
                out.println("  }");
                out.println("  function ddCloseAddIssueModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddAddIssueModal');");
                out.println("    if (modal) modal.classList.remove('dd-modal-open');");
                out.println("  }");
                out.println("  function ddSubmitAddIssue(evt, projectId) {");
                out.println("    if (evt) evt.preventDefault();");
                out.println("    var issueText = document.getElementById('ddAddIssueText').value.trim();");
                out.println("    var issueType = document.getElementById('ddAddIssueType').value;");
                out.println("    if (!issueText) { alert('Issue text is required.'); return; }");
                out.println("    if (!issueType) { alert('Issue type is required.'); return; }");
                out.println("    var body = 'action=addIssue&projectId=' + encodeURIComponent(projectId)");
                out.println("      + '&issueText=' + encodeURIComponent(issueText)");
                out.println("      + '&issueType=' + encodeURIComponent(issueType);");
                out.println("    fetch('" + dashboardPath + "', { method: 'POST',");
                out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("      body: body })");
                out.println("      .then(r => r.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) { ddCloseAddIssueModal(); window.location.reload(); }");
                out.println("        else { alert((data && data.message) ? data.message : 'Unable to save issue.'); }");
                out.println("      })");
                out.println("      .catch(() => alert('Unable to save issue.'));");
                out.println("  }");
                out.println("  function ddOpenEditIssueModal(evt, issueId, issueText, issueType) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddEditIssueModal');");
                out.println("    document.getElementById('ddEditIssueId').value = issueId;");
                out.println("    document.getElementById('ddEditIssueText').value = issueText;");
                out.println("    document.getElementById('ddEditIssueType').value = issueType;");
                out.println("    document.getElementById('ddEditIssueResolved').checked = false;");
                out.println("    if (modal) modal.classList.add('dd-modal-open');");
                out.println("  }");
                out.println("  function ddCloseEditIssueModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddEditIssueModal');");
                out.println("    if (modal) modal.classList.remove('dd-modal-open');");
                out.println("  }");
                out.println("  function ddSubmitEditIssue(evt) {");
                out.println("    if (evt) evt.preventDefault();");
                out.println("    var issueId   = document.getElementById('ddEditIssueId').value;");
                out.println("    var issueText = document.getElementById('ddEditIssueText').value.trim();");
                out.println("    var issueType = document.getElementById('ddEditIssueType').value;");
                out.println("    var resolved  = document.getElementById('ddEditIssueResolved').checked ? '1' : '0';");
                out.println("    if (!issueText) { alert('Issue text is required.'); return; }");
                out.println("    if (!issueType) { alert('Issue type is required.'); return; }");
                out.println("    var body = 'action=editIssue&projectIssueId=' + encodeURIComponent(issueId)");
                out.println("      + '&issueText=' + encodeURIComponent(issueText)");
                out.println("      + '&issueType=' + encodeURIComponent(issueType)");
                out.println("      + '&resolved=' + encodeURIComponent(resolved);");
                out.println("    fetch('" + dashboardPath + "', { method: 'POST',");
                out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("      body: body })");
                out.println("      .then(r => r.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) { ddCloseEditIssueModal(); window.location.reload(); }");
                out.println("        else { alert((data && data.message) ? data.message : 'Unable to update issue.'); }");
                out.println("      })");
                out.println("      .catch(() => alert('Unable to update issue.'));");
                out.println("  }");
                out.println("</script>");
        }

        private void printAiThoughtsSection(PrintWriter out, AppReq appReq,
                        DashboardNowColumnModel nowColumnModel) {
                int projectId = nowColumnModel.getCurrentProject().getProjectId();
                List<DashboardNowColumnModel.AiThoughtItem> aiThoughts = nowColumnModel.getAiThoughts();

                out.println("  <table class=\"dd-today-table dd-backlog-table dd-issues-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-issues-col-text\">Note</th>");
                out.println("      <th class=\"dd-issues-col-date\">Source</th>");
                out.println("      <th class=\"dd-issues-col-date\">Updated</th>");
                out.println("    </tr>");
                if (!aiThoughts.isEmpty()) {
                        for (DashboardNowColumnModel.AiThoughtItem thought : aiThoughts) {
                                out.println("    <tr class=\"dd-issue-row\" onclick=\"ddOpenEditAiThoughtModal(event, "
                                                + thought.getNoteId() + ", '"
                                                + escapeJsString(thought.getNoteText()) + "')\">");
                                out.println("      <td class=\"dd-issues-col-text\">" + escapeHtml(thought.getNoteText())
                                                + "</td>");
                                out.println("      <td class=\"dd-issues-col-date\">" + escapeHtml(thought.getSource())
                                                + "</td>");
                                out.println("      <td class=\"dd-issues-col-date\">"
                                                + escapeHtml(thought.getUpdatedDisplay()) + "</td>");
                                out.println("    </tr>");
                        }
                }
                out.println("    <tr class=\"dd-issue-row\" onclick=\"ddOpenAddAiThoughtModal(event)\">");
                out.println("      <td colspan=\"3\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\""
                                + " onclick=\"ddOpenAddAiThoughtModal(event)\">Add AI Thought</a></td>");
                out.println("    </tr>");
                out.println("  </table>");

                // Add AI Thought modal
                out.println("<div id=\"ddAddAiThoughtModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseAddAiThoughtModal(event)\">");
                out.println("  <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Add AI Thought</h3>");
                out.println("      <button class=\"dd-modal-close\" onclick=\"ddCloseAddAiThoughtModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div style=\"padding: 16px;\">");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Note:</label>");
                out.println("        <textarea id=\"ddAddAiThoughtText\" rows=\"3\" class=\"dd-form-textarea\""
                                + " placeholder=\"An observation, question, or idea to remember...\"></textarea>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-actions\">");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-primary\""
                                + " onclick=\"ddSubmitAddAiThought(event, " + projectId + ")\">Save</button>");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-secondary\""
                                + " onclick=\"ddCloseAddAiThoughtModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                // Edit/Delete AI Thought modal
                out.println("<div id=\"ddEditAiThoughtModal\" class=\"dd-modal-overlay\" onclick=\"ddCloseEditAiThoughtModal(event)\">");
                out.println("  <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Edit AI Thought</h3>");
                out.println("      <button class=\"dd-modal-close\" onclick=\"ddCloseEditAiThoughtModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div style=\"padding: 16px;\">");
                out.println("      <input type=\"hidden\" id=\"ddEditAiThoughtId\" value=\"\">");
                out.println("      <div class=\"dd-form-field\">");
                out.println("        <label class=\"dd-form-label\">Note:</label>");
                out.println("        <textarea id=\"ddEditAiThoughtText\" rows=\"3\" class=\"dd-form-textarea\"></textarea>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-actions\">");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-primary\""
                                + " onclick=\"ddSubmitEditAiThought(event)\">Save</button>");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-danger\""
                                + " onclick=\"ddSubmitDeleteAiThought(event)\">Delete</button>");
                out.println("        <button type=\"button\" class=\"dd-btn dd-btn-secondary\""
                                + " onclick=\"ddCloseEditAiThoughtModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("  function ddOpenAddAiThoughtModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddAddAiThoughtModal');");
                out.println("    var txt = document.getElementById('ddAddAiThoughtText');");
                out.println("    if (txt) txt.value = '';");
                out.println("    if (modal) modal.classList.add('dd-modal-open');");
                out.println("  }");
                out.println("  function ddCloseAddAiThoughtModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddAddAiThoughtModal');");
                out.println("    if (modal) modal.classList.remove('dd-modal-open');");
                out.println("  }");
                out.println("  function ddSubmitAddAiThought(evt, projectId) {");
                out.println("    if (evt) evt.preventDefault();");
                out.println("    var noteText = document.getElementById('ddAddAiThoughtText').value.trim();");
                out.println("    if (!noteText) { alert('Note text is required.'); return; }");
                out.println("    var body = 'action=addAiThought&projectId=' + encodeURIComponent(projectId)");
                out.println("      + '&noteText=' + encodeURIComponent(noteText);");
                out.println("    fetch('" + dashboardPath + "', { method: 'POST',");
                out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("      body: body })");
                out.println("      .then(r => r.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) { ddCloseAddAiThoughtModal(); window.location.reload(); }");
                out.println("        else { alert((data && data.message) ? data.message : 'Unable to save note.'); }");
                out.println("      })");
                out.println("      .catch(() => alert('Unable to save note.'));");
                out.println("  }");
                out.println("  function ddOpenEditAiThoughtModal(evt, noteId, noteText) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddEditAiThoughtModal');");
                out.println("    document.getElementById('ddEditAiThoughtId').value = noteId;");
                out.println("    document.getElementById('ddEditAiThoughtText').value = noteText;");
                out.println("    if (modal) modal.classList.add('dd-modal-open');");
                out.println("  }");
                out.println("  function ddCloseEditAiThoughtModal(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById('ddEditAiThoughtModal');");
                out.println("    if (modal) modal.classList.remove('dd-modal-open');");
                out.println("  }");
                out.println("  function ddSubmitEditAiThought(evt) {");
                out.println("    if (evt) evt.preventDefault();");
                out.println("    var noteId   = document.getElementById('ddEditAiThoughtId').value;");
                out.println("    var noteText = document.getElementById('ddEditAiThoughtText').value.trim();");
                out.println("    if (!noteText) { alert('Note text is required.'); return; }");
                out.println("    var body = 'action=editAiThought&noteId=' + encodeURIComponent(noteId)");
                out.println("      + '&noteText=' + encodeURIComponent(noteText);");
                out.println("    fetch('" + dashboardPath + "', { method: 'POST',");
                out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("      body: body })");
                out.println("      .then(r => r.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) { ddCloseEditAiThoughtModal(); window.location.reload(); }");
                out.println("        else { alert((data && data.message) ? data.message : 'Unable to update note.'); }");
                out.println("      })");
                out.println("      .catch(() => alert('Unable to update note.'));");
                out.println("  }");
                out.println("  function ddSubmitDeleteAiThought(evt) {");
                out.println("    if (evt) evt.preventDefault();");
                out.println("    if (!confirm('Delete this AI thought?')) { return; }");
                out.println("    var noteId = document.getElementById('ddEditAiThoughtId').value;");
                out.println("    var body = 'action=deleteAiThought&noteId=' + encodeURIComponent(noteId);");
                out.println("    fetch('" + dashboardPath + "', { method: 'POST',");
                out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },");
                out.println("      body: body })");
                out.println("      .then(r => r.json())");
                out.println("      .then(data => {");
                out.println("        if (data && data.success) { ddCloseEditAiThoughtModal(); window.location.reload(); }");
                out.println("        else { alert((data && data.message) ? data.message : 'Unable to delete note.'); }");
                out.println("      })");
                out.println("      .catch(() => alert('Unable to delete note.'));");
                out.println("  }");
                out.println("</script>");
        }

        private void printProjectHealthSection(PrintWriter out,
                        DashboardNowColumnModel.ProjectHealthSection healthSection) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Project Health</h3>");
                if (!healthSection.getLinkedSharedProjects().isEmpty()) {
                        out.println("  <div class=\"dd-health-meta\">");
                        out.println("    <div class=\"dd-health-meta-row\"><strong>Shared Project Context:</strong></div>");
                        for (DashboardNowColumnModel.LinkedProjectItem item : healthSection.getLinkedSharedProjects()) {
                                out.println("    <div class=\"dd-health-meta-row\"><strong>Project:</strong> "
                                                + escapeHtml(item.getProjectName()) + "</div>");
                                if (item.getProjectStatus() != null && item.getProjectStatus().trim().length() > 0) {
                                        out.println("    <div class=\"dd-health-meta-row\"><strong>Status:</strong> "
                                                        + escapeHtml(item.getProjectStatus()) + "</div>");
                                }
                                if (item.getDescription() != null && item.getDescription().trim().length() > 0) {
                                        out.println("    <div class=\"dd-health-meta-row\"><strong>Description:</strong> "
                                                        + escapeHtml(item.getDescription()) + "</div>");
                                }
                        }
                        out.println("  </div>");
                }
                out.println("  <div class=\"dd-health-meta\">");
                out.println("    <div class=\"dd-health-meta-row\">"
                                + escapeHtml(healthSection.getDescription()) + "</div>");
                out.println("    <div class=\"dd-health-meta-row\"><strong>Outcome:</strong> "
                                + escapeHtml(healthSection.getOutcome()) + "</div>");
                out.println("    <div class=\"dd-health-meta-row\"><strong>Success Criteria:</strong></div>");
                if (healthSection.getSuccessCriteriaItems().isEmpty()) {
                        out.println("    <p class=\"dd-subtle dd-backlog-empty\">No success criteria recorded.</p>");
                } else {
                        out.println("    <ul class=\"dd-health-success-list\">");
                        for (String item : healthSection.getSuccessCriteriaItems()) {
                                out.println("      <li>" + escapeHtml(item) + "</li>");
                        }
                        out.println("    </ul>");
                }
                out.println("  </div>");

                out.println("  <h3 class=\"dd-backlog-section-title\">Project Health Issues</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-date\">Severity</th>");
                out.println("      <th class=\"dd-backlog-col-desc\">Issue</th>");
                out.println("      <th class=\"dd-backlog-col-desc\">Detail</th>");
                out.println("    </tr>");
                if (healthSection.getIssues().isEmpty()) {
                        out.println("    <tr><td colspan=\"3\" class=\"dd-subtle\">No health issues available.</td></tr>");
                } else {
                        for (DashboardNowColumnModel.ProjectHealthIssueItem issue : healthSection.getIssues()) {
                                String severityClass = "dd-health-issue-info";
                                if ("CRITICAL".equals(issue.getSeverity())) {
                                        severityClass = "dd-health-issue-critical";
                                } else if ("WARNING".equals(issue.getSeverity())) {
                                        severityClass = "dd-health-issue-warning";
                                }
                                out.println("    <tr>");
                                out.println("      <td class=\"dd-backlog-col-date " + severityClass + "\">"
                                                + escapeHtml(issue.getSeverity()) + "</td>");
                                out.println("      <td class=\"dd-backlog-col-desc\">" + escapeHtml(issue.getTitle())
                                                + "</td>");
                                out.println("      <td class=\"dd-backlog-col-desc\">" + escapeHtml(issue.getDetail())
                                                + "</td>");
                                out.println("    </tr>");
                        }
                }
                out.println("  </table>");
        }

        private String joinLinkedProjectNames(List<DashboardNowColumnModel.LinkedProjectItem> linkedProjects) {
                StringBuilder builder = new StringBuilder();
                for (DashboardNowColumnModel.LinkedProjectItem linkedProject : linkedProjects) {
                        if (linkedProject == null || safe(linkedProject.getProjectName()).length() == 0) {
                                continue;
                        }
                        if (builder.length() > 0) {
                                builder.append(", ");
                        }
                        builder.append(linkedProject.getProjectName());
                }
                return builder.toString();
        }

        private void printBacklogProposals(PrintWriter out,
                        List<DashboardNowColumnModel.ProposalActionItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Proposals</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No proposals available.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-date\">Date</th>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Type</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Estimate</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.ProposalActionItem item : items) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getDateLabel())
                                        + "</td>");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + item.getDescriptionHtml() + "</a></td>");
                        out.println("      <td class=\"dd-backlog-col-date\">"
                                        + escapeHtml(item.getActionTypeLabel()) + "</td>");
                        out.println("      <td class=\"dd-backlog-col-date\">"
                                        + escapeHtml(item.getEstimateDisplay()) + "</td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogNarrative(PrintWriter out,
                        List<DashboardNowColumnModel.NarrativeItem> items, int totalCount) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Narrative</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No narratives available.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-date\">Date</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Author</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Verb</th>");
                out.println("      <th class=\"dd-narrative-col-text\">Text</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.NarrativeItem item : items) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getDateLabel())
                                        + "</td>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getAuthorLabel())
                                        + "</td>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getVerbLabel())
                                        + "</td>");
                        out.println("      <td class=\"dd-narrative-col-text\">" + escapeHtml(item.getText())
                                        + "</td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
                if (totalCount > items.size()) {
                        out.println("  <p class=\"dd-subtle\">Showing " + items.size() + " of " + totalCount
                                        + " narratives.</p>");
                }
        }

        private void printBacklogScheduled(PrintWriter out,
                        List<DashboardNowColumnModel.ScheduledActionItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Scheduled Actions</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No scheduled actions.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Date</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.ScheduledActionItem item : items) {
                        String rowClass = item.isCurrentSelection() ? "dd-backlog-row-current" : "";
                        out.println("    <tr" + (rowClass.length() > 0 ? " class=\"" + rowClass + "\"" : "") + ">");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + item.getDescriptionHtml() + "</a></td>");
                        out.println(
                                        "      <td class=\"dd-backlog-col-date\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenActionModal('rescheduleModal',"
                                                        + item.getActionNextId() + ",event)\">"
                                                        + escapeHtml(item.getDateLabel()) + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogUnscheduled(PrintWriter out,
                        List<DashboardNowColumnModel.UnscheduledActionItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Un-Scheduled Actions</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No un-scheduled actions.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.UnscheduledActionItem item : items) {
                        String rowClass = item.isCurrentSelection() ? "dd-backlog-row-current" : "";
                        out.println("    <tr" + (rowClass.length() > 0 ? " class=\"" + rowClass + "\"" : "") + ">");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + item.getDescriptionHtml() + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogIdeas(PrintWriter out,
                        List<DashboardNowColumnModel.UnscheduledActionItem> items) {
                if (items.isEmpty()) {
                        return;
                }
                out.println("  <h3 class=\"dd-backlog-section-title\">Ideas</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.UnscheduledActionItem item : items) {
                        String rowClass = item.isCurrentSelection() ? "dd-backlog-row-current" : "";
                        out.println("    <tr" + (rowClass.length() > 0 ? " class=\"" + rowClass + "\"" : "") + ">");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + item.getDescriptionHtml() + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogTemplated(PrintWriter out,
                        List<DashboardNowColumnModel.TemplatedActionItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Templated Actions</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No templated actions.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.TemplatedActionItem item : items) {
                        out.println("    <tr>");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + item.getDescriptionHtml() + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogRecentCompleted(PrintWriter out,
                        List<DashboardNowColumnModel.RecentCompletedItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Recent Completed Actions</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No completed actions in the last 90 days.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">What Happened</th>");
                out.println("      <th class=\"dd-backlog-col-date\">Date</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.RecentCompletedItem item : items) {
                        out.println("    <tr>");
                        out.println(
                                        "      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                        + item.getActionNextId() + ", event)\">"
                                                        + escapeHtml(item.getWhatHappened())
                                                        + "</a></td>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getDateLabel())
                                        + "</td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printBacklogTakenActions(PrintWriter out,
                        List<DashboardNowColumnModel.TakenActionItem> items) {
                out.println("  <h3 class=\"dd-backlog-section-title\">Taken Actions</h3>");
                if (items.isEmpty()) {
                        out.println("  <p class=\"dd-subtle dd-backlog-empty\">No taken actions in the last 90 days.</p>");
                        return;
                }
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-date\">Date</th>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("      <th class=\"dd-backlog-col-who\">Who</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.TakenActionItem item : items) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-date\">" + escapeHtml(item.getDateLabel())
                                        + "</td>");
                        out.println("      <td class=\"dd-backlog-col-desc\">" + escapeHtml(item.getDescription())
                                        + "</td>");
                        out.println("      <td class=\"dd-backlog-col-who\">" + escapeHtml(item.getWhoLabel())
                                        + "</td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printLeftScheduledToday(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                List<DashboardNowColumnModel.ScheduledActionItem> todayItems = new ArrayList<DashboardNowColumnModel.ScheduledActionItem>();
                for (DashboardNowColumnModel.ScheduledActionItem item : nowColumnModel.getScheduledActions()) {
                        if (item.isToday()) {
                                todayItems.add(item);
                        }
                }
                if (todayItems.isEmpty()) {
                        return;
                }
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "SCHEDULED TODAY");
                out.println("  <h3 class=\"dd-backlog-section-title\">Scheduled Today</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.ScheduledActionItem item : todayItems) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                        + item.getActionNextId() + ", event)\">" + item.getDescriptionHtml()
                                        + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
                out.println("</div>");
        }

        private void printLeftUnscheduledActions(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                if (nowColumnModel.getUnscheduledActions().isEmpty()) {
                        return;
                }
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "UNSCHEDULED ACTIONS");
                out.println("  <h3 class=\"dd-backlog-section-title\">Un-Scheduled Actions</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.UnscheduledActionItem item : nowColumnModel.getUnscheduledActions()) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                        + item.getActionNextId() + ", event)\">" + item.getDescriptionHtml()
                                        + "</a></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
                out.println("</div>");
        }

        private void printLeftTakenToday(PrintWriter out, DashboardNowColumnModel nowColumnModel) {
                if (nowColumnModel.getTakenToday().isEmpty()) {
                        return;
                }
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "TAKEN TODAY");
                out.println("  <h3 class=\"dd-backlog-section-title\">Action Taken Today</h3>");
                out.println("  <table class=\"dd-today-table dd-backlog-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-backlog-col-desc\">Description</th>");
                out.println("      <th class=\"dd-backlog-col-who\">Who</th>");
                out.println("    </tr>");
                for (DashboardNowColumnModel.TakenActionItem item : nowColumnModel.getTakenToday()) {
                        out.println("    <tr>");
                        out.println("      <td class=\"dd-backlog-col-desc\">" + escapeHtml(item.getDescription())
                                        + "</td>");
                        out.println("      <td class=\"dd-backlog-col-who\">" + escapeHtml(item.getWhoLabel())
                                        + "</td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
                out.println("</div>");
        }

        private void printTodayColumn(PrintWriter out, DashboardTodayColumnModel todayColumnModel, AppReq appReq) {
                if (shouldRenderWorkdayReviewAtTop(todayColumnModel)) {
                        printWorkdayReviewSection(out, todayColumnModel);
                }

                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "TODAY CHIPS");

                List<TodaySectionRenderModel> sections = buildTodaySections(todayColumnModel);
                String selectedTodaySectionId = resolveSelectedTodaySectionId(appReq, sections);
                boolean filteredView = selectedTodaySectionId.length() > 0;
                out.println("  <div class=\"dd-today-chips\">");
                for (TodaySectionRenderModel section : sections) {
                        String chipClass = "dd-today-chip"
                                        + (section.getItems().isEmpty() ? " dd-today-chip-empty" : "");
                        if (shouldApplyTodayChipAlert(section.getId(), section.getItems().size())) {
                                chipClass += " dd-today-chip-alert";
                        }
                        if (section.getItems().isEmpty()) {
                                out.println("    <span class=\"" + chipClass + "\">");
                                out.println("      <span>" + escapeHtml(section.getTitle()) + "</span>");
                                out.println("      <span class=\"dd-today-chip-count\">" + section.getItems().size()
                                                + "</span>");
                                out.println("    </span>");
                        } else {
                                String chipLink = dashboardPath + "?" + TODAY_SECTION_PARAM + "="
                                                + escapeHtml(section.getId());
                                out.println("    <a class=\"" + chipClass + "\" href=\"" + chipLink + "\">");
                                out.println("      <span>" + escapeHtml(section.getTitle()) + "</span>");
                                out.println("      <span class=\"dd-today-chip-count\">" + section.getItems().size()
                                                + "</span>");
                                out.println("    </a>");
                        }
                }
                out.println("  </div>");
                out.println("</div>");

                for (TodaySectionRenderModel section : sections) {
                        if (!section.getItems().isEmpty()) {
                                if (filteredView && !selectedTodaySectionId.equals(section.getId())) {
                                        continue;
                                }
                                boolean completedSection = "completed".equals(section.getId());
                                boolean personalSection = "personal-morning".equals(section.getId())
                                                || "personal-afternoon".equals(section.getId());
                                boolean canReprioritizeSection = canReprioritizeTodaySection(section.getId());
                                out.println("<div id=\"dd-today-section-" + section.getId()
                                                + "\" class=\"dd-today-section dd-panel dd-panel-open\">");
                                printDevLabel(out, "TODAY SECTION " + section.getTitle().toUpperCase());
                                out.println("  <h3 class=\"dd-today-section-title\">" + escapeHtml(section.getTitle())
                                                + "<span class=\"dd-today-section-count\">(" + section.getItems().size()
                                                + ")</span></h3>");
                                out.println("  <div class=\"dd-panel dd-panel-open\">");
                                printDevLabel(out, "TODAY TABLE");
                                out.println("    <table class=\"dd-today-table\">");
                                out.println("      <tr>");
                                out.println("        <th class=\"dd-today-cell-action-main\">Description</th>");
                                out.println("        <th class=\"dd-today-cell-project\">Project</th>");
                                if (personalSection) {
                                        out.println("        <th class=\"dd-today-cell-time-slot\">Time Slot</th>");
                                        out.println("        <th class=\"dd-today-cell-action-placeholder\">Action</th>");
                                } else if (!completedSection) {
                                        out.println("        <th class=\"dd-today-cell-gauge\">Time Gauge</th>");
                                        out.println("        <th class=\"dd-today-cell-time\">Time</th>");
                                        out.println("        <th class=\"dd-today-cell-action-placeholder\">Action</th>");
                                }
                                out.println("      </tr>");
                                for (DashboardTodayColumnModel.TodayActionItemModel item : section.getItems()) {
                                        String todayRowOnclick = " onclick=\"window.location='" + dashboardPath
                                                        + "?action=SelectAction&completingActionNextId="
                                                        + item.getActionNextId() + "'\"";
                                        out.println("      <tr class=\"dd-row-clickable\"" + todayRowOnclick + ">");
                                        out.println("        <td class=\"dd-today-cell-action-main\">"
                                                        + buildBillCodeDotHtml(item)
                                                        + escapeHtml(item.getDescriptionText()) + "</td>");
                                        out.println("        <td class=\"dd-today-cell-project\">"
                                                        + escapeHtml(item.getProjectName())
                                                        + "</td>");
                                        if (personalSection) {
                                                out.println(
                                                                "        <td class=\"dd-today-cell-time-slot\">"
                                                                                + escapeHtml(item.getContextLabel())
                                                                                + "</td>");
                                                printTodayRowActionsCell(out, item.getActionNextId(),
                                                                canReprioritizeSection);
                                        } else if (!completedSection) {
                                                out.println("        <td class=\"dd-today-cell-gauge\">");
                                                timeGaugeRenderer.render(out, buildInlineTodayGauge(item));
                                                out.println("        </td>");
                                                out.println("        <td class=\"dd-today-cell-time\">"
                                                                + formatActualTimeDisplay(item.getActualMinutes())
                                                                + "</td>");
                                                printTodayRowActionsCell(out, item.getActionNextId(),
                                                                canReprioritizeSection);
                                        }
                                        out.println("      </tr>");
                                }
                                out.println("    </table>");
                                if (filteredView) {
                                        out.println(
                                                        "    <p class=\"dd-today-show-all-wrap\"><a class=\"dd-today-show-all-link\" href=\""
                                                                        + dashboardPath + "?"
                                                                        + TODAY_SECTION_PARAM + "=" + TODAY_SECTION_ALL
                                                                        + "\">Show all</a></p>");
                                }
                                out.println("  </div>");
                                out.println("</div>");
                        }
                }

                if (shouldRenderWorkdayReviewAtBottom(todayColumnModel)) {
                        printWorkdayReviewSection(out, todayColumnModel);
                }

                printTodayActionModalScaffolding(out, appReq);
        }

        private boolean shouldRenderWorkdayReviewAtTop(DashboardTodayColumnModel todayColumnModel) {
                DashboardTodayColumnModel.WorkdayReviewModel reviewModel = todayColumnModel.getWorkdayReview();
                return reviewModel != null && reviewModel.isRenderSection() && reviewModel.isTopPriority();
        }

        private boolean shouldRenderWorkdayReviewAtBottom(DashboardTodayColumnModel todayColumnModel) {
                DashboardTodayColumnModel.WorkdayReviewModel reviewModel = todayColumnModel.getWorkdayReview();
                return reviewModel != null && reviewModel.isRenderSection() && !reviewModel.isTopPriority();
        }

        private void printWorkdayReviewSection(PrintWriter out, DashboardTodayColumnModel todayColumnModel) {
                DashboardTodayColumnModel.WorkdayReviewModel reviewModel = todayColumnModel.getWorkdayReview();
                if (reviewModel == null || reviewModel.getProjectItems().isEmpty()) {
                        return;
                }

                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "WORKDAY REVIEW");
                out.println("  <h2>Workday Review</h2>");
                if (reviewModel.isAllReviewed()) {
                        out.println("  <p class=\"dd-workday-review-note\">Today's project review complete.</p>");
                }

                out.println("  <table class=\"dd-workday-review-table\">");
                out.println("    <tr>");
                out.println("      <th class=\"dd-workday-review-col-project\">Project</th>");
                out.println("      <th class=\"dd-workday-review-col-completed\">Completed</th>");
                out.println("      <th class=\"dd-workday-review-col-time\">Time</th>");
                out.println("      <th class=\"dd-workday-review-col-review\">Review</th>");
                out.println("    </tr>");
                for (DashboardTodayColumnModel.WorkdayReviewItemModel item : reviewModel.getProjectItems()) {
                        String buttonClass = "dd-workday-review-trigger"
                                        + (item.isReviewed() ? " dd-workday-review-trigger-reviewed" : "");
                        String indicator = item.isReviewed() ? "&#10004;" : "&#9888;";
                        out.println("    <tr>");
                        out.println(
                                        "      <td class=\"dd-workday-review-col-project\">"
                                                        + escapeHtml(item.getProjectName()) + "</td>");
                        out.println("      <td class=\"dd-workday-review-col-completed\">" + item.getCompletedCount()
                                        + "</td>");
                        out.println(
                                        "      <td class=\"dd-workday-review-col-time\">"
                                                        + escapeHtml(item.getMinutesDisplay()) + "</td>");
                        out.println(
                                        "      <td class=\"dd-workday-review-col-review\" onclick=\"ddOpenWorkdayReviewFromCell(this, event)\">");
                        out.println("        <button type=\"button\" class=\"" + buttonClass + "\""
                                        + " onclick=\"ddOpenWorkdayReviewModal(this, event)\""
                                        + " data-project-id=\"" + item.getProjectId() + "\""
                                        + " data-project-name=\"" + escapeHtml(item.getProjectName()) + "\""
                                        + " data-note=\"" + escapeHtml(item.getNote()) + "\""
                                        + " data-decision=\"" + escapeHtml(item.getDecision()) + "\""
                                        + " data-insight=\"" + escapeHtml(item.getInsight()) + "\""
                                        + " data-risk=\"" + escapeHtml(item.getRisk()) + "\""
                                        + " data-opportunity=\"" + escapeHtml(item.getOpportunity()) + "\""
                                        + " data-completed-actions=\""
                                        + escapeHtmlAttribute(buildCompletedActionsJson(item.getCompletedActions()))
                                        + "\""
                                        + ">" + indicator + "</button>");
                        out.println("      </td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
                out.println("</div>");

                out.println(
                                "<div id=\"ddWorkdayReviewModal\" class=\"dd-modal-overlay\" onclick=\"ddOverlayClose(event,this)\">");
                out.println("  <div class=\"dd-modal dd-workday-review-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 id=\"ddWorkdayReviewTitle\" class=\"dd-modal-title\">Project Review</h3>");
                out.println(
                                "      <button class=\"dd-modal-close\" onclick=\"ddCloseActionModal('ddWorkdayReviewModal',event)\">&times;</button>");
                out.println("    </div>");
                out.println(
                                "    <form method=\"POST\" action=\"" + dashboardPath
                                                + "\" class=\"dd-workday-review-modal-body\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"saveWorkdayProjectReview\"/>");
                out.println("      <input type=\"hidden\" id=\"ddWorkdayReviewProjectId\" name=\"projectId\" value=\"\"/>");

                out.println(
                                "      <div id=\"ddWorkdayReviewCompletedActionsContainer\" class=\"dd-workday-review-field\" style=\"display:none;\">");
                out.println("        <p><strong>Completed actions:</strong></p>");
                out.println("        <ul id=\"ddWorkdayReviewCompletedActionsList\"></ul>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-field\">");
                out.println("        <label for=\"ddWorkdayReviewNote\">Notes</label>");
                out.println("        <p>Capture anything important to remember about today's work on this project.</p>");
                out.println("        <textarea id=\"ddWorkdayReviewNote\" name=\"note\" rows=\"4\"></textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-field\">");
                out.println("        <label for=\"ddWorkdayReviewDecision\">Decisions</label>");
                out.println("        <p>What decision was made, and what changed because of it?</p>");
                out.println("        <textarea id=\"ddWorkdayReviewDecision\" name=\"decision\" rows=\"4\"></textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-field\">");
                out.println("        <label for=\"ddWorkdayReviewInsight\">Insights</label>");
                out.println("        <p>What new understanding or clarity emerged while working on this project?</p>");
                out.println("        <textarea id=\"ddWorkdayReviewInsight\" name=\"insight\" rows=\"4\"></textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-field\">");
                out.println("        <label for=\"ddWorkdayReviewRisk\">Risks</label>");
                out.println("        <p>What could negatively affect progress, timing, or outcomes?</p>");
                out.println("        <textarea id=\"ddWorkdayReviewRisk\" name=\"risk\" rows=\"4\"></textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-field\">");
                out.println("        <label for=\"ddWorkdayReviewOpportunity\">Opportunities</label>");
                out.println("        <p>What new possibility or advantage appeared that could move this forward?</p>");
                out.println("        <textarea id=\"ddWorkdayReviewOpportunity\" name=\"opportunity\" rows=\"4\"></textarea>");
                out.println("      </div>");

                out.println("      <div class=\"dd-workday-review-actions\">");
                out.println("        <button type=\"submit\" class=\"dd-btn dd-btn-primary\">Save</button>");
                out.println(
                                "        <button type=\"button\" class=\"dd-btn dd-btn-secondary\" onclick=\"ddCloseActionModal('ddWorkdayReviewModal',event)\">Cancel</button>");
                out.println("      </div>");

                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("  function ddSetWorkdayReviewField(id, value) {");
                out.println("    var field = document.getElementById(id);");
                out.println("    if (!field) { return; }");
                out.println("    field.value = value || '';");
                out.println("  }");
                out.println("  function ddOpenWorkdayReviewModal(trigger, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    if (!trigger || !trigger.dataset) { return false; }");
                out.println("    var projectId = trigger.dataset.projectId || '';");
                out.println("    var projectName = trigger.dataset.projectName || '';");
                out.println("    var title = document.getElementById('ddWorkdayReviewTitle');");
                out.println("    if (title) { title.textContent = 'Project Review - ' + projectName; }");
                out.println("    var projectIdField = document.getElementById('ddWorkdayReviewProjectId');");
                out.println("    if (projectIdField) { projectIdField.value = projectId; }");
                out.println("    ddSetWorkdayReviewField('ddWorkdayReviewNote', trigger.dataset.note);");
                out.println("    ddSetWorkdayReviewField('ddWorkdayReviewDecision', trigger.dataset.decision);");
                out.println("    ddSetWorkdayReviewField('ddWorkdayReviewInsight', trigger.dataset.insight);");
                out.println("    ddSetWorkdayReviewField('ddWorkdayReviewRisk', trigger.dataset.risk);");
                out.println("    ddSetWorkdayReviewField('ddWorkdayReviewOpportunity', trigger.dataset.opportunity);");
                out.println("    ddPopulateCompletedActions(trigger.dataset.completedActions);");
                out.println("    ddOpenActionModal('ddWorkdayReviewModal', projectId, evt);");
                out.println("    var noteField = document.getElementById('ddWorkdayReviewNote');");
                out.println("    if (noteField) { noteField.focus(); }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddPopulateCompletedActions(actionsJson) {");
                out.println("    var container = document.getElementById('ddWorkdayReviewCompletedActionsContainer');");
                out.println("    var list = document.getElementById('ddWorkdayReviewCompletedActionsList');");
                out.println("    if (!container || !list) { return; }");
                out.println("    list.innerHTML = '';");
                out.println("    try {");
                out.println("      var actions = JSON.parse(actionsJson || '[]');");
                out.println("      if (actions.length === 0) {");
                out.println("        container.style.display = 'none';");
                out.println("      } else {");
                out.println("        for (var i = 0; i < actions.length; i++) {");
                out.println("          var li = document.createElement('li');");
                out.println("          li.textContent = actions[i];");
                out.println("          list.appendChild(li);");
                out.println("        }");
                out.println("        container.style.display = 'block';");
                out.println("      }");
                out.println("    } catch(e) {");
                out.println("      container.style.display = 'none';");
                out.println("    }");
                out.println("  }");
                out.println("  function ddOpenWorkdayReviewFromCell(cell, evt) {");
                out.println("    if (!cell) { return false; }");
                out.println("    var button = cell.querySelector('button.dd-workday-review-trigger');");
                out.println("    return ddOpenWorkdayReviewModal(button, evt);");
                out.println("  }");
                out.println("</script>");
        }

        private void printTodayRowActionsCell(PrintWriter out, int actionNextId, boolean canReprioritize) {
                out.println("        <td class=\"dd-today-cell-action-placeholder\">");
                out.println("          <span class=\"dd-row-actions\">");
                if (canReprioritize) {
                        out.println(
                                        "            <button class=\"dd-row-action-btn\" title=\"Reprioritize for today\" onclick=\"ddOpenActionModal('reprioritizeModal',"
                                                        + actionNextId + ",event)\">↕️</button>");
                }
                out.println(
                                "            <button class=\"dd-row-action-btn\" title=\"Reschedule\" onclick=\"ddOpenActionModal('rescheduleModal',"
                                                + actionNextId + ",event)\">📅</button>");
                out.println(
                                "            <button class=\"dd-row-action-btn\" title=\"Edit action\" onclick=\"ddOpenActionModal('editActionModal',"
                                                + actionNextId + ",event)\">✏️</button>");
                out.println("          </span>");
                out.println("        </td>");
        }

        private boolean canReprioritizeTodaySection(String sectionId) {
                return !"completed".equals(sectionId)
                                && !"overdue".equals(sectionId)
                                && !"personal-morning".equals(sectionId)
                                && !"personal-afternoon".equals(sectionId)
                                && !"other".equals(sectionId);
        }

        private void printTodayActionModalScaffolding(PrintWriter out, AppReq appReq) {
                printTodayReprioritizeModal(out, appReq);
                printTodayRescheduleModal(out, appReq);
                printTodayEditActionModal(out, appReq);
                printNextTaskDetailModal(out);

                out.println("<script>");
                out.println("  window.ddSelectedActionId = null;");
                out.println("  window.ddActionDataCache = {};");
                out.println("  function ddCreateDashboardParams() {");
                out.println("    return new URLSearchParams();");
                out.println("  }");
                out.println("  function ddFetchDashboardJson(formData, contextLabel) {");
                out.println(
                                "    return fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(response) {");
                out.println("        return response.text().then(function(text) {");
                out.println("          if (!response.ok) {");
                out.println(
                                "            throw new Error(contextLabel + ' HTTP ' + response.status + ': ' + text.substring(0, 400));");
                out.println("          }");
                out.println("          try {");
                out.println("            return JSON.parse(text);");
                out.println("          } catch (parseError) {");
                out.println("            throw new Error(contextLabel + ' invalid JSON: ' + text.substring(0, 400));");
                out.println("          }");
                out.println("        });");
                out.println("      });");
                out.println("  }");
                out.println("  function ddReportDashboardLoadError(contextLabel, err) {");
                out.println("    console.log(contextLabel + ' error:', err);");
                out.println(
                                "    alert(contextLabel + ' failed to load. Check the browser console for the response details.');");
                out.println("  }");
                out.println("  function ddOpenActionModal(modalId, actionId, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    window.ddSelectedActionId = actionId;");
                out.println("    if (modalId === 'editActionModal') { ActionEditor.open(actionId); return false; }");
                out.println("    var modal = document.getElementById(modalId);");
                out.println(
                                "    if (modal) { modal.classList.add('dd-modal-open'); modal.setAttribute('data-action-id', actionId); }");
                out.println("    if (modalId === 'reprioritizeModal') {");
                out.println("      ddLoadReprioritizeData(actionId);");
                out.println("    } else if (modalId === 'rescheduleModal') {");
                out.println("      ddLoadRescheduleData(actionId);");
                out.println("    }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddCloseActionModal(modalId, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    var modal = document.getElementById(modalId);");
                out.println("    if (modal) { modal.classList.remove('dd-modal-open'); }");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddOverlayClose(evt, overlay) {");
                out.println("    if (evt && evt.target === overlay) { overlay.classList.remove('dd-modal-open'); }");
                out.println("  }");
                out.println("  function ddCloseAllActionModals() {");
                out.println("    var modals = document.querySelectorAll('.dd-modal-overlay.dd-modal-open');");
                out.println("    for (var i = 0; i < modals.length; i++) { modals[i].classList.remove('dd-modal-open'); }");
                out.println("  }");
                out.println("  if (window.addEventListener) {");
                out.println(
                                "    window.addEventListener('keydown', function(e) { if (e.key === 'Escape') { ddCloseAllActionModals(); } });");
                out.println("  }");
                out.println("</script>");
        }

        private void printTodayReprioritizeModal(PrintWriter out, AppReq appReq) {
                out.println("<div id=\"reprioritizeModal\" class=\"dd-modal-overlay\" onclick=\"ddOverlayClose(event,this)\">");
                out.println("  <div class=\"dd-modal dd-reprioritize-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Reprioritize for Today</h3>");
                out.println(
                                "      <button class=\"dd-modal-close\" onclick=\"ddCloseActionModal('reprioritizeModal',event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div class=\"dd-reprioritize-body\">");
                out.println("      <div class=\"dd-reprioritize-current\">");
                out.println("        <h4>Current Action</h4>");
                out.println("        <p id=\"ddReprioritizeCurrentAction\" class=\"dd-action-title\"></p>");
                out.println("      </div>");
                out.println("      <div class=\"dd-reprioritize-quick-moves\">");
                out.println("        <h4>Quick Moves</h4>");
                out.println("        <div class=\"dd-quick-move-buttons\">");
                out.println(
                                "          <button class=\"dd-btn dd-btn-quick\" onclick=\"ddMoveToFirst(event)\">⬆️ First</button>");
                out.println("          <button class=\"dd-btn dd-btn-quick\" onclick=\"ddMoveUp(event)\">↑ Up</button>");
                out.println("          <button class=\"dd-btn dd-btn-quick\" onclick=\"ddMoveDown(event)\">↓ Down</button>");
                out.println("          <button class=\"dd-btn dd-btn-quick\" onclick=\"ddMoveToLast(event)\">⬇️ Last</button>");
                out.println("        </div>");
                out.println("      </div>");
                out.println("      <div class=\"dd-reprioritize-list\">");
                out.println("        <h4>Move Before...</h4>");
                out.println("        <div id=\"ddReprioritizeActionList\" class=\"dd-action-list-compact\"></div>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<style>");
                out.println(
                                "  .dd-reprioritize-modal { max-width: 400px; max-height: 85vh; overflow-y: auto; display: flex; flex-direction: column; }");
                out.println(
                                "  .dd-reprioritize-body { padding: 16px; flex: 1; overflow-y: auto; display: flex; flex-direction: column; }");
                out.println(
                                "  .dd-reprioritize-current { margin-bottom: 16px; padding: 12px; background: #f0ebe0; border-radius: 3px; border: 1px solid #cfbea6; }");
                out.println(
                                "  .dd-reprioritize-current h4 { margin: 0 0 8px 0; color: #3c5341; font-size: 12px; font-weight: bold; text-transform: uppercase; }");
                out.println("  .dd-action-title { margin: 0; color: #2d3a2d; font-size: 13px; font-weight: 500; }");
                out.println("  .dd-reprioritize-quick-moves { margin-bottom: 16px; }");
                out.println(
                                "  .dd-reprioritize-quick-moves h4 { margin: 0 0 8px 0; color: #3c5341; font-size: 12px; font-weight: bold; text-transform: uppercase; }");
                out.println("  .dd-quick-move-buttons { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }");
                out.println(
                                "  .dd-btn-quick { padding: 8px 12px; background: #5b735c; color: #fffdf8; border: 1px solid #445a45; border-radius: 3px; cursor: pointer; font-size: 12px; font-weight: bold; transition: all 0.2s; }");
                out.println("  .dd-btn-quick:hover { background: #485a46; }");
                out.println("  .dd-reprioritize-list { flex: 1; overflow-y: auto; }");
                out.println(
                                "  .dd-reprioritize-list h4 { margin: 0 0 8px 0; color: #3c5341; font-size: 12px; font-weight: bold; text-transform: uppercase; }");
                out.println("  .dd-action-list-compact { display: flex; flex-direction: column; gap: 4px; }");
                out.println(
                                "  .dd-action-item-button { display: block; width: 100%; text-align: left; padding: 8px 10px; background: #f0ebe0; border: 1px solid #cfbea6; border-radius: 3px; color: #2d3a2d; cursor: pointer; font-size: 12px; text-decoration: none; transition: all 0.2s; font-family: inherit; }");
                out.println("  .dd-action-item-button:hover { background: #e8e1d3; border-color: #bfa982; }");
                out.println("</style>");

                out.println("<script>");
                out.println("  window.ddReprioritizeCurrentActionId = null;");
                out.println("  function ddLoadReprioritizeData(actionId) {");
                out.println("    window.ddReprioritizeCurrentActionId = actionId;");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'loadReprioritizeData');");
                out.println("    formData.append('actionNextId', actionId);");
                out.println("    ddFetchDashboardJson(formData, 'Reprioritize preload')");
                out.println("      .then(data => {");
                out.println("        if (data.success) {");
                out.println(
                                "          document.getElementById('ddReprioritizeCurrentAction').textContent = (data.description || 'Action').substring(0, 80) + (data.description && data.description.length > 80 ? '...' : '');");
                out.println("          var listDiv = document.getElementById('ddReprioritizeActionList');");
                out.println("          listDiv.innerHTML = '';");
                out.println("          if (data.actions && data.actions.length > 0) {");
                out.println("            data.actions.forEach(function(action) {");
                out.println("              var btn = document.createElement('button');");
                out.println("              btn.className = 'dd-action-item-button';");
                out.println("              btn.type = 'button';");
                out.println(
                                "              btn.textContent = (action.description || 'Action').substring(0, 60) + (action.description && action.description.length > 60 ? '...' : '');");
                out.println("              btn.onclick = function(e) { ddMoveBeforeAction(e, action.id); };");
                out.println("              listDiv.appendChild(btn);");
                out.println("            });");
                out.println("          }");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(err => ddReportDashboardLoadError('Reprioritize preload', err));");
                out.println("  }");
                out.println("  function ddPerformMove(moveType) {");
                out.println("    var actionId = window.ddReprioritizeCurrentActionId;");
                out.println("    if (!actionId) return;");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'reprioritizeAction');");
                out.println("    formData.append('actionNextId', actionId);");
                out.println("    formData.append('moveType', moveType);");
                out.println(
                                "    fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(response => response.json())");
                out.println("      .then(data => {");
                out.println("        if (data.success) {");
                out.println("          ddCloseActionModal('reprioritizeModal');");
                out.println("          window.location.reload();");
                out.println("        } else {");
                out.println("          alert('Error: ' + (data.message || 'Could not move action'));");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(err => {");
                out.println("        alert('Error moving action. Please try again.');");
                out.println("        console.log('Move error:', err);");
                out.println("      });");
                out.println("  }");
                out.println("  function ddMoveToFirst(evt) { evt.preventDefault(); ddPerformMove('first'); }");
                out.println("  function ddMoveUp(evt) { evt.preventDefault(); ddPerformMove('up'); }");
                out.println("  function ddMoveDown(evt) { evt.preventDefault(); ddPerformMove('down'); }");
                out.println("  function ddMoveToLast(evt) { evt.preventDefault(); ddPerformMove('last'); }");
                out.println("  function ddMoveBeforeAction(evt, targetActionId) { evt.preventDefault(); ");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'reprioritizeAction');");
                out.println("    formData.append('actionNextId', window.ddReprioritizeCurrentActionId);");
                out.println("    formData.append('moveType', 'before');");
                out.println("    formData.append('targetActionId', targetActionId);");
                out.println(
                                "    fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(response => response.json())");
                out.println("      .then(data => {");
                out.println("        if (data.success) {");
                out.println("          ddCloseActionModal('reprioritizeModal');");
                out.println("          window.location.reload();");
                out.println("        } else {");
                out.println("          alert('Error: ' + (data.message || 'Could not move action'));");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(err => {");
                out.println("        alert('Error moving action. Please try again.');");
                out.println("        console.log('Move error:', err);");
                out.println("      });");
                out.println("  }");
                out.println("</script>");
        }

        private void printTodayRescheduleModal(PrintWriter out, AppReq appReq) {
                // Modal for rescheduling an action to a new date (today or future)
                // Designed for reuse on future-day items as well as today items
                out.println("<div id=\"rescheduleModal\" class=\"dd-modal-overlay\" onclick=\"ddOverlayClose(event,this)\">");
                out.println("  <div class=\"dd-modal dd-reschedule-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Reschedule Action</h3>");
                out.println(
                                "      <button class=\"dd-modal-close\" onclick=\"ddCloseActionModal('rescheduleModal',event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div class=\"dd-reschedule-body\">");
                out.println("      <div class=\"dd-reschedule-action\">");
                out.println("        <p class=\"dd-reschedule-label\">Current Action</p>");
                out.println("        <p id=\"ddRescheduleActionDesc\" class=\"dd-reschedule-action-desc\"></p>");
                out.println("      </div>");
                out.println("      <div class=\"dd-reschedule-date-section\">");
                out.println("        <label class=\"dd-reschedule-date-label\">New Date (today or future):</label>");
                out.println(
                                "        <input type=\"date\" id=\"ddRescheduleNewDate\" class=\"dd-reschedule-date-input\" min=\"\" />");
                out.println("        <div id=\"ddRescheduleCalendar\" class=\"dd-reschedule-calendar\"></div>");
                out.println("      </div>");
                out.println("      <div class=\"dd-reschedule-actions\">");
                out.println(
                                "        <button class=\"dd-btn dd-btn-primary\" onclick=\"ddSubmitReschedule(event)\">Apply</button>");
                out.println(
                                "        <button class=\"dd-btn dd-btn-secondary\" onclick=\"ddCloseActionModal('rescheduleModal',event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<style>");
                out.println("  .dd-reschedule-modal { max-width: 400px; }");
                out.println("  .dd-reschedule-body { padding: 16px; }");
                out.println(
                                "  .dd-reschedule-action { margin-bottom: 20px; padding: 12px; background: #f0ebe0; border-radius: 3px; border: 1px solid #cfbea6; }");
                out.println(
                                "  .dd-reschedule-label { margin: 0; color: #3c5341; font-size: 11px; font-weight: bold; text-transform: uppercase; }");
                out.println(
                                "  .dd-reschedule-action-desc { margin: 8px 0 0 0; color: #2d3a2d; font-size: 13px; font-weight: 500; }");
                out.println("  .dd-reschedule-date-section { margin-bottom: 20px; }");
                out.println(
                                "  .dd-reschedule-date-label { display: block; margin-bottom: 8px; color: #2d3a2d; font-weight: bold; font-size: 13px; }");
                out.println(
                                "  .dd-reschedule-date-input { width: 100%; padding: 8px; border: 1px solid #cfbea6; border-radius: 3px; font-size: 13px; box-sizing: border-box; }");
                out.println(
                                "  .dd-reschedule-date-input:focus { outline: none; border-color: #5b735c; box-shadow: 0 0 0 2px rgba(91, 115, 92, 0.1); }");
                out.println(
                                "  .dd-reschedule-calendar { margin-top: 12px; border: 1px solid #d6c8b3; border-radius: 4px; overflow: hidden; background: #fcfaf6; }");
                out.println(
                                "  .dd-reschedule-calendar table { width: 100%; border-collapse: collapse; table-layout: fixed; }");
                out.println(
                                "  .dd-reschedule-calendar th { padding: 6px 0; font-size: 11px; text-transform: uppercase; color: #6e6559; background: #f2eadf; border-bottom: 1px solid #d6c8b3; }");
                out.println(
                                "  .dd-reschedule-calendar td { border: 1px solid #ece2d4; height: 34px; padding: 0; text-align: center; vertical-align: middle; }");
                out.println(
                                "  .dd-reschedule-calendar-day { display: block; width: 100%; height: 100%; padding: 7px 0; background: transparent; border: none; color: #2d3a2d; cursor: pointer; font-size: 12px; }");
                out.println(
                                "  .dd-reschedule-calendar-day:hover { background: #ece6d9; }");
                out.println(
                                "  .dd-reschedule-calendar-day-selected { background: #5b735c; color: #fffdf8; font-weight: bold; }");
                out.println(
                                "  .dd-reschedule-calendar-day-today { box-shadow: inset 0 0 0 1px #5b735c; font-weight: bold; }");
                out.println(
                                "  .dd-reschedule-calendar-day-disabled { color: #b2a79a; background: #f7f2eb; cursor: default; }");
                out.println(
                                "  .dd-reschedule-calendar-day-other-month { color: #8f877c; }");
                out.println(
                                "  .dd-reschedule-actions { display: flex; gap: 8px; margin-top: 20px; padding-top: 16px; border-top: 1px solid #cfbea6; }");
                out.println("</style>");

                out.println("<script>");
                out.println("  // Helper to get today's date in ISO format (YYYY-MM-DD)");
                out.println("  function ddGetTodayISO() {");
                out.println("    var today = new Date();");
                out.println("    var year = today.getFullYear();");
                out.println("    var month = (today.getMonth() + 1).toString().padStart(2, '0');");
                out.println("    var day = today.getDate().toString().padStart(2, '0');");
                out.println("    return year + '-' + month + '-' + day;");
                out.println("  }");
                out.println("  function ddStartOfWeek(date) {");
                out.println("    var start = new Date(date.getFullYear(), date.getMonth(), date.getDate());");
                out.println("    start.setDate(start.getDate() - start.getDay());");
                out.println("    return start;");
                out.println("  }");
                out.println("  function ddFormatISO(date) {");
                out.println("    var year = date.getFullYear();");
                out.println("    var month = (date.getMonth() + 1).toString().padStart(2, '0');");
                out.println("    var day = date.getDate().toString().padStart(2, '0');");
                out.println("    return year + '-' + month + '-' + day;");
                out.println("  }");
                out.println("  function ddRenderRescheduleCalendar(selectedIso) {");
                out.println("    var container = document.getElementById('ddRescheduleCalendar');");
                out.println("    if (!container) { return; }");
                out.println("    var today = new Date();");
                out.println("    today = new Date(today.getFullYear(), today.getMonth(), today.getDate());");
                out.println("    var start = ddStartOfWeek(today);");
                out.println("    var currentMonth = today.getMonth();");
                out.println("    var weekdayLabels = ['S', 'M', 'T', 'W', 'T', 'F', 'S'];");
                out.println("    var html = '<table><tr>';");
                out.println(
                                "    for (var h = 0; h < weekdayLabels.length; h++) { html += '<th>' + weekdayLabels[h] + '</th>'; }");
                out.println("    html += '</tr>';");
                out.println("    for (var week = 0; week < 6; week++) {");
                out.println("      html += '<tr>'; ");
                out.println("      for (var day = 0; day < 7; day++) {");
                out.println(
                                "        var cellDate = new Date(start.getFullYear(), start.getMonth(), start.getDate() + (week * 7) + day);");
                out.println("        var iso = ddFormatISO(cellDate);");
                out.println("        var classes = ['dd-reschedule-calendar-day'];");
                out.println(
                                "        if (cellDate.getMonth() !== currentMonth && week === 0) { classes.push('dd-reschedule-calendar-day-other-month'); }");
                out.println(
                                "        if (cellDate.getTime() === today.getTime()) { classes.push('dd-reschedule-calendar-day-today'); }");
                out.println(
                                "        if (selectedIso && iso === selectedIso) { classes.push('dd-reschedule-calendar-day-selected'); }");
                out.println("        if (cellDate < today) {");
                out.println("          classes.push('dd-reschedule-calendar-day-disabled');");
                out.println(
                                "          html += '<td><span class=\"' + classes.join(' ') + '\">' + cellDate.getDate() + '</span></td>'; ");
                out.println("        } else {");
                out.println(
                                "          html += '<td><button type=\"button\" class=\"' + classes.join(' ') + '\" onclick=\"ddSelectRescheduleDate(\\'' + iso + '\\')\">' + cellDate.getDate() + '</button></td>'; ");
                out.println("        }");
                out.println("      }");
                out.println("      html += '</tr>'; ");
                out.println("    }");
                out.println("    html += '</table>'; ");
                out.println("    container.innerHTML = html;");
                out.println("  }");
                out.println("  function ddSelectRescheduleDate(isoDate) {");
                out.println("    var input = document.getElementById('ddRescheduleNewDate');");
                out.println("    if (!input) { return; }");
                out.println("    input.value = isoDate;");
                out.println("    ddRenderRescheduleCalendar(isoDate);");
                out.println("  }");
                out.println("  // Load reschedule data when modal opens");
                out.println("  function ddLoadRescheduleData(actionId) {");
                out.println("    var todayISO = ddGetTodayISO();");
                out.println("    // Set min attribute to block past dates");
                out.println("    document.getElementById('ddRescheduleNewDate').setAttribute('min', todayISO);");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'loadRescheduleData');");
                out.println("    formData.append('actionNextId', actionId);");
                out.println("    ddFetchDashboardJson(formData, 'Reschedule preload')");
                out.println("      .then(data => {");
                out.println("        if (data.success) {");
                out.println(
                                "          document.getElementById('ddRescheduleActionDesc').textContent = (data.description || 'Action').substring(0, 100) + (data.description && data.description.length > 100 ? '...' : '');");
                out.println("          // Convert MM/dd/yyyy from server to YYYY-MM-DD for date input");
                out.println("          if (data.nextActionDate) {");
                out.println("            var parts = data.nextActionDate.split('/');");
                out.println("            if (parts.length === 3) {");
                out.println("              var isoDate = parts[2] + '-' + parts[0] + '-' + parts[1];");
                out.println("              document.getElementById('ddRescheduleNewDate').value = isoDate;");
                out.println("              ddRenderRescheduleCalendar(isoDate);");
                out.println("            }");
                out.println("          } else {");
                out.println("            document.getElementById('ddRescheduleNewDate').value = todayISO;");
                out.println("            ddRenderRescheduleCalendar(todayISO);");
                out.println("          }");
                out.println("          // Store action ID for submission");
                out.println(
                                "          document.getElementById('ddRescheduleNewDate').setAttribute('data-action-id', actionId);");
                out.println("        }");
                out.println("      })");
                out.println("      .catch(err => ddReportDashboardLoadError('Reschedule preload', err));");
                out.println("  }");
                out.println("  document.addEventListener('change', function(evt) {");
                out.println("    if (evt && evt.target && evt.target.id === 'ddRescheduleNewDate') {");
                out.println("      ddRenderRescheduleCalendar(evt.target.value);");
                out.println("    }");
                out.println("  });");
                out.println("  // Submit reschedule");
                out.println("  function ddSubmitReschedule(evt) {");
                out.println("    evt.preventDefault();");
                out.println("    var dateInput = document.getElementById('ddRescheduleNewDate');");
                out.println("    var actionId = dateInput.getAttribute('data-action-id');");
                out.println("    var selectedDate = dateInput.value;");
                out.println("    if (!actionId || !selectedDate) {");
                out.println("      alert('Please select a date');");
                out.println("      return;");
                out.println("    }");
                out.println("    // Convert YYYY-MM-DD to MM/dd/yyyy for server");
                out.println("    var parts = selectedDate.split('-');");
                out.println("    if (parts.length === 3) {");
                out.println("      var formattedDate = parts[1] + '/' + parts[2] + '/' + parts[0];");
                out.println("      var formData = ddCreateDashboardParams();");
                out.println("      formData.append('action', 'rescheduleAction');");
                out.println("      formData.append('actionNextId', actionId);");
                out.println("      formData.append('nextActionDate', formattedDate);");
                out.println(
                                "      fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("        .then(response => response.json())");
                out.println("        .then(data => {");
                out.println("          if (data.success) {");
                out.println("            ddCloseActionModal('rescheduleModal');");
                out.println("            if (data.requiresActionRefresh) {");
                out.println("              window.location.href = '" + dashboardPath + "';");
                out.println("            } else {");
                out.println("              window.location.reload();");
                out.println("            }");
                out.println("          } else {");
                out.println("            alert('Error: ' + (data.message || 'Could not reschedule action'));");
                out.println("          }");
                out.println("        })");
                out.println("        .catch(err => {");
                out.println("          alert('Error rescheduling action. Please try again.');");
                out.println("          console.log('Reschedule error:', err);");
                out.println("        });");
                out.println("    }");
                out.println("  }");
                out.println("</script>");
        }

        private void printTodayEditActionModal(PrintWriter out, AppReq appReq) {
                actionEditorRenderer.render(out, appReq, editorOpenActionNextId, dashboardPath);
                editorOpenActionNextId = 0;
                out.println("<script>");
                out.println("  ActionEditor.configure({");
                out.println("    endpoint: '" + escapeJs(dashboardPath) + "',");
                out.println("    onSaved: function(data) { ddAfterActionEdit(data); },");
                out.println("    onCompleted: function() { window.location.href = '" + escapeJs(dashboardPath) + "'; },");
                out.println("    onDeleted: function(data) { ddAfterActionEdit(data); }");
                out.println("  });");
                out.println("  function ddAfterActionEdit(data) {");
                out.println("    if (data && data.requiresActionRefresh) { window.location.href = '" + escapeJs(dashboardPath) + "'; return; }");
                out.println("    window.location.href = window.location.href.split('#')[0];");
                out.println("  }");
                out.println("</script>");
        }

        private String resolveSelectedTodaySectionId(AppReq appReq, List<TodaySectionRenderModel> sections) {
                List<String> availableIds = new ArrayList<String>();
                for (TodaySectionRenderModel section : sections) {
                        if (!section.getItems().isEmpty()) {
                                availableIds.add(section.getId());
                        }
                }

                String selected = appReq.getRequest().getParameter(TODAY_SECTION_PARAM);
                if (selected != null) {
                        selected = selected.trim();
                }

                if (selected != null && selected.length() > 0) {
                        if (TODAY_SECTION_ALL.equals(selected)) {
                                appReq.getWebSession().removeAttribute(TODAY_SECTION_SESSION_KEY);
                                return "";
                        }
                        if (availableIds.contains(selected)) {
                                appReq.getWebSession().setAttribute(TODAY_SECTION_SESSION_KEY, selected);
                                return selected;
                        }
                }

                Object sessionValue = appReq.getWebSession().getAttribute(TODAY_SECTION_SESSION_KEY);
                if (sessionValue instanceof String) {
                        String sessionSelected = ((String) sessionValue).trim();
                        if (availableIds.contains(sessionSelected)) {
                                return sessionSelected;
                        }
                        appReq.getWebSession().removeAttribute(TODAY_SECTION_SESSION_KEY);
                }

                return "";
        }

        private TimeGaugeModel buildInlineTodayGauge(DashboardTodayColumnModel.TodayActionItemModel item) {
                TimeGaugeModel model = new TimeGaugeModel();
                model.setVariant(TimeGaugeVariant.INLINE_BAR_LONG);
                model.setShowTitle(false);
                model.setShowStatus(false);
                model.setShowTargetRange(false);
                int estimatedMinutes = Math.max(0, item.getEstimateMinutes());
                int dailyTargetMinutes = 2 * 60; // 2 hours = 120 minutes

                if (estimatedMinutes <= 0) {
                        return model;
                }

                TimeGaugeState state = TimeGaugeState.NORMAL;
                // All states based on estimated vs daily target
                int percent = (int) Math.round((estimatedMinutes * 100.0) / dailyTargetMinutes);
                if (percent >= 100) {
                        state = TimeGaugeState.OVER;
                } else if (percent >= TODAY_GAUGE_WARNING_PERCENT) {
                        state = TimeGaugeState.WARNING;
                }

                TimeGaugeModel.GaugeRow row = new TimeGaugeModel.GaugeRow(null, estimatedMinutes, dailyTargetMinutes);
                row.setState(state);
                model.addRow(row);

                return model;
        }

        private List<TodaySectionRenderModel> buildTodaySections(DashboardTodayColumnModel todayColumnModel) {
                Map<String, TodaySectionRenderModel> sections = new LinkedHashMap<String, TodaySectionRenderModel>();
                sections.put("committed", new TodaySectionRenderModel("committed", "Committed"));
                sections.put("meetings", new TodaySectionRenderModel("meetings", "Meetings"));
                sections.put("will", new TodaySectionRenderModel("will", "Will"));
                sections.put("start-of-work-day",
                                new TodaySectionRenderModel("start-of-work-day", "Start of Work Day"));
                sections.put("completed", new TodaySectionRenderModel("completed", "Completed"));
                sections.put("end-of-work-day", new TodaySectionRenderModel("end-of-work-day", "End of Work Day"));
                sections.put("overdue", new TodaySectionRenderModel("overdue", "Overdue"));
                sections.put("waiting", new TodaySectionRenderModel("waiting", "Waiting"));
                sections.put("might", new TodaySectionRenderModel("might", "Might"));
                sections.put("personal-morning", new TodaySectionRenderModel("personal-morning", "Personal (Morning)"));
                sections.put("personal-afternoon",
                                new TodaySectionRenderModel("personal-afternoon", "Personal (Afternoon)"));
                sections.put("ideas", new TodaySectionRenderModel("ideas", "Ideas"));
                sections.put("other", new TodaySectionRenderModel("other", "Other"));

                for (DashboardTodayColumnModel.TodayActionGroupModel group : todayColumnModel.getActionGroups()) {
                        String title = group.getTitle();
                        String sectionId = "";
                        if ("Committed".equals(title)) {
                                sectionId = "committed";
                        } else if ("Will Meet".equals(title)) {
                                sectionId = "meetings";
                        } else if ("Will".equals(title)) {
                                sectionId = "will";
                        } else if ("Start of Work Day".equals(title)) {
                                sectionId = "start-of-work-day";
                        } else if ("End of Work Day".equals(title)) {
                                sectionId = "end-of-work-day";
                        } else if ("Overdue".equals(title)) {
                                sectionId = "overdue";
                        } else if ("Waiting".equals(title)) {
                                sectionId = "waiting";
                        } else if ("Might".equals(title)) {
                                sectionId = "might";
                        } else if ("Personal (Morning)".equals(title)) {
                                sectionId = "personal-morning";
                        } else if ("Personal (Afternoon)".equals(title)) {
                                sectionId = "personal-afternoon";
                        } else if ("Ideas".equals(title)) {
                                sectionId = "ideas";
                        } else if ("Other".equals(title)) {
                                sectionId = "other";
                        }

                        TodaySectionRenderModel section = sections.get(sectionId);
                        if (section != null) {
                                section.getItems().addAll(group.getItems());
                        }
                }

                sections.get("completed").getItems().addAll(todayColumnModel.getCompletedToday());

                return new ArrayList<TodaySectionRenderModel>(sections.values());
        }

        boolean shouldApplyTodayChipAlert(String sectionId, int itemCount) {
                return "overdue".equals(sectionId) && itemCount > 0;
        }

        private enum ChipColorPolicy {
                NEUTRAL,
                RED_WHEN_POSITIVE,
                RED_WHEN_ZERO,
                GREEN_WHEN_POSITIVE
        }

        private static class ProjectChipModel {
                private final String id;
                private final String title;
                private final int count;
                private final ChipColorPolicy colorPolicy;

                private ProjectChipModel(String id, String title, int count, ChipColorPolicy colorPolicy) {
                        this.id = id;
                        this.title = title;
                        this.count = count;
                        this.colorPolicy = colorPolicy;
                }

                public String getId() {
                        return id;
                }

                public String getTitle() {
                        return title;
                }

                public int getCount() {
                        return count;
                }

                public ChipColorPolicy getColorPolicy() {
                        return colorPolicy;
                }
        }

        private static class TodaySectionRenderModel {
                private final String id;
                private final String title;
                private final List<DashboardTodayColumnModel.TodayActionItemModel> items = new ArrayList<DashboardTodayColumnModel.TodayActionItemModel>();

                private TodaySectionRenderModel(String id, String title) {
                        this.id = id;
                        this.title = title;
                }

                public String getId() {
                        return id;
                }

                public String getTitle() {
                        return title;
                }

                public List<DashboardTodayColumnModel.TodayActionItemModel> getItems() {
                        return items;
                }
        }

        private String formatActualTimeDisplay(int actualMinutes) {
                if (actualMinutes <= 0) {
                        return "";
                }
                int hours = actualMinutes / 60;
                int minutes = actualMinutes % 60;
                return hours + ":" + String.format("%02d", minutes);
        }

        private String buildBillCodeDotHtml(DashboardTodayColumnModel.TodayActionItemModel item) {
                if (item == null || !isSafeDisplayColor(item.getDisplayColor())) {
                        return "";
                }
                return "<span class=\"dd-bill-code-dot\" title=\""
                                + escapeHtmlAttribute(item.getDisplayDotLabel())
                                + "\" style=\"background-color:" + item.getDisplayColor() + ";\"></span>";
        }

        private boolean isSafeDisplayColor(String color) {
                return color != null && color.matches("^#[0-9A-Fa-f]{6}$");
        }

        private String escapeHtml(String value) {
                if (value == null) {
                        return "";
                }
                return value
                                .replace("&", "&amp;")
                                .replace("<", "&lt;")
                                .replace(">", "&gt;")
                                .replace("\"", "&quot;")
                                .replace("'", "&#39;");
        }

        private String escapeJsString(String value) {
                if (value == null) {
                        return "";
                }
                return value
                                .replace("\\", "\\\\")
                                .replace("'", "\\'")
                                .replace("\r", "\\r")
                                .replace("\n", "\\n");
        }

        private String buildCompletedActionsJson(java.util.List<String> actions) {
                if (actions == null || actions.isEmpty()) {
                        return "[]";
                }
                StringBuilder json = new StringBuilder("[");
                for (int i = 0; i < actions.size(); i++) {
                        if (i > 0) {
                                json.append(",");
                        }
                        json.append("\"").append(escapeJsString(actions.get(i))).append("\"");
                }
                json.append("]");
                return json.toString();
        }

        private String escapeHtmlAttribute(String value) {
                if (value == null) {
                        return "";
                }
                return value
                                .replace("&", "&amp;")
                                .replace("<", "&lt;")
                                .replace(">", "&gt;")
                                .replace("\"", "&quot;")
                                .replace("'", "&#39;");
        }

        private String buildNowHeaderLine(DashboardNowColumnModel nowColumnModel) {
                if (nowColumnModel.getCurrentAction() == null || !nowColumnModel.getCurrentAction().isAvailable()) {
                        return "No current action";
                }
                String actionText = safe(nowColumnModel.getCurrentAction().getTitle());
                if (actionText.length() == 0) {
                        return "No current action";
                }
                String lower = actionText.toLowerCase();
                if (lower.startsWith("i ")) {
                        return actionText;
                }

                String actionType = safe(nowColumnModel.getCurrentAction().getActionTypeLabel());
                if (ProjectNextActionType.COMMITTED_TO.equals(actionType)) {
                        return "I have committed to " + actionText;
                }
                if (ProjectNextActionType.MIGHT.equals(actionType)) {
                        return "I might " + actionText;
                }
                if (ProjectNextActionType.WOULD_LIKE_TO.equals(actionType)) {
                        return "I would like to " + actionText;
                }
                if (ProjectNextActionType.WILL_MEET.equals(actionType)) {
                        return "I will meet " + actionText;
                }
                if (ProjectNextActionType.WILL_CONTACT.equals(actionType)) {
                        return "I will contact about " + actionText;
                }
                if (ProjectNextActionType.WILL_REVIEW.equals(actionType)) {
                        return "I will review " + actionText;
                }
                if (ProjectNextActionType.WILL_DOCUMENT.equals(actionType)) {
                        return "I will document " + actionText;
                }
                if (ProjectNextActionType.WAITING.equals(actionType)) {
                        return "I am waiting for " + actionText;
                }
                if (ProjectNextActionType.OVERDUE_TO.equals(actionType)) {
                        return "I am overdue to " + actionText;
                }
                if (ProjectNextActionType.GOAL.equals(actionType)) {
                        return "I have set a goal to " + actionText;
                }
                if (ProjectNextActionType.WILL_FOLLOW_UP.equals(actionType)) {
                        return "I will follow up " + actionText;
                }
                return "I will " + actionText;
        }

        private String buildNowHeaderProject(DashboardNowColumnModel nowColumnModel) {
                if (nowColumnModel.getCurrentProject() == null || !nowColumnModel.getCurrentProject().isAvailable()) {
                        return "No project selected";
                }
                return safe(nowColumnModel.getCurrentProject().getName());
        }

        private boolean shouldRenderNowHeaderGauge(DashboardNowColumnModel nowColumnModel) {
                return nowColumnModel != null
                                && nowColumnModel.getCurrentAction() != null
                                && nowColumnModel.getCurrentAction().isAvailable()
                                && nowColumnModel.getCurrentAction().isTrackable();
        }

        private String buildTodayHeaderLabel(AppReq appReq) {
                return appReq.getWebUser().getDateFormatService().formatPattern(new java.util.Date(),
                                "EEEE dd MMM yyyy",
                                appReq.getWebUser().getTimeZone());
        }

        private String buildCenterHeaderLabel(AppReq appReq, DashboardNowColumnModel nowColumnModel) {
                if (layoutMode == DashboardLayoutMode.PROJECT_EXPANDED
                                && nowColumnModel.getCurrentProject() != null
                                && nowColumnModel.getCurrentProject().isAvailable()) {
                        String name = safe(nowColumnModel.getCurrentProject().getName());
                        String handle = safe(nowColumnModel.getCurrentProject().getHandle());
                        if (handle.length() > 0 && !handle.equalsIgnoreCase(name)) {
                                return name + " (" + handle + ")";
                        }
                        return name;
                }
                return buildTodayHeaderLabel(appReq);
        }

        private String buildCenterHeaderSubtitle(AppReq appReq, DashboardNowColumnModel nowColumnModel) {
                if (layoutMode == DashboardLayoutMode.PROJECT_EXPANDED
                                && nowColumnModel.getCurrentProject() != null
                                && nowColumnModel.getCurrentProject().isAvailable()) {
                        return "";
                }
                return buildTodayHeaderCurrentTime(appReq);
        }

        private String buildTodayHeaderCurrentTime(AppReq appReq) {
                return appReq.getWebUser().getDateFormatService().formatPattern(new java.util.Date(), "hh:mm:ss aaa z",
                                appReq.getWebUser().getTimeZone());
        }

        private String safe(String value) {
                if (value == null) {
                        return "";
                }
                return value.trim();
        }

        private ProjectContactAssigned loadProjectContactAssigned(WebUser webUser, Session dataSession,
                        Project project) {
                if (webUser == null || project == null) {
                        return null;
                }
                ProjectContactAssignedId id = new ProjectContactAssignedId();
                id.setContactId(webUser.getContactId());
                id.setProjectId(project.getProjectId());
                return (ProjectContactAssigned) dataSession.get(ProjectContactAssigned.class, id);
        }

        private void printDashboardQuickCapture(PrintWriter out, DashboardTodayColumnModel todayColumnModel) {
                DashboardTodayColumnModel.QuickCaptureModel qc = todayColumnModel.getQuickCapture();
                quickCaptureRenderer.render(out, new QuickCaptureRenderer.Config(qc.getFormAction())
                                .sentenceValue(qc.getSentenceValue())
                                .projectNames(qc.getProjectNames())
                                .focusRequested(qc.isFocusRequested())
                                .boxClass("dd-quick-capture-box"));
        }

        private void printWorkFollowUpScript(PrintWriter out) {
                out.println("  <script>");
                out.println(
                                "    (function(){ const actionVerbs = [\"I will\", \"I have committed\", \"I might\", \"I would like to\", \"I will meet\", \"I have set goal to\", \"I am waiting\"]; const input = document.getElementById('workFollowUpInput'); const suggestionsBox = document.getElementById('workFollowUpSuggestions'); if (!input || !suggestionsBox) { return; } let currentSuggestions = []; let selectedIndex = -1;");
                out.println(
                                "      function showSuggestions(suggestions) { suggestionsBox.innerHTML = ''; suggestionsBox.style.display = suggestions.length ? 'block' : 'none'; for (var i=0;i<suggestions.length;i++) { var suggestion = suggestions[i]; var div = document.createElement('div'); div.textContent = suggestion; if (i === selectedIndex) { div.style.backgroundColor = '#e0e0e0'; } div.addEventListener('click', function(evt){ var text = evt.target.textContent || ''; input.value = text + ' '; suggestionsBox.style.display = 'none'; selectedIndex = -1; input.focus(); }); suggestionsBox.appendChild(div); } }");
                out.println(
                                "      input.addEventListener('input', function(){ var text = (input.value || '').trim(); if (text.length === 0) { currentSuggestions = actionVerbs.slice(0); selectedIndex = -1; showSuggestions(currentSuggestions); return; } var suggestions = actionVerbs.filter(function(verb){ return verb.toLowerCase().startsWith(text.toLowerCase()); }); currentSuggestions = suggestions; selectedIndex = -1; showSuggestions(suggestions); });");
                out.println(
                                "      input.addEventListener('focus', function(){ var text = (input.value || '').trim(); if (text.length === 0) { currentSuggestions = actionVerbs.slice(0); selectedIndex = -1; showSuggestions(currentSuggestions); } });");
                out.println(
                                "      input.addEventListener('keydown', function(e){ var visible = suggestionsBox.style.display === 'block'; if (visible && (e.key === 'ArrowDown' || e.key === 'ArrowUp')) { e.preventDefault(); var count = currentSuggestions.length; if (count === 0) { return; } if (e.key === 'ArrowDown') { selectedIndex = (selectedIndex + 1) % count; } else { selectedIndex = (selectedIndex - 1 + count) % count; } showSuggestions(currentSuggestions); } if (visible && (e.key === 'Enter' || e.key === 'Tab')) { if (selectedIndex < 0) { selectedIndex = 0; } if (selectedIndex < currentSuggestions.length) { e.preventDefault(); input.value = currentSuggestions[selectedIndex] + ' '; suggestionsBox.style.display = 'none'; selectedIndex = -1; } } if (e.key === 'Escape') { suggestionsBox.style.display = 'none'; selectedIndex = -1; } });");
                out.println(
                                "      input.addEventListener('blur', function(){ setTimeout(function(){ suggestionsBox.style.display = 'none'; }, 150); });");
                out.println("    })();");
                out.println("  </script>");
        }

        private String escapeJs(String value) {
                if (value == null) {
                        return "";
                }
                return value
                                .replace("\\", "\\\\")
                                .replace("\"", "\\\"");
        }

        private void printNextColumn(PrintWriter out, DashboardNextColumnModel nextColumnModel) {
                out.println("<div class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "NEXT DAY CHIPS");
                if (nextColumnModel.getDaySummaries().isEmpty()) {
                        out.println("  <p class=\"dd-subtle\">No planned days found in the next 2 weeks.</p>");
                } else {
                        out.println("  <div class=\"dd-next-day-chips\">");
                        for (DashboardNextColumnModel.NextDaySummaryModel daySummary : nextColumnModel
                                        .getDaySummaries()) {
                                String chipClass = "dd-next-day-chip"
                                                + (daySummary.isSelected() ? " dd-next-day-chip-selected" : "");
                                String dayLink = dashboardPath + "?"
                                                + DashboardNextColumnModel.getSelectedDayParam()
                                                + "=" + escapeHtml(daySummary.getDayKey());
                                out.println("    <a class=\"" + chipClass + "\" href=\"" + dayLink + "\">");
                                out.println("      <span class=\"dd-next-day-chip-title\">"
                                                + escapeHtml(daySummary.getDayShortLabel()) + "</span>");
                                out.println("      <span class=\"dd-next-day-chip-date\">"
                                                + escapeHtml(daySummary.getPlannedDisplay()) + " planned</span>");
                                out.println("    </a>");
                        }
                        out.println("  </div>");
                }
                out.println("</div>");

                out.println("<div id=\"dd-next-day-detail\" class=\"dd-section dd-panel dd-panel-open\">");
                printDevLabel(out, "SELECTED DAY DETAILS");
                if (nextColumnModel.getSelectedDay().getDayKey() == null
                                || nextColumnModel.getSelectedDay().getDayKey().length() == 0) {
                        out.println("  <p class=\"dd-subtle\">Select a day above to see its actions.</p>");
                } else {
                        if (nextColumnModel.getSelectedDay().getSections().isEmpty()) {
                                out.println("  <p class=\"dd-subtle\">No actions found for the selected day.</p>");
                        } else {
                                for (DashboardNextColumnModel.SelectedDaySectionModel section : nextColumnModel
                                                .getSelectedDay()
                                                .getSections()) {
                                        out.println("  <h3 class=\"dd-next-section-title\">"
                                                        + escapeHtml(section.getTitle()) + "</h3>");
                                        out.println("  <table class=\"dd-today-table\">");
                                        out.println("    <tr>");
                                        out.println("      <th class=\"dd-next-table-desc\">Description</th>");
                                        out.println("      <th class=\"dd-next-table-time\">Time</th>");
                                        out.println("      <th class=\"dd-next-table-action\">Action</th>");
                                        out.println("    </tr>");
                                        for (DashboardNextColumnModel.SelectedDayActionItemModel item : section
                                                        .getItems()) {
                                                out.println("    <tr>");
                                                out.println(
                                                                "      <td class=\"dd-next-table-desc\"><a href=\"javascript:void(0);\" class=\"dd-next-desc-link\" onclick=\"ddOpenNextTaskDetails("
                                                                                + item.getActionNextId() + ", event)\">"
                                                                                + escapeHtml(truncateForTable(item
                                                                                                .getDescriptionPlain(),
                                                                                                60))
                                                                                + "</a></td>");
                                                out.println("      <td class=\"dd-next-table-time\">"
                                                                + escapeHtml(item.getEstimateDisplay())
                                                                + "</td>");
                                                out.println("      <td class=\"dd-next-table-action\">"
                                                                + "<span class=\"dd-row-actions\">"
                                                                + "<button class=\"dd-row-action-btn\" title=\"Reschedule\" onclick=\"ddOpenActionModal('rescheduleModal',"
                                                                + item.getActionNextId() + ",event)\">📅</button>"
                                                                + "<button class=\"dd-row-action-btn\" title=\"Edit action\" onclick=\"ddOpenActionModal('editActionModal',"
                                                                + item.getActionNextId() + ",event)\">✏️</button>"
                                                                + "</span></td>");
                                                out.println("    </tr>");
                                        }
                                        out.println("  </table>");
                                }
                        }
                }
                out.println("</div>");
        }

        private void printNextTaskDetailModal(PrintWriter out) {
                out.println(
                                "<div id=\"ddNextTaskDetailModal\" class=\"dd-modal-overlay\" onclick=\"ddOverlayClose(event,this)\">");
                out.println("  <div class=\"dd-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"dd-modal-head\">");
                out.println("      <h3 class=\"dd-modal-title\">Task Details</h3>");
                out.println(
                                "      <button class=\"dd-modal-close\" onclick=\"ddCloseActionModal('ddNextTaskDetailModal',event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <div class=\"dd-modal-body\">");
                out.println("      <div class=\"dd-task-detail-grid\">");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Description</div><div id=\"ddNextTaskDetailDescription\" class=\"dd-task-detail-value\"></div>");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Project</div><div id=\"ddNextTaskDetailProject\" class=\"dd-task-detail-value\"></div>");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Date Due</div><div id=\"ddNextTaskDetailDateDue\" class=\"dd-task-detail-value\"></div>");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Notes</div><div id=\"ddNextTaskDetailNotes\" class=\"dd-task-detail-value\"></div>");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Links</div><div id=\"ddNextTaskDetailLinks\" class=\"dd-task-detail-value\"></div>");
                out.println(
                                "        <div class=\"dd-task-detail-label\">Deadline Date</div><div id=\"ddNextTaskDetailDeadline\" class=\"dd-task-detail-value\"></div>");
                out.println("      </div>");
                out.println("      <div class=\"dd-form-actions\" style=\"margin-top:12px;\">");
                out.println(
                                "        <button type=\"button\" class=\"dd-btn dd-btn-secondary\" onclick=\"ddStartTaskFromDetail(event)\">Start</button>");
                out.println(
                                "        <button type=\"button\" class=\"dd-btn dd-btn-primary\" onclick=\"ddOpenEditFromTaskDetail(event)\">Edit</button>");
                out.println("      </div>");
                out.println("    </div>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("  window.ddNextTaskDetailActionId = null;");
                out.println("  function ddDetailText(id, value) {");
                out.println("    var el = document.getElementById(id);");
                out.println("    if (!el) { return; }");
                out.println("    el.classList.remove('dd-task-detail-empty');");
                out.println("    el.textContent = value && value.length > 0 ? value : '-';");
                out.println("    if (!value || value.length === 0) { el.classList.add('dd-task-detail-empty'); }");
                out.println("  }");
                out.println("  function ddOpenNextTaskDetails(actionId, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    window.ddNextTaskDetailActionId = actionId;");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'loadActionData');");
                out.println("    formData.append('actionNextId', actionId);");
                out.println(
                                "    fetch('" + dashboardPath
                                                + "', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(response) { return response.json(); })");
                out.println("      .then(function(data) {");
                out.println("        if (!data || !data.success) { alert('Unable to load details'); return; }");
                out.println("        ddDetailText('ddNextTaskDetailDescription', data.nextDescription || '');");
                out.println("        ddDetailText('ddNextTaskDetailProject', data.projectName || '');");
                out.println("        ddDetailText('ddNextTaskDetailDateDue', data.nextActionDate || '');");
                out.println("        ddDetailText('ddNextTaskDetailNotes', data.nextNote || '');");
                out.println("        ddDetailText('ddNextTaskDetailDeadline', data.nextDeadlineDate || '');");
                out.println("        var linksEl = document.getElementById('ddNextTaskDetailLinks');");
                out.println("        if (linksEl) {");
                out.println("          linksEl.classList.remove('dd-task-detail-empty');");
                out.println("          linksEl.innerHTML = '';");
                out.println("          if (data.linkUrl && data.linkUrl.length > 0) {");
                out.println("            var a = document.createElement('a');");
                out.println("            a.href = data.linkUrl;");
                out.println("            a.target = '_blank';");
                out.println("            a.rel = 'noopener noreferrer';");
                out.println("            a.textContent = data.linkUrl;");
                out.println("            linksEl.appendChild(a);");
                out.println("          } else {");
                out.println("            linksEl.textContent = '-';");
                out.println("            linksEl.classList.add('dd-task-detail-empty');");
                out.println("          }");
                out.println("        }");
                out.println("        ddOpenActionModal('ddNextTaskDetailModal', actionId, evt);");
                out.println("      })");
                out.println("      .catch(function() { alert('Unable to load details'); });");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddOpenEditFromTaskDetail(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    if (!window.ddNextTaskDetailActionId) { return false; }");
                out.println("    ddCloseActionModal('ddNextTaskDetailModal', evt);");
                out.println("    ddOpenActionModal('editActionModal', window.ddNextTaskDetailActionId, evt);");
                out.println("    return false;");
                out.println("  }");
                out.println("  function ddStartTaskFromDetail(evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    if (!window.ddNextTaskDetailActionId) { return false; }");
                out.println("    var formData = ddCreateDashboardParams();");
                out.println("    formData.append('action', 'startActionNow');");
                out.println("    formData.append('actionNextId', window.ddNextTaskDetailActionId);");
                out.println("    ddFetchDashboardJson(formData, 'Start action')");
                out.println("      .then(function(data) {");
                out.println("        if (!data || !data.success) {");
                out.println("          alert((data && data.message) ? data.message : 'Unable to start action');");
                out.println("          return;");
                out.println("        }");
                out.println("        ddCloseActionModal('ddNextTaskDetailModal', evt);");
                out.println("        window.location.reload();");
                out.println("      })");
                out.println("      .catch(function(err) { ddReportDashboardLoadError('Start action', err); });");
                out.println("    return false;");
                out.println("  }");
                out.println("</script>");
        }

        private String truncateForTable(String value, int maxLength) {
                if (value == null) {
                        return "";
                }
                String trimmed = value.trim();
                if (trimmed.length() <= maxLength) {
                        return trimmed;
                }
                return trimmed.substring(0, maxLength) + "...";
        }

        private String joinIntegerList(List<Integer> values) {
                if (values == null || values.isEmpty()) {
                        return "";
                }
                StringBuilder sb = new StringBuilder();
                for (Integer value : values) {
                        if (value == null) {
                                continue;
                        }
                        if (sb.length() > 0) {
                                sb.append(',');
                        }
                        sb.append(value.intValue());
                }
                return sb.toString();
        }

        private void printDevLabel(PrintWriter out, String label) {
                if (!DEV_LABELS_ENABLED) {
                        return;
                }
                out.println("  <span class=\"dd-dashboard-dev-label\">" + escapeHtml(label) + "</span>");
        }
}
