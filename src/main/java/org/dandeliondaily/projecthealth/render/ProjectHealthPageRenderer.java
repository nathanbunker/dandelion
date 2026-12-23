package org.dandeliondaily.projecthealth.render;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.Query;
import org.hibernate.Session;
import org.dandeliondaily.projecthealth.model.ProjectHealthIssueModel;
import org.dandeliondaily.projecthealth.model.ProjectHealthPageModel;
import org.dandeliondaily.projecthealth.model.ProjectCadenceGroupModel;
import org.dandeliondaily.projecthealth.model.ProjectListItemModel;
import org.dandeliondaily.projecthealth.model.ProjectReportModel;
import org.dandeliondaily.projecthealth.model.ProjectPatchLinkDisplayModel;
import org.dandeliondaily.projecthealth.model.ProjectTagSummaryRowModel;
import org.openimmunizationsoftware.pt.model.ProjectPatchLink;
import org.dandeliondaily.shared.service.ProjectEditLink;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.WorkspaceRegistry;
import org.openimmunizationsoftware.pt.model.BillCode;
import org.openimmunizationsoftware.pt.model.ProjectFactDefinition;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectContactAssigned;
import org.openimmunizationsoftware.pt.model.ProjectContactAssignedId;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.ProjectStatus;
import org.openimmunizationsoftware.pt.model.ProjectTag;
import org.openimmunizationsoftware.pt.model.ReviewInterval;
import org.openimmunizationsoftware.pt.model.WebUser;
import org.openimmunizationsoftware.pt.model.Workspace;

public class ProjectHealthPageRenderer {

        // Project Health is intentionally separate from daily execution. It focuses on
        // project triage, maintenance, and review planning.
        private static final boolean DEV_LABELS_ENABLED = false;

        public void render(AppReq appReq, ProjectHealthPageModel model) {
                PrintWriter out = appReq.getOut();
                printStyles(out);

                String rootClass = "ph-page" + (DEV_LABELS_ENABLED ? " ph-dev-labels-enabled" : "");
                out.println("<div class=\"" + rootClass + "\">");
                out.println("  <div class=\"ph-intro\">");
                out.println("    <div style=\"overflow:auto;\">");
                out.println("      <h1 style=\"float:left;\">Project Health</h1>");
                printContextSelector(out, model);
                out.println("    </div>");
                out.println(
                                "    <p>Project triage and maintenance workspace. Use this page to keep projects healthy, not to run daily execution.</p>");
                out.println("  </div>");

                out.println("  <div class=\"ph-shell\">");
                out.println("    <div class=\"ph-col ph-col-left\">");
                printProjectColumn(out, model);
                out.println("    </div>");

                out.println("    <div class=\"ph-col ph-col-center\">");
                if (model.isFactsMode()) {
                        printFactDefinitionsColumn(out, model);
                } else {
                        printReportColumn(out, appReq, model);
                }
                out.println("    </div>");

                out.println("    <div class=\"ph-col ph-col-right\">");
                if (model.isFactsMode()) {
                        printFactEditorColumn(out, model);
                } else {
                        printIssuesAndActions(out, model);
                }
                out.println("    </div>");
                out.println("  </div>");

                if (model.isSelectedProjectAvailable()) {
                        printProjectEditModal(out, appReq, model, model.getSelectedProjectId());
                }
                printReprioritizeModal(out, model);
                printScheduleReviewModal(out, model);
                printBulkImportModal(out, model);
                printProjectDefinitionImportModal(out);
                printReviewUnscheduledModal(out, model);
                printScripts(out, model);
                out.println("</div>");
        }

        private void printProjectColumn(PrintWriter out, ProjectHealthPageModel model) {
                if (model.isPatchContext()) {
                        printPatchProjectColumn(out, model);
                        return;
                }
                out.println("<div class=\"ph-section ph-panel\">");
                printDevLabel(out, "PROJECTS WORK");
                out.println("  <div class=\"ph-section-title-row\">");
                out.println("    <h2>Work Projects</h2>");
                out.println("    <span class=\"ph-row-actions\">");
                out.println(
                                "      <button type=\"button\" class=\"ph-emoji-btn\" title=\"Add project\" onclick=\"phOpenProjectCreateModal(event)\">➕</button>");
                if (model.isSelectedProjectAvailable()) {
                        out.println(
                                        "      <button type=\"button\" class=\"ph-emoji-btn\" title=\"Edit selected project\" onclick=\"phOpenProjectEditModal(event)\">✏️</button>");
                        out.println(
                                        "      <button type=\"button\" class=\"ph-emoji-btn\" title=\"Reprioritize selected project\" onclick=\"phOpenReprioritizeProjectModal(event)\">↕️</button>");
                }
                out.println("      <a class=\"ph-facts-link\" href=\"" + factsLink(model, null, null)
                                + "\">Edit Facts</a>");
                out.println("    </span>");
                out.println("  </div>");
                printProjectCadenceGroups(out, model.getWorkProjectGroups(), "WORK", model);
                printPhasedSection(out, model.getPausedWorkProjects(), "Paused", model);
                printPhasedSection(out, model.getCompletedWorkProjects(), "Complete", model);

                out.println("  <div class=\"ph-divider\"></div>");
                out.println("  <div class=\"ph-section-title-row ph-section-title-row-sub\">");
                out.println("    <h2>Personal Projects</h2>");
                out.println("  </div>");
                printDevLabel(out, "PROJECTS PERSONAL");
                printProjectCadenceGroups(out, model.getPersonalProjectGroups(), "PERSONAL", model);
                printPhasedSection(out, model.getPausedPersonalProjects(), "Paused", model);
                printPhasedSection(out, model.getCompletedPersonalProjects(), "Complete", model);
                out.println("</div>");
        }

        private void printPatchProjectColumn(PrintWriter out, ProjectHealthPageModel model) {
                out.println("<div class=\"ph-section ph-panel\">");
                out.println("  <div class=\"ph-section-title-row\">");
                if (model.isPatchSummaryMode()) {
                        out.println("    <h2>Workspace Tags</h2>");
                } else {
                        out.println("    <h2>Tag: " + escapeHtml(model.getSelectedPatchTagLabel()) + "</h2>");
                }
                out.println("    <span class=\"ph-row-actions\"><a class=\"ph-facts-link\" href=\""
                                + factsLink(model, null, null) + "\">Edit Facts</a></span>");
                out.println("  </div>");

                if (model.isPatchSummaryMode()) {
                        out.println("  <p class=\"ph-subtle\">Select a tag to view active projects grouped by review cadence.</p>");
                        printPatchTagSummaryTable(out, model);
                        out.println("</div>");
                        return;
                }

                out.println("  <p class=\"ph-subtle\"><a class=\"ph-project-link\" href=\"ProjectHealthServlet?patchTag=\">&larr; Back to tags</a></p>");
                printProjectCadenceGroups(out, model.getPatchTagProjectGroups(), "PATCH", model);
                out.println("</div>");
        }

        private void printPatchTagSummaryTable(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <table class=\"ph-project-table\">");
                out.println("    <tr><th>Tag</th><th>Active Projects</th></tr>");
                List<ProjectTagSummaryRowModel> rows = model.getPatchTagSummaryRows();
                if (rows == null || rows.isEmpty()) {
                        out.println("    <tr><td colspan=\"2\" class=\"ph-subtle\">No tags available.</td></tr>");
                } else {
                        for (ProjectTagSummaryRowModel row : rows) {
                                String href = "ProjectHealthServlet?patchTag=" + escapeUrl(row.getTagKey());
                                out.println("    <tr>");
                                out.println("      <td><a class=\"ph-project-link\" href=\"" + href + "\">"
                                                + escapeHtml(row.getTagLabel()) + "</a></td>");
                                out.println("      <td>" + row.getActiveProjectCount() + "</td>");
                                out.println("    </tr>");
                        }
                }
                out.println("  </table>");
        }

        private void printPhasedSection(PrintWriter out, List<ProjectListItemModel> projects, String sectionLabel,
                        ProjectHealthPageModel model) {
                if (projects == null || projects.isEmpty()) {
                        return;
                }
                out.println("  <h4 class=\"ph-bucket-title\">" + escapeHtml(sectionLabel) + "</h4>");
                printSimpleProjectTable(out, projects, model);
        }

        private void printProjectCadenceGroups(PrintWriter out, List<ProjectCadenceGroupModel> groups, String section,
                        ProjectHealthPageModel model) {
                boolean renderedAny = false;
                for (ProjectCadenceGroupModel group : groups) {
                        if (group.getProjects() == null || group.getProjects().isEmpty()) {
                                continue;
                        }
                        out.println("  <h4 class=\"ph-bucket-title\">" + escapeHtml(group.getGroupLabel()) + "</h4>");
                        printDevLabel(out, "PROJECTS " + section + " " + group.getGroupKey());
                        printProjectTable(out, group.getProjects(), model);
                        renderedAny = true;
                }
                if (!renderedAny) {
                        out.println("  <p class=\"ph-subtle\">No projects available.</p>");
                }
        }

        private void printProjectTable(PrintWriter out, List<ProjectListItemModel> projects,
                        ProjectHealthPageModel model) {
                out.println("  <table class=\"ph-project-table\">");
                out.println("    <tr><th>Project</th><th>Health</th><th>Actions</th></tr>");
                if (projects.isEmpty()) {
                        out.println("    <tr><td colspan=\"3\" class=\"ph-subtle\">No projects available.</td></tr>");
                }
                for (ProjectListItemModel item : projects) {
                        String rowClass = item.isSelected() ? " class=\"ph-selected\"" : "";
                        String projectHref = projectSelectHref(model, item.getProjectId());
                        out.println("    <tr" + rowClass + ">");
                        out.println("      <td><a class=\"ph-project-link\" href=\"" + projectHref + "\">"
                                        + escapeHtml(item.getProjectName()) + "</a></td>");

                        String healthClass = "ph-health-ok";
                        String healthIcon = "●";
                        if (item.getHealthLevel() == ProjectListItemModel.HealthLevel.ATTENTION_NEEDED) {
                                healthClass = "ph-health-bad";
                                healthIcon = "!";
                        } else if (item.getHealthLevel() == ProjectListItemModel.HealthLevel.NEEDS_REVIEW) {
                                healthClass = "ph-health-warn";
                                healthIcon = "~";
                        }
                        out.println("      <td><span class=\"ph-health " + healthClass + "\" title=\"overdue: "
                                        + item.getOverdueOpenCount() + ", undated: " + item.getUndatedOpenCount()
                                        + "\">"
                                        + healthIcon + " " + escapeHtml(item.getHealthLabel()) + "</span></td>");

                        out.println("      <td><span class=\"ph-row-actions\">");
                        out.println(
                                        "        <button class=\"ph-mini-btn\" type=\"button\" title=\"Reprioritize\" onclick=\"phOpenReprioritizeProjectModalFor("
                                                        + item.getProjectId() + ", event)\">↕️</button>");
                        out.println("        <a class=\"ph-mini-btn-link\" title=\"Select\" href=\"" + projectHref
                                        + "\">→</a>");
                        out.println("      </span></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printSimpleProjectTable(PrintWriter out, List<ProjectListItemModel> projects,
                        ProjectHealthPageModel model) {
                out.println("  <table class=\"ph-project-table\">");
                out.println("    <tr><th>Project</th><th>Actions</th></tr>");
                for (ProjectListItemModel item : projects) {
                        String rowClass = item.isSelected() ? " class=\"ph-selected\"" : "";
                        String projectHref = projectSelectHref(model, item.getProjectId());
                        out.println("    <tr" + rowClass + ">");
                        out.println("      <td><a class=\"ph-project-link\" href=\"" + projectHref
                                        + "\">" + escapeHtml(item.getProjectName()) + "</a></td>");
                        out.println("      <td><span class=\"ph-row-actions\">");
                        out.println(
                                        "        <button class=\"ph-mini-btn\" type=\"button\" title=\"Reprioritize\" onclick=\"phOpenReprioritizeProjectModalFor("
                                                        + item.getProjectId() + ", event)\">↕️</button>");
                        out.println("        <a class=\"ph-mini-btn-link\" title=\"Select\" href=\"" + projectHref
                                        + "\">→</a>");
                        out.println("      </span></td>");
                        out.println("    </tr>");
                }
                out.println("  </table>");
        }

        private void printFactDefinitionsColumn(PrintWriter out, ProjectHealthPageModel model) {
                out.println("<div class=\"ph-section ph-panel\">");
                out.println("  <div class=\"ph-section-title-row\">");
                out.println("    <h2>Project Facts</h2>");
                out.println("  </div>");
                out.println(
                                "  <p class=\"ph-subtle\">Workspace-scoped fact definitions grouped by fact group.</p>");

                if (model.getFactsMessage() != null && model.getFactsMessage().trim().length() > 0) {
                        String messageClass = model.isFactsMessageError() ? "ph-facts-message-error"
                                        : "ph-facts-message-ok";
                        out.println("  <div class=\"ph-facts-message " + messageClass + "\">"
                                        + escapeHtml(model.getFactsMessage()) + "</div>");
                }

                List<ProjectFactDefinition> facts = model.getFactDefinitions();
                if (facts == null || facts.isEmpty()) {
                        out.println("  <table class=\"ph-project-table\">");
                        out.println("    <tr><th>Group</th><th>Code</th><th>Label</th><th>Type</th><th>Active</th></tr>");
                        out.println("    <tr><td colspan=\"5\" class=\"ph-subtle\">No fact definitions yet.</td></tr>");
                        out.println("    <tr class=\"ph-fact-add-row\"><td colspan=\"5\"><a class=\"ph-project-link\" href=\""
                                        + factsLink(model, null, model.getSelectedFactGroup())
                                        + "\">+ Add first fact</a></td></tr>");
                        out.println("  </table>");
                        out.println("</div>");
                        return;
                }

                out.println("  <table class=\"ph-project-table\">");
                out.println("    <tr><th>Group</th><th>Code</th><th>Label</th><th>Type</th><th>Active</th></tr>");
                String currentGroup = null;
                for (ProjectFactDefinition fact : facts) {
                        String factGroup = n(fact.getFactGroup());
                        if (currentGroup != null && !currentGroup.equalsIgnoreCase(factGroup)) {
                                out.println("    <tr class=\"ph-fact-add-row\"><td colspan=\"5\"><a class=\"ph-project-link\" href=\""
                                                + factsLink(model, null, currentGroup) + "\">+ Add fact in "
                                                + escapeHtml(currentGroup)
                                                + "</a></td></tr>");
                        }
                        currentGroup = factGroup;

                        boolean selected = model.getSelectedFactDefinitionId() != null
                                        && model.getSelectedFactDefinitionId().intValue() == fact
                                                        .getProjectFactDefinitionId();
                        out.println("    <tr" + (selected ? " class=\"ph-selected\"" : "") + ">");
                        out.println("      <td><a class=\"ph-project-link\" href=\""
                                        + factsLink(model, Integer.valueOf(fact.getProjectFactDefinitionId()), null)
                                        + "\">" + escapeHtml(factGroup) + "</a></td>");
                        out.println("      <td>" + escapeHtml(n(fact.getFactCode())) + "</td>");
                        out.println("      <td>" + escapeHtml(n(fact.getFactLabel())) + "</td>");
                        out.println("      <td>" + escapeHtml(n(fact.getFactInputType())) + "</td>");
                        out.println("      <td>"
                                        + (ProjectFactDefinition.ACTIVE_YES.equalsIgnoreCase(n(fact.getActive())) ? "Y"
                                                        : "N")
                                        + "</td>");
                        out.println("    </tr>");
                }
                if (currentGroup != null && currentGroup.length() > 0) {
                        out.println("    <tr class=\"ph-fact-add-row\"><td colspan=\"5\"><a class=\"ph-project-link\" href=\""
                                        + factsLink(model, null, currentGroup) + "\">+ Add fact in "
                                        + escapeHtml(currentGroup)
                                        + "</a></td></tr>");
                }
                out.println("  </table>");
                out.println("</div>");
        }

        private void printFactEditorColumn(PrintWriter out, ProjectHealthPageModel model) {
                ProjectFactDefinition selected = model.getSelectedFactDefinition();
                String factGroup = selected != null ? n(selected.getFactGroup()) : n(model.getSelectedFactGroup());
                String factCode = selected != null ? n(selected.getFactCode()) : "";
                String factLabel = selected != null ? n(selected.getFactLabel()) : "";
                String factDescription = selected != null ? n(selected.getFactDescription()) : "";
                String factInputType = selected != null ? n(selected.getFactInputType())
                                : ProjectFactDefinition.INPUT_TYPE_BOOLEAN;
                int displayOrder = selected != null ? selected.getDisplayOrder() : 0;
                String active = selected != null ? n(selected.getActive()) : ProjectFactDefinition.ACTIVE_YES;

                out.println("<div class=\"ph-section ph-panel\">");
                out.println("  <h2>Fact Editor</h2>");
                out.println("  <div class=\"ph-form-actions\">");
                out.println("    <a class=\"ph-btn\" href=\"ProjectHealthServlet?action=downloadFactsCsv\">Download Facts CSV</a>");
                out.println("  </div>");
                out.println("  <form method=\"POST\" action=\"ProjectHealthServlet\" enctype=\"multipart/form-data\">");
                out.println("    <input type=\"hidden\" name=\"action\" value=\"uploadFactsCsv\" />");
                out.println("    <div class=\"ph-form-field\"><label>Upload Facts CSV</label>");
                out.println("    <input type=\"file\" name=\"factsCsvFile\" accept=\".csv,text/csv\" /></div>");
                out.println("    <div class=\"ph-form-actions\">");
                out.println("      <button type=\"submit\" class=\"ph-btn\">Upload CSV</button>");
                out.println("    </div>");
                out.println("  </form>");
                out.println("  <div class=\"ph-divider\"></div>");
                out.println("  <form method=\"POST\" action=\"ProjectHealthServlet\">");
                out.println("    <input type=\"hidden\" name=\"action\" value=\"saveFactDefinition\" />");
                out.println("    <input type=\"hidden\" name=\"factDefinitionId\" value=\""
                                + (selected == null ? "" : selected.getProjectFactDefinitionId()) + "\" />");

                out.println("    <div class=\"ph-form-field\"><label>Fact Group</label>");
                out.println("    <input type=\"text\" name=\"factGroup\" value=\"" + escapeHtml(factGroup)
                                + "\" maxlength=\"60\" /></div>");

                out.println("    <div class=\"ph-form-field\"><label>Fact Code</label>");
                out.println("    <input type=\"text\" name=\"factCode\" value=\"" + escapeHtml(factCode)
                                + "\" maxlength=\"80\" /></div>");

                out.println("    <div class=\"ph-form-field\"><label>Fact Label</label>");
                out.println("    <input type=\"text\" name=\"factLabel\" value=\"" + escapeHtml(factLabel)
                                + "\" maxlength=\"200\" /></div>");

                out.println("    <div class=\"ph-form-field\"><label>Fact Description</label>");
                out.println("    <textarea name=\"factDescription\" rows=\"4\" maxlength=\"1200\">"
                                + escapeHtml(factDescription) + "</textarea></div>");

                out.println("    <div class=\"ph-form-field\"><label>Fact Input Type</label>");
                out.println("    <select name=\"factInputType\">");
                printFactInputTypeOption(out, factInputType, ProjectFactDefinition.INPUT_TYPE_BOOLEAN);
                printFactInputTypeOption(out, factInputType, ProjectFactDefinition.INPUT_TYPE_SELECT);
                printFactInputTypeOption(out, factInputType, ProjectFactDefinition.INPUT_TYPE_TEXT);
                printFactInputTypeOption(out, factInputType, ProjectFactDefinition.INPUT_TYPE_DATE);
                printFactInputTypeOption(out, factInputType, ProjectFactDefinition.INPUT_TYPE_NUMBER);
                out.println("    </select></div>");

                out.println("    <div class=\"ph-form-field\"><label>Display Order</label>");
                out.println("    <input type=\"number\" name=\"displayOrder\" value=\"" + displayOrder + "\" /></div>");

                out.println("    <div class=\"ph-form-field\"><label>Active</label>");
                out.println("    <select name=\"active\">");
                out.println("      <option value=\"Y\""
                                + ("Y".equalsIgnoreCase(active) ? " selected" : "") + ">Y</option>");
                out.println("      <option value=\"N\""
                                + ("N".equalsIgnoreCase(active) ? " selected" : "") + ">N</option>");
                out.println("    </select></div>");

                out.println("    <div class=\"ph-form-actions\">");
                out.println("      <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Save Fact</button>");
                out.println("      <a class=\"ph-btn\" href=\"" + factsLink(model, null, null) + "\">New</a>");
                out.println("    </div>");
                out.println("  </form>");

                if (selected != null && ProjectFactDefinition.ACTIVE_YES.equalsIgnoreCase(active)) {
                        out.println("  <div class=\"ph-divider\"></div>");
                        out.println("  <form method=\"POST\" action=\"ProjectHealthServlet\" onsubmit=\"return confirm('Deactivate this fact?');\">");
                        out.println("    <input type=\"hidden\" name=\"action\" value=\"deactivateFactDefinition\" />");
                        out.println("    <input type=\"hidden\" name=\"factDefinitionId\" value=\""
                                        + selected.getProjectFactDefinitionId() + "\" />");
                        out.println("    <button type=\"submit\" class=\"ph-btn\">Deactivate</button>");
                        out.println("  </form>");
                }
                out.println("</div>");
        }

        private void printReportColumn(PrintWriter out, AppReq appReq, ProjectHealthPageModel model) {
                out.println("<div class=\"ph-section ph-panel\">");
                printDevLabel(out, "PROJECT REPORT");
                boolean showPrivateActionAreas = model.getContextWorkspaceId() != null
                                && model.isSelectedProjectAvailable()
                                && model.getSelectedPrivateProject() != null;
                if (model.getContextWorkspaceId() != null && model.isSelectedProjectAvailable()) {
                        printPrivateWorkProjectSection(out, model);
                }
                if (showPrivateActionAreas) {
                        printQuickCaptureSection(out, model);
                }

                if (model.getContextWorkspaceId() != null && model.isSelectedProjectAvailable()) {
                        printOpenActionsSection(out, model);
                }

                Project project = loadSelectedProject(appReq, model);
                if (project != null && showPrivateActionAreas) {
                        printProjectDefinitionSection(out, model, project);
                }

                if (model.getContextWorkspaceId() != null && model.isSelectedProjectAvailable()) {
                        printProjectFactsSection(out, model);
                }

                out.println("  <div class=\"ph-section-title-row\">");
                out.println("    <h2>Project Report</h2>");
                out.println(
                                "    <button type=\"button\" class=\"ph-btn\" onclick=\"phCopyReport(event)\">Copy Report</button>");
                out.println("  </div>");

                if (!model.isSelectedProjectAvailable()) {
                        out.println("  <p class=\"ph-subtle\">Select a project to view a report.</p>");
                        out.println("</div>");
                        return;
                }

                ProjectReportModel report = model.getReport();
                out.println("  <div class=\"ph-brief-grid\">");
                out.println("    <div class=\"ph-key\">Project</div><div class=\"ph-val\">"
                                + escapeHtml(report.getProjectName()) + "</div>");
                out.println("    <div class=\"ph-key\">Tags</div><div class=\"ph-val\">"
                                + escapeHtml(report.getCategory())
                                + "</div>");
                out.println("    <div class=\"ph-key\">Status</div><div class=\"ph-val\">"
                                + escapeHtml(report.getPhase())
                                + "</div>");
                out.println("    <div class=\"ph-key\">Description</div><div class=\"ph-val\">"
                                + escapeHtml(report.getDescription()) + "</div>");
                out.println("  </div>");

                out.println("  <h3>Recent Completed Activity</h3>");
                printReportActionList(out, report.getRecentCompleted(), "No recent completed activity.");

                out.println("  <h3>Current Open Scheduled Actions</h3>");
                printReportActionList(out, report.getScheduledOpen(), "No scheduled open actions.");

                out.println("  <h3 id=\"phUnscheduledActions\">Current Unscheduled / Backlog Actions</h3>");
                printReportActionList(out, report.getUnscheduledOpen(), "No unscheduled open actions.");

                out.println("  <h3>Open Project Issues</h3>");
                printReportActionList(out, report.getOpenProjectIssues(), "No open project issues.");

                out.println("  <h3>Project Narrative (Last 90 Days)</h3>");
                printReportActionList(out, report.getRecentNarratives(), "No narrative entries in the last 90 days.");

                out.println("  <h3>What Needs To Be Done Next</h3>");
                out.println("  <ul class=\"ph-list\">");
                for (String recommendation : report.getNextRecommendations()) {
                        out.println("    <li>" + escapeHtml(recommendation) + "</li>");
                }
                out.println("  </ul>");

                out.println("  <h3>Current Focus</h3>");
                out.println("  <p>" + escapeHtml(n(report.getCurrentFocus()).trim().length() == 0
                                ? "(none)"
                                : report.getCurrentFocus()) + "</p>");

                out.println("  <h3>Project Outcome</h3>");
                out.println("  <p>" + escapeHtml(n(report.getProjectOutcome()).trim().length() == 0
                                ? "(none)"
                                : report.getProjectOutcome()) + "</p>");

                out.println("  <h3>Success Criteria</h3>");
                List<String> successCriteria = splitNonEmptyLines(report.getSuccessCriteria());
                if (successCriteria.isEmpty()) {
                        out.println("  <p>(none)</p>");
                } else {
                        out.println("  <ul class=\"ph-list\">");
                        for (String criterion : successCriteria) {
                                out.println("    <li>" + escapeHtml(criterion) + "</li>");
                        }
                        out.println("  </ul>");
                }

                out.println("  <h3>Copy-Friendly Briefing</h3>");
                out.println("  <pre id=\"phReportText\" class=\"ph-report-block\">" + escapeHtml(report.getReportText())
                                + "</pre>");
                out.println("</div>");
        }

        private void printPrivateWorkProjectSection(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <div class=\"ph-private-context\">");

                List<Project> linkedPrivateProjects = model.getLinkedPrivateProjects();
                if (linkedPrivateProjects == null) {
                        linkedPrivateProjects = new ArrayList<Project>();
                }
                List<Project> candidatePrivateProjects = model.getCandidatePrivateProjects();
                if (candidatePrivateProjects == null) {
                        candidatePrivateProjects = new ArrayList<Project>();
                }
                Project selectedPrivateProject = model.getSelectedPrivateProject();
                boolean renderedInlineAddMore = false;

                if (linkedPrivateProjects.isEmpty()) {
                        out.println("    <div class=\"ph-context-row\">");
                        out.println("      <span class=\"ph-context-label\">Current target</span>");
                        out.println("      <span class=\"ph-context-empty\">none linked</span>");
                        out.println("    </div>");
                } else if (linkedPrivateProjects.size() == 1) {
                        Project linkedProject = selectedPrivateProject == null ? linkedPrivateProjects.get(0)
                                        : selectedPrivateProject;
                        out.println("    <div class=\"ph-context-row\">");
                        out.println("      <span class=\"ph-context-label\">Current target</span>");
                        out.println("      <span class=\"ph-context-project\"><strong>"
                                        + escapeHtml(linkedProject.getProjectName()) + "</strong></span>");
                        printLinkPrivateProjectForm(out, model, linkedPrivateProjects, candidatePrivateProjects, true);
                        renderedInlineAddMore = true;
                        out.println("    </div>");
                } else {
                        out.println("    <form method=\"GET\" action=\"ProjectHealthServlet\" class=\"ph-inline-form ph-inline-form-row\">");
                        out.println("      <input type=\"hidden\" name=\"projectId\" value=\""
                                        + model.getSelectedProjectId() + "\" />");
                        if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                                out.println("      <input type=\"hidden\" name=\"patchTag\" value=\""
                                                + escapeHtml(model.getSelectedPatchTagKey()) + "\" />");
                        }
                        out.println("      <span class=\"ph-context-label\">Current target</span>");
                        out.println("      <div class=\"ph-form-field ph-form-field-inline\">");
                        out.println("        <select name=\"privateProjectId\">");
                        for (Project privateProject : linkedPrivateProjects) {
                                boolean selected = model.getSelectedPrivateProjectId() != null
                                                && model.getSelectedPrivateProjectId().intValue() == privateProject
                                                                .getProjectId();
                                out.println("          <option value=\"" + privateProject.getProjectId() + "\""
                                                + (selected ? " selected" : "") + ">"
                                                + escapeHtml(privateProject.getProjectName()) + "</option>");
                        }
                        out.println("        </select></div>");
                        out.println("      <div class=\"ph-form-actions ph-form-actions-inline\">");
                        out.println("        <button type=\"submit\" class=\"ph-btn\">Use Target</button>");
                        out.println("      </div>");
                        out.println("    </form>");
                }

                if (!renderedInlineAddMore) {
                        printLinkPrivateProjectForm(out, model, linkedPrivateProjects, candidatePrivateProjects, false);
                }
                out.println("  </div>");
        }

        private void printLinkPrivateProjectForm(PrintWriter out, ProjectHealthPageModel model,
                        List<Project> linkedPrivateProjects, List<Project> candidatePrivateProjects,
                        boolean inlineSummary) {
                List<Project> availableToLink = new ArrayList<Project>();
                for (Project candidateProject : candidatePrivateProjects) {
                        if (candidateProject == null) {
                                continue;
                        }
                        boolean alreadyLinked = false;
                        for (Project linkedProject : linkedPrivateProjects) {
                                if (linkedProject != null
                                                && linkedProject.getProjectId() == candidateProject.getProjectId()) {
                                        alreadyLinked = true;
                                        break;
                                }
                        }
                        if (!alreadyLinked) {
                                availableToLink.add(candidateProject);
                        }
                }

                if (availableToLink.isEmpty()) {
                        return;
                }

                if (!linkedPrivateProjects.isEmpty()) {
                        out.println("    <details class=\"ph-add-more" + (inlineSummary ? " ph-add-more-inline" : "")
                                        + "\">");
                        out.println("      <summary>Add more</summary>");
                }
                out.println("    <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-inline-form ph-inline-form-row\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"linkPrivateProjectToSharedProject\" />");
                out.println("      <input type=\"hidden\" name=\"projectId\" value=\"" + model.getSelectedProjectId()
                                + "\" />");
                if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        out.println("      <input type=\"hidden\" name=\"patchTag\" value=\""
                                        + escapeHtml(model.getSelectedPatchTagKey()) + "\" />");
                }
                out.println("      <span class=\"ph-context-label\">Add target</span>");
                out.println("      <div class=\"ph-form-field ph-form-field-inline\">");
                out.println("        <select name=\"privateProjectId\">");
                for (Project privateProject : availableToLink) {
                        boolean selected = model.getSelectedPrivateProjectId() != null
                                        && model.getSelectedPrivateProjectId().intValue() == privateProject
                                                        .getProjectId();
                        out.println("          <option value=\"" + privateProject.getProjectId() + "\""
                                        + (selected ? " selected" : "") + ">"
                                        + escapeHtml(privateProject.getProjectName()) + "</option>");
                }
                out.println("        </select></div>");
                out.println("      <div class=\"ph-form-actions ph-form-actions-inline\">");
                out.println("        <button type=\"submit\" class=\"ph-btn\">Link Project</button>");
                out.println("      </div>");
                out.println("    </form>");
                if (!linkedPrivateProjects.isEmpty()) {
                        out.println("    </details>");
                }
        }

        private void printQuickCaptureSection(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <div class=\"ph-quick-capture\">");
                out.println("    <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-quick-capture-form ph-inline-form-row\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"quickCapture\" />");
                out.println("      <input type=\"hidden\" name=\"projectId\" value=\""
                                + model.getSelectedProjectId() + "\" />");
                if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        out.println("      <input type=\"hidden\" name=\"patchTag\" value=\""
                                        + escapeHtml(model.getSelectedPatchTagKey()) + "\" />");
                }
                if (model.getSelectedPrivateProjectId() != null && model.getSelectedPrivateProjectId().intValue() > 0) {
                        out.println("      <input type=\"hidden\" name=\"privateProjectId\" value=\""
                                        + model.getSelectedPrivateProjectId().intValue() + "\" />");
                }
                out.println("      <span class=\"ph-context-label\">Quick Capture</span>");
                out.println("      <div class=\"ph-form-field ph-form-field-inline\">");
                out.println("        <div class=\"ph-capture-input-container\">");
                out.println("          <input type=\"text\" id=\"phQuickCaptureInput\" name=\"sentenceInput\" value=\"\" autocomplete=\"off\""
                                + " placeholder=\"I will identify completed AART testing work next Tuesday for 20 minutes\" />");
                out.println("          <div id=\"phQuickCaptureSuggestions\" class=\"ph-capture-suggestions\"></div>");
                out.println("        </div>");
                out.println("      </div>");
                out.println("      <div class=\"ph-form-actions ph-form-actions-inline\">");
                out.println("        <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Save</button>");
                out.println("      </div>");
                out.println("    </form>");
                out.println("  </div>");
        }

        private void printOpenActionsSection(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <div class=\"ph-open-actions\">");
                out.println("    <h3>Open Actions</h3>");
                if (model.isOpenActionsNeedsPrivateTargetSelection()) {
                        out.println(
                                        "    <p class=\"ph-subtle\">Link/select a private project before adopting actions.</p>");
                }

                printOpenActionBucket(out, model, "Scheduled", model.getOpenScheduledActions(), true);
                printOpenActionBucket(out, model, "Unscheduled", model.getOpenUnscheduledActions(), false);
                out.println("  </div>");
        }

        private void printOpenActionBucket(PrintWriter out, ProjectHealthPageModel model, String title,
                        List<ProjectHealthPageModel.OpenActionItemModel> items, boolean scheduled) {
                out.println("    <h4 class=\"ph-open-actions-bucket\">" + escapeHtml(title) + "</h4>");
                if (items == null || items.isEmpty()) {
                        out.println("    <p class=\"ph-subtle\">No " + (scheduled ? "scheduled" : "unscheduled")
                                        + " open actions.</p>");
                        return;
                }

                out.println("    <ul class=\"ph-open-actions-list\">");
                for (ProjectHealthPageModel.OpenActionItemModel item : items) {
                        out.println("      <li class=\"ph-open-action-item\">");
                        out.println("        <div class=\"ph-open-action-main\">");
                        out.println("          <span class=\"ph-open-action-check\">[ ]</span>");
                        out.println("          <span class=\"ph-open-action-sentence\">" + n(item.getSentenceHtml())
                                        + "</span>");
                        String metadata = buildOpenActionMeta(item);
                        if (metadata.length() > 0) {
                                out.println("          <span class=\"ph-open-action-meta\">" + escapeHtml(metadata)
                                                + "</span>");
                        }
                        out.println("        </div>");

                        out.println("        <div class=\"ph-open-action-actions\">");
                        if (item.isLinkedToSelectedPrivate()) {
                                out.println("          <span class=\"ph-open-action-linked\">Linked</span>");
                        } else if (model.getSelectedPrivateProjectId() != null
                                        && model.getSelectedPrivateProjectId().intValue() > 0) {
                                out.println("          <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-inline-form\">");
                                out.println("            <input type=\"hidden\" name=\"action\" value=\"adoptSharedOpenAction\" />");
                                out.println("            <input type=\"hidden\" name=\"projectId\" value=\""
                                                + model.getSelectedProjectId() + "\" />");
                                out.println("            <input type=\"hidden\" name=\"actionNextId\" value=\""
                                                + item.getActionNextId() + "\" />");
                                appendSharedCockpitHiddenContextFields(out, model);
                                out.println("            <button type=\"submit\" class=\"ph-link-btn\">Adopt</button>");
                                out.println("          </form>");
                        } else {
                                out.println("          <span class=\"ph-open-action-linked\">Adopt</span>");
                        }

                        out.println("          <a class=\"ph-link-btn\" href=\""
                                        + openActionEditHref(model, item.getActionNextId()) + "\">Edit</a>");

                        out.println("          <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-inline-form\">");
                        out.println("            <input type=\"hidden\" name=\"action\" value=\"cancelSharedOpenAction\" />");
                        out.println("            <input type=\"hidden\" name=\"projectId\" value=\""
                                        + model.getSelectedProjectId() + "\" />");
                        out.println("            <input type=\"hidden\" name=\"actionNextId\" value=\""
                                        + item.getActionNextId() + "\" />");
                        appendSharedCockpitHiddenContextFields(out, model);
                        out.println(
                                        "            <button type=\"submit\" class=\"ph-link-btn\" onclick=\"return confirm('Cancel this shared action?');\">Cancel</button>");
                        out.println("          </form>");
                        out.println("        </div>");

                        if (model.getOpenActionEditActionNextId() != null
                                        && model.getOpenActionEditActionNextId().intValue() == item
                                                        .getActionNextId()) {
                                printOpenActionEditForm(out, model, item);
                        }
                        out.println("      </li>");
                }
                out.println("    </ul>");
        }

        private void printOpenActionEditForm(PrintWriter out, ProjectHealthPageModel model,
                        ProjectHealthPageModel.OpenActionItemModel item) {
                out.println("        <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-open-action-edit\">");
                out.println("          <input type=\"hidden\" name=\"action\" value=\"saveSharedOpenActionEdit\" />");
                out.println("          <input type=\"hidden\" name=\"projectId\" value=\""
                                + model.getSelectedProjectId() + "\" />");
                out.println("          <input type=\"hidden\" name=\"actionNextId\" value=\""
                                + item.getActionNextId() + "\" />");
                appendSharedCockpitHiddenContextFields(out, model);

                out.println("          <label>Who</label>");
                out.println("          <select name=\"actorContactId\">");
                for (ProjectHealthPageModel.OpenActionActorOptionModel option : model.getOpenActionActorOptions()) {
                        boolean selected = (option.getContactId() == null && item.getActorContactId() == null)
                                        || (option.getContactId() != null && item.getActorContactId() != null
                                                        && option.getContactId().intValue() == item.getActorContactId()
                                                                        .intValue());
                        out.println("            <option value=\""
                                        + (option.getContactId() == null ? "" : option.getContactId().intValue())
                                        + "\"" + (selected ? " selected" : "") + ">"
                                        + escapeHtml(option.getLabel()) + "</option>");
                }
                out.println("          </select>");

                out.println("          <label>Action Type</label>");
                out.println("          <select name=\"nextActionType\">");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL, "will");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.MIGHT, "might");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WOULD_LIKE_TO,
                                "would like to");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL_CONTACT,
                                "will contact");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL_MEET,
                                "will meet");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL_REVIEW,
                                "will review");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL_DOCUMENT,
                                "will document");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WILL_FOLLOW_UP,
                                "will follow up");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.COMMITTED_TO,
                                "committed");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.GOAL, "goal");
                printOpenActionTypeOption(out, item.getNextActionType(), ProjectNextActionType.WAITING, "waiting");
                out.println("          </select>");

                out.println("          <label>Description</label>");
                out.println("          <input type=\"text\" name=\"nextDescription\" value=\""
                                + escapeHtml(item.getNextDescription()) + "\" />");

                out.println("          <div class=\"ph-open-action-edit-grid\">");
                out.println("            <div><label>Date</label><input type=\"text\" name=\"nextActionDate\" value=\""
                                + escapeHtml(item.getNextActionDateInput()) + "\" /></div>");
                out.println(
                                "            <div><label>Estimate (mins)</label><input type=\"number\" min=\"0\" step=\"1\" name=\"nextTimeEstimate\" value=\""
                                                + (item.getNextTimeEstimate() == null ? ""
                                                                : Integer.toString(item.getNextTimeEstimate()
                                                                                .intValue()))
                                                + "\" /></div>");
                out.println("            <div><label>Priority</label><input type=\"number\" step=\"1\" name=\"priorityLevel\" value=\""
                                + item.getPriorityLevel() + "\" /></div>");
                out.println(
                                "            <div><label>Order</label><input type=\"number\" step=\"1\" name=\"completionOrder\" value=\""
                                                + item.getCompletionOrder() + "\" /></div>");
                out.println("          </div>");

                out.println("          <div class=\"ph-open-action-edit-actions\">");
                out.println("            <button type=\"submit\" class=\"ph-btn ph-btn-primary ph-btn-small\">Save</button>");
                out.println("            <a class=\"ph-btn ph-btn-small\" href=\""
                                + openActionBaseHref(model) + "\">Cancel</a>");
                out.println("          </div>");
                out.println("        </form>");
        }

        private void printOpenActionTypeOption(PrintWriter out, String selectedType, String value, String label) {
                boolean selected = value.equals(n(selectedType));
                out.println("            <option value=\"" + value + "\"" + (selected ? " selected" : "")
                                + ">" + escapeHtml(label) + "</option>");
        }

        private void printProjectFactsSection(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <div class=\"ph-project-facts\">");
                out.println("    <h3>Project Facts</h3>");

                List<ProjectHealthPageModel.SharedProjectFactGroupModel> groups = model.getSharedProjectFactGroups();
                if (groups == null || groups.isEmpty()) {
                        out.println("    <p class=\"ph-subtle\">No active boolean facts for this workspace.</p>");
                        out.println("  </div>");
                        return;
                }

                List<ProjectHealthPageModel.SharedProjectFactGroupModel> nonEmptyGroups = new ArrayList<ProjectHealthPageModel.SharedProjectFactGroupModel>();
                for (ProjectHealthPageModel.SharedProjectFactGroupModel group : groups) {
                        if (group != null && group.getItems() != null && !group.getItems().isEmpty()) {
                                nonEmptyGroups.add(group);
                        }
                }

                if (nonEmptyGroups.isEmpty()) {
                        out.println("    <p class=\"ph-subtle\">No active boolean facts for this workspace.</p>");
                } else {
                        out.println("    <div class=\"ph-project-fact-tabs\" role=\"tablist\">");
                        for (int tabIndex = 0; tabIndex < nonEmptyGroups.size(); tabIndex++) {
                                ProjectHealthPageModel.SharedProjectFactGroupModel group = nonEmptyGroups.get(tabIndex);
                                String tabId = "phFactTab_" + tabIndex;
                                String panelId = "phFactPanel_" + tabIndex;
                                String factGroupName = n(group.getFactGroup()).trim();
                                out.println("      <button type=\"button\" class=\"ph-project-fact-tab"
                                                + (tabIndex == 0 ? " is-active" : "")
                                                + "\" data-ph-fact-tab=\"" + panelId + "\" id=\"" + tabId
                                                + "\" data-ph-fact-group=\"" + escapeHtml(factGroupName)
                                                + "\" role=\"tab\" aria-controls=\"" + panelId + "\""
                                                + (tabIndex == 0 ? " aria-selected=\"true\""
                                                                : " aria-selected=\"false\"")
                                                + ">"
                                                + escapeHtml(group.getFactGroup()) + " (" + group.getCheckedCount()
                                                + "/"
                                                + group.getTotalCount() + ")</button>");
                        }
                        out.println("    </div>");

                        out.println("    <div class=\"ph-project-fact-panels\">");
                        for (int tabIndex = 0; tabIndex < nonEmptyGroups.size(); tabIndex++) {
                                ProjectHealthPageModel.SharedProjectFactGroupModel group = nonEmptyGroups.get(tabIndex);
                                String tabId = "phFactTab_" + tabIndex;
                                String panelId = "phFactPanel_" + tabIndex;
                                out.println("      <div class=\"ph-project-fact-group"
                                                + (tabIndex == 0 ? " is-active" : "")
                                                + "\" id=\"" + panelId + "\" role=\"tabpanel\" aria-labelledby=\""
                                                + tabId + "\">");
                                out.println("        <ul class=\"ph-project-fact-list\">");
                                for (ProjectHealthPageModel.SharedProjectFactItemModel item : group.getItems()) {
                                        String factCheckedId = "phFactChecked_" + item.getProjectFactDefinitionId();
                                        out.println("          <li class=\"ph-project-fact-item\">");
                                        out.println("            <form method=\"POST\" action=\"ProjectHealthServlet\" class=\"ph-project-fact-form\">");
                                        out.println("              <input type=\"hidden\" name=\"action\" value=\"toggleSharedProjectFact\" />");
                                        out.println("              <input type=\"hidden\" name=\"projectId\" value=\""
                                                        + model.getSelectedProjectId() + "\" />");
                                        out.println("              <input type=\"hidden\" name=\"factDefinitionId\" value=\""
                                                        + item.getProjectFactDefinitionId() + "\" />");
                                        out.println("              <input type=\"hidden\" id=\"" + factCheckedId
                                                        + "\" name=\"factChecked\" value=\""
                                                        + (item.isChecked() ? "Y" : "N") + "\" />");
                                        appendSharedCockpitHiddenContextFields(out, model);
                                        out.println("              <label class=\"ph-project-fact-label\">");
                                        out.println("                <input type=\"checkbox\""
                                                        + (item.isChecked() ? " checked" : "")
                                                        + " onchange=\"document.getElementById('" + factCheckedId
                                                        + "').value=this.checked?'Y':'N';this.form.submit();\" />");
                                        out.println("                <span>" + escapeHtml(item.getFactLabel())
                                                        + "</span>");
                                        out.println("              </label>");
                                        out.println("            </form>");
                                        out.println("          </li>");
                                }
                                out.println("        </ul>");
                                out.println("      </div>");
                        }
                        out.println("    </div>");
                }
                out.println("  </div>");
        }

        private String buildOpenActionMeta(ProjectHealthPageModel.OpenActionItemModel item) {
                List<String> bits = new ArrayList<String>();
                if (item.getNextActionDateLabel() != null && item.getNextActionDateLabel().trim().length() > 0) {
                        bits.add(item.getNextActionDateLabel().trim());
                }
                if (item.getNextTimeEstimateLabel() != null && item.getNextTimeEstimateLabel().trim().length() > 0) {
                        bits.add(item.getNextTimeEstimateLabel().trim());
                }
                if (item.getLinkedPrivateActionNextId() != null) {
                        bits.add("linked");
                }
                if (item.getDeadlineDateLabel() != null && item.getDeadlineDateLabel().trim().length() > 0) {
                        bits.add("deadline " + item.getDeadlineDateLabel().trim());
                }
                if (item.getTargetDateLabel() != null && item.getTargetDateLabel().trim().length() > 0) {
                        bits.add("target " + item.getTargetDateLabel().trim());
                }
                if (bits.isEmpty()) {
                        return "";
                }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < bits.size(); i++) {
                        if (i > 0) {
                                sb.append(" · ");
                        }
                        sb.append(bits.get(i));
                }
                return sb.toString();
        }

        private void appendSharedCockpitHiddenContextFields(PrintWriter out, ProjectHealthPageModel model) {
                if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        out.println("            <input type=\"hidden\" name=\"patchTag\" value=\""
                                        + escapeHtml(model.getSelectedPatchTagKey()) + "\" />");
                }
                if (model.getSelectedPrivateProjectId() != null && model.getSelectedPrivateProjectId().intValue() > 0) {
                        out.println("            <input type=\"hidden\" name=\"privateProjectId\" value=\""
                                        + model.getSelectedPrivateProjectId().intValue() + "\" />");
                }
        }

        private String openActionBaseHref(ProjectHealthPageModel model) {
                StringBuilder href = new StringBuilder("ProjectHealthServlet?projectId=")
                                .append(model.getSelectedProjectId());
                if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        href.append("&patchTag=").append(escapeUrl(model.getSelectedPatchTagKey()));
                }
                if (model.getSelectedPrivateProjectId() != null && model.getSelectedPrivateProjectId().intValue() > 0) {
                        href.append("&privateProjectId=").append(model.getSelectedPrivateProjectId().intValue());
                }
                return href.toString();
        }

        private String openActionEditHref(ProjectHealthPageModel model, int actionNextId) {
                return openActionBaseHref(model) + "&openActionEditId=" + actionNextId;
        }

        private void printProjectDefinitionSection(PrintWriter out, ProjectHealthPageModel model, Project project) {
                out.println("  <div class=\"ph-project-definition\">");
                out.println("    <h3>Project Definition</h3>");
                printProjectDefinitionField(out, model, project, "Current Focus", "currentFocusText",
                                n(project.getCurrentFocusText()), "Click to add current focus", 3, false);
                printProjectDefinitionField(out, model, project, "Outcome", "outcomeText",
                                n(project.getOutcomeText()), "Click to add outcome", 3, false);
                printProjectDefinitionField(out, model, project, "Success Criteria", "successCriteriaText",
                                n(project.getSuccessCriteriaText()), "Click to add success criteria", 5, true);
                out.println("  </div>");
        }

        private void printProjectDefinitionField(PrintWriter out, ProjectHealthPageModel model, Project project,
                        String label, String fieldName, String value, String placeholder, int rows,
                        boolean checklist) {
                boolean empty = value == null || value.trim().length() == 0;
                String displayId = "phDefinitionDisplay_" + fieldName;
                String editorId = "phDefinitionEditor_" + fieldName;
                String inputId = "phDefinitionInput_" + fieldName;

                out.println("    <div class=\"ph-definition-item\">");
                out.println("      <div class=\"ph-definition-title\">" + escapeHtml(label) + "</div>");
                out.println("      <div id=\"" + displayId + "\" class=\"ph-definition-display"
                                + (empty ? " ph-definition-display-empty" : "")
                                + "\" onclick=\"phOpenDefinitionEditor('" + fieldName
                                + "', event)\" title=\"Click to edit\">");
                if (empty) {
                        out.println("        <span>" + escapeHtml(placeholder) + "</span>");
                } else if (checklist) {
                        List<String> lines = splitNonEmptyLines(value);
                        if (lines.isEmpty()) {
                                out.println("        <span>" + escapeHtml(placeholder) + "</span>");
                        } else {
                                out.println("        <ul class=\"ph-definition-checklist\">");
                                for (String line : lines) {
                                        out.println("          <li>" + escapeHtml(line) + "</li>");
                                }
                                out.println("        </ul>");
                        }
                } else {
                        out.println("        <p class=\"ph-definition-text\">" + escapeHtmlWithBreaks(value)
                                        + "</p>");
                }
                out.println("      </div>");
                out.println("      <form id=\"" + editorId
                                + "\" class=\"ph-definition-editor\" method=\"POST\" action=\"ProjectHealthServlet\">"
                                + "<input type=\"hidden\" name=\"action\" value=\"saveProjectDefinitionField\" />"
                                + "<input type=\"hidden\" name=\"projectId\" value=\"" + project.getProjectId()
                                + "\" />"
                                + "<input type=\"hidden\" name=\"fieldName\" value=\"" + fieldName
                                + "\" />");
                if (model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        out.println("        <input type=\"hidden\" name=\"patchTag\" value=\""
                                        + escapeHtml(model.getSelectedPatchTagKey()) + "\" />");
                }
                if (model.getSelectedPrivateProjectId() != null && model.getSelectedPrivateProjectId().intValue() > 0) {
                        out.println("        <input type=\"hidden\" name=\"privateProjectId\" value=\""
                                        + model.getSelectedPrivateProjectId().intValue() + "\" />");
                }
                out.println("        <textarea id=\"" + inputId + "\" name=\"fieldValue\" rows=\"" + rows
                                + "\">" + escapeHtml(n(value)) + "</textarea>");
                out.println("        <div class=\"ph-definition-actions\">");
                out.println("          <button type=\"submit\" class=\"ph-btn ph-btn-primary ph-btn-small\">Save</button>");
                out.println("          <button type=\"button\" class=\"ph-btn ph-btn-small\" onclick=\"phCloseDefinitionEditor('"
                                + fieldName + "', event)\">Cancel</button>");
                out.println("        </div>");
                out.println("      </form>");
                out.println("    </div>");
        }

        private void printReportActionList(PrintWriter out, List<ProjectReportModel.ReportActionLine> lines,
                        String empty) {
                if (lines == null || lines.isEmpty()) {
                        out.println("  <p class=\"ph-subtle\">" + escapeHtml(empty) + "</p>");
                        return;
                }
                out.println("  <ul class=\"ph-list\">");
                for (ProjectReportModel.ReportActionLine line : lines) {
                        out.println("    <li><span class=\"ph-when\">" + escapeHtml(line.getWhenLabel()) + "</span> "
                                        + escapeHtml(line.getDescription()) + "</li>");
                }
                out.println("  </ul>");
        }

        private void printIssuesAndActions(PrintWriter out, ProjectHealthPageModel model) {
                out.println("<div class=\"ph-section ph-panel\">");
                printDevLabel(out, "PROJECT ISSUES");
                out.println("  <h2>Project Health Issues</h2>");
                if (!model.isSelectedProjectAvailable()) {
                        out.println("  <p class=\"ph-subtle\">Select a project to review health issues.</p>");
                } else if (!model.isHealthCheckApplicable()) {
                        out.println(
                                        "  <p class=\"ph-subtle\">Health check not applicable for paused or complete projects.</p>");
                } else {
                        out.println("  <ul class=\"ph-issues\">");
                        for (ProjectHealthIssueModel issue : model.getIssues()) {
                                String severityClass = "ph-issue-info";
                                if (issue.getSeverity() == ProjectHealthIssueModel.Severity.WARNING) {
                                        severityClass = "ph-issue-warn";
                                } else if (issue.getSeverity() == ProjectHealthIssueModel.Severity.CRITICAL) {
                                        severityClass = "ph-issue-critical";
                                }
                                out.println("    <li class=\"" + severityClass + "\"><strong>"
                                                + escapeHtml(issue.getTitle())
                                                + "</strong><br/>"
                                                + escapeHtml(issue.getDetail()) + "</li>");
                        }
                        out.println("  </ul>");
                }

                out.println("  <div class=\"ph-divider\"></div>");
                printDevLabel(out, "PROJECT ACTIONS");
                out.println("  <h2>Quick Actions</h2>");
                out.println("  <div class=\"ph-quick-actions\">");
                out.println(
                                "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenProjectDefinitionImportModal(event)\">Import Language</button>");
                if (model.isSelectedProjectAvailable()) {
                        out.println(
                                        "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenReviewScheduleModal(event)\">Schedule Project Review</button>");
                        out.println(
                                        "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenBulkImportModal(event)\">Bulk Import Actions</button>");
                        out.println(
                                        "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenReviewUnscheduledModal(event)\">Review Unscheduled Actions</button>");
                        out.println(
                                        "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenReprioritizeProjectModal(event)\">Reprioritize Project</button>");
                        out.println(
                                        "    <button type=\"button\" class=\"ph-btn\" onclick=\"phOpenProjectEditModal(event)\">Edit Project</button>");
                } else {
                        out.println("  <p class=\"ph-subtle\">Select a project to run quick actions.</p>");
                }
                out.println("  </div>");

                if (model.isPatchLinksVisible()) {
                        out.println("  <div class=\"ph-divider\"></div>");
                        printDevLabel(out, "PROJECT PATCH LINKS");
                        printProjectLinksSection(out, model);
                }
                out.println("</div>");
        }

        private void printProjectLinksSection(PrintWriter out, ProjectHealthPageModel model) {
                out.println("  <h2>Patch Workspace Links</h2>");
                if (model.getSelectedProjectLinkedPatchWorkspace() == null) {
                        out.println(
                                        "  <p class=\"ph-subtle\">Link a patch workspace in Edit Project to add links.</p>");
                        return;
                }
                out.println("  <p class=\"ph-subtle\">Linked workspace: <strong>"
                                + escapeHtml(model.getSelectedProjectLinkedPatchWorkspace().getWorkspaceName())
                                + "</strong></p>");
                List<ProjectPatchLinkDisplayModel> links = model.getProjectPatchLinks();
                boolean hasPatchAllLink = false;
                for (ProjectPatchLinkDisplayModel link : links) {
                        if (ProjectPatchLink.LINK_TYPE_PATCH_ALL.equals(link.getLinkType())) {
                                hasPatchAllLink = true;
                                break;
                        }
                }
                if (!links.isEmpty()) {
                        out.println("  <ul class=\"ph-links-list\">");
                        for (ProjectPatchLinkDisplayModel link : links) {
                                out.println("    <li class=\"ph-link-item\">");
                                if (ProjectPatchLink.LINK_TYPE_DIRECT_PROJECT.equals(link.getLinkType())) {
                                        String name = link.getDirectLinkedProject() != null
                                                        ? n(link.getDirectLinkedProject().getProjectName())
                                                        : "(unknown)";
                                        out.println("      <span>&#128196; " + escapeHtml(name) + "</span>");
                                } else if (ProjectPatchLink.LINK_TYPE_PATCH_ALL.equals(link.getLinkType())) {
                                        out.println("      <span>&#128193; All projects in "
                                                        + escapeHtml(model.getSelectedProjectLinkedPatchWorkspace()
                                                                        .getWorkspaceName())
                                                        + "</span>");
                                        printResolvedPatchProjects(out, link.getResolvedProjects());
                                } else if (ProjectPatchLink.LINK_TYPE_PATCH_TAG.equals(link.getLinkType())) {
                                        String tagName = link.getTagName() != null ? link.getTagName()
                                                        : "(unknown)";
                                        out.println("      <span>&#128193; " + escapeHtml(tagName) + "</span>");
                                        printResolvedPatchProjects(out, link.getResolvedProjects());
                                }
                                out.println("      <button type=\"button\" class=\"ph-mini-btn\" title=\"Remove link\""
                                                + " onclick=\"phRemoveProjectPatchLink(event,"
                                                + link.getProjectPatchLinkId() + "," + model.getSelectedProjectId()
                                                + ")\">&times;</button>");
                                out.println("    </li>");
                        }
                        out.println("  </ul>");
                }
                if (!hasPatchAllLink) {
                        out.println("  <div class=\"ph-patch-link-form\">");
                        out.println("    <button type=\"button\" class=\"ph-btn\" onclick=\"phAddPatchAllLink(event,"
                                        + model.getSelectedProjectId() + "," + (!links.isEmpty())
                                        + ")\">Link all projects in "
                                        + escapeHtml(model.getSelectedProjectLinkedPatchWorkspace().getWorkspaceName())
                                        + "</button>");
                        out.println("  </div>");
                        List<Project> patchProjects = model.getAvailablePatchProjects();
                        if (!patchProjects.isEmpty()) {
                                out.println("  <div class=\"ph-patch-link-form\">");
                                out.println("    <select id=\"phAddDirectProjectSelect\">");
                                out.println("      <option value=\"\">Add direct project link...</option>");
                                for (Project p : patchProjects) {
                                        out.println("      <option value=\"" + p.getProjectId() + "\">"
                                                        + escapeHtml(n(p.getProjectName())) + "</option>");
                                }
                                out.println("    </select>");
                                out.println("    <button type=\"button\" class=\"ph-btn\" onclick=\"phAddDirectProjectLink(event,"
                                                + model.getSelectedProjectId() + ")\">Add</button>");
                                out.println("  </div>");
                        }
                        List<ProjectTag> patchTags = model.getAvailablePatchTags();
                        if (!patchTags.isEmpty()) {
                                out.println("  <div class=\"ph-patch-link-form\">");
                                out.println("    <select id=\"phAddTagSelect\">");
                                out.println("      <option value=\"\">Add tag link...</option>");
                                for (ProjectTag tag : patchTags) {
                                        out.println("      <option value=\"" + tag.getProjectTagId() + "\">"
                                                        + escapeHtml(n(tag.getTagName())) + "</option>");
                                }
                                out.println("    </select>");
                                out.println("    <button type=\"button\" class=\"ph-btn\" onclick=\"phAddTagLink(event,"
                                                + model.getSelectedProjectId() + ")\">Add</button>");
                                out.println("  </div>");
                        }
                }
        }

        private void printResolvedPatchProjects(PrintWriter out, List<Project> resolvedProjects) {
                if (resolvedProjects == null || resolvedProjects.isEmpty()) {
                        return;
                }
                out.println("      <ul class=\"ph-link-resolved\">");
                for (Project project : resolvedProjects) {
                        out.println("        <li>" + escapeHtml(n(project.getProjectName())) + "</li>");
                }
                out.println("      </ul>");
        }

        private void printReprioritizeModal(PrintWriter out, ProjectHealthPageModel model) {
                out.println(
                                "<div id=\"phReprioritizeModal\" class=\"ph-modal-overlay\" onclick=\"phCloseReprioritizeModal(event)\">");
                out.println("  <div class=\"ph-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 class=\"ph-modal-title\">Reprioritize Project</h3>");
                out.println(
                                "      <button class=\"ph-modal-close\" onclick=\"phCloseReprioritizeModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println(
                                "    <p class=\"ph-subtle\">Choose where to move this project. Reprioritization follows the same interaction pattern used for action reprioritization.</p>");
                out.println("    <div id=\"phReprioritizeChoices\" class=\"ph-reprio-choices\"></div>");
                out.println("  </div>");
                out.println("</div>");
        }

        private void printScheduleReviewModal(PrintWriter out, ProjectHealthPageModel model) {
                out.println(
                                "<div id=\"phScheduleReviewModal\" class=\"ph-modal-overlay\" onclick=\"phCloseScheduleReviewModal(event)\">");
                out.println("  <div class=\"ph-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 class=\"ph-modal-title\">Schedule Project Review</h3>");
                out.println(
                                "      <button class=\"ph-modal-close\" onclick=\"phCloseScheduleReviewModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <form id=\"phScheduleReviewForm\" onsubmit=\"return phSubmitScheduleReview(event)\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"scheduleProjectReview\" />");
                out.println(
                                "      <input type=\"hidden\" name=\"projectId\" value=\""
                                                + model.getSelectedProjectId() + "\" />");
                out.println(
                                "      <div class=\"ph-form-field\">\n        <label for=\"phReviewDate\">Review Date (MM/DD/YYYY)</label>\n        <input id=\"phReviewDate\" name=\"reviewDate\" type=\"text\" value=\"\" />\n      </div>");
                out.println(
                                "      <div class=\"ph-form-actions\">\n        <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Schedule</button>\n        <button type=\"button\" class=\"ph-btn\" onclick=\"phCloseScheduleReviewModal(event)\">Cancel</button>\n      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");
        }

        private void printBulkImportModal(PrintWriter out, ProjectHealthPageModel model) {
                out.println(
                                "<div id=\"phBulkImportModal\" class=\"ph-modal-overlay\" onclick=\"phCloseBulkImportModal(event)\">");
                out.println("  <div class=\"ph-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 class=\"ph-modal-title\">Bulk Import Actions</h3>");
                out.println(
                                "      <button class=\"ph-modal-close\" onclick=\"phCloseBulkImportModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println(
                                "    <p class=\"ph-subtle\">Paste one action per line. Prefix with \"Project Name:\" to route a line to another project.</p>");
                out.println("    <form id=\"phBulkImportForm\" onsubmit=\"return phSubmitBulkImport(event)\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"bulkImportActions\" />");
                out.println(
                                "      <input type=\"hidden\" name=\"projectId\" value=\""
                                                + model.getSelectedProjectId() + "\" />");
                out.println("      <div class=\"ph-form-field\">");
                out.println("        <label for=\"phBulkImportText\">Actions</label>");
                out.println(
                                "        <textarea id=\"phBulkImportText\" name=\"bulkImportText\" rows=\"10\" placeholder=\"I will draft timeline tomorrow&#10;Client Project: I would like to review notes friday\"></textarea>");
                out.println("      </div>");
                out.println(
                                "      <div class=\"ph-form-actions\">\n        <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Import Actions</button>\n        <button type=\"button\" class=\"ph-btn\" onclick=\"phCloseBulkImportModal(event)\">Cancel</button>\n      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");
        }

        private void printProjectDefinitionImportModal(PrintWriter out) {
                out.println(
                                "<div id=\"phProjectDefinitionImportModal\" class=\"ph-modal-overlay\" onclick=\"phCloseProjectDefinitionImportModal(event)\">");
                out.println("  <div class=\"ph-modal ph-import-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 class=\"ph-modal-title\">Import Project Language</h3>");
                out.println(
                                "      <button type=\"button\" class=\"ph-modal-close\" title=\"Close\" onclick=\"phCloseProjectDefinitionImportModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <form id=\"phProjectDefinitionImportForm\" onsubmit=\"return phSubmitProjectDefinitionImport(event)\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"importProjectDefinitions\" />");
                out.println("      <div class=\"ph-form-field\">");
                out.println("        <label for=\"phProjectDefinitionFile\">JSON or JSON Lines file</label>");
                out.println(
                                "        <input id=\"phProjectDefinitionFile\" name=\"projectDefinitionFile\" type=\"file\" accept=\".json,.jsonl,application/json,application/x-ndjson\" />");
                out.println("      </div>");
                out.println("      <div class=\"ph-import-divider\"><span>or paste</span></div>");
                out.println("      <div class=\"ph-form-field\">");
                out.println("        <label for=\"phProjectDefinitionJson\">Project updates</label>");
                out.println(
                                "        <textarea id=\"phProjectDefinitionJson\" name=\"projectDefinitionJson\" rows=\"12\" spellcheck=\"false\" placeholder='{\"projectName\":\"Website Refresh\",\"currentFocus\":\"Approve final copy\",\"successCriteria\":[\"Stakeholders approve copy\",\"New site is live\"]}'></textarea>");
                out.println("      </div>");
                out.println(
                                "      <p class=\"ph-subtle\">Use one object, an array of objects, or one object per line. Missing fields stay unchanged. Use an empty value to clear a field.</p>");
                out.println("      <details class=\"ph-import-example\">");
                out.println("        <summary>Format example</summary>");
                out.println(
                                "        <pre>[{\n  &quot;projectName&quot;: &quot;Website Refresh&quot;,\n  &quot;description&quot;: &quot;Refresh the public website.&quot;,\n  &quot;currentFocus&quot;: &quot;Approve final copy&quot;,\n  &quot;projectOutcome&quot;: &quot;A clear, current website is live.&quot;,\n  &quot;successCriteria&quot;: [\n    &quot;Stakeholders approve copy&quot;,\n    &quot;New site is live&quot;\n  ]\n}]</pre>");
                out.println("      </details>");
                out.println("      <div class=\"ph-form-actions\">");
                out.println("        <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Import Updates</button>");
                out.println(
                                "        <button type=\"button\" class=\"ph-btn\" onclick=\"phCloseProjectDefinitionImportModal(event)\">Cancel</button>");
                out.println("      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");
        }

        private void printReviewUnscheduledModal(PrintWriter out, ProjectHealthPageModel model) {
                out.println(
                                "<div id=\"phReviewUnscheduledModal\" class=\"ph-modal-overlay\" onclick=\"phCloseReviewUnscheduledModal(event)\">");
                out.println("  <div class=\"ph-modal ph-review-unscheduled-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 class=\"ph-modal-title\">Review Unscheduled Actions</h3>");
                out.println(
                                "      <button class=\"ph-modal-close\" onclick=\"phCloseReviewUnscheduledModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println(
                                "    <p class=\"ph-subtle\">Select unscheduled actions to cancel, then paste replacement actions to bulk import.</p>");
                out.println("    <form id=\"phReviewUnscheduledForm\" onsubmit=\"return phSubmitReviewUnscheduled(event)\">");
                out.println("      <input type=\"hidden\" name=\"action\" value=\"replaceUnscheduledActions\" />");
                out.println(
                                "      <input type=\"hidden\" name=\"projectId\" value=\""
                                                + model.getSelectedProjectId() + "\" />");
                out.println("      <div id=\"phReviewUnscheduledList\" class=\"ph-review-list\"></div>");
                out.println("      <div class=\"ph-form-field\">");
                out.println("        <label for=\"phReviewBulkImportText\">Replacement Actions</label>");
                out.println(
                                "        <textarea id=\"phReviewBulkImportText\" name=\"bulkImportText\" rows=\"8\" placeholder=\"I will rewrite proposal tomorrow&#10;Another Project: I would like to call vendor friday\"></textarea>");
                out.println("      </div>");
                out.println(
                                "      <div class=\"ph-form-actions\">\n        <button type=\"submit\" class=\"ph-btn ph-btn-primary\">Delete and Bulk Import</button>\n        <button type=\"button\" class=\"ph-btn\" onclick=\"phCloseReviewUnscheduledModal(event)\">Cancel</button>\n      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");
        }

        /** The full edit page only opens projects in the user's own workspace, so patch projects get no link. */
        private String allSettingsLink(Session dataSession, WebUser webUser, ProjectHealthPageModel model,
                        Project project) {
                Integer ownWorkspaceId = webUser == null ? null
                                : WorkspaceRegistry.getWorkspaceIdForWebUserId(dataSession, webUser.getWebUserId());
                if (ownWorkspaceId == null || !ownWorkspaceId.equals(project.getWorkspaceId())) {
                        return "";
                }
                return "        <a id=\"phProjectAllSettings\" href=\""
                                + escapeHtml(ProjectEditLink.href(project.getProjectId(), openActionBaseHref(model)))
                                + "\" title=\"Also folders, Claude account and contract budget\">All settings</a>\n";
        }

        private void printProjectEditModal(PrintWriter out, AppReq appReq, ProjectHealthPageModel model,
                        int selectedProjectId) {
                Session dataSession = appReq.getDataSession();
                WebUser webUser = appReq.getWebUser();

                Project project = (Project) dataSession.get(Project.class, selectedProjectId);
                if (project == null) {
                        return;
                }

                ProjectContactAssigned projectContactAssigned = loadProjectContactAssigned(webUser, dataSession,
                                project);
                int updateEvery = projectContactAssigned != null && projectContactAssigned.getUpdateDue() != null
                                ? projectContactAssigned.getUpdateDue()
                                : 0;
                Query selectedTagIdQuery = dataSession
                                .createQuery("select projectTagId from ProjectTagMap where projectId = :projectId");
                selectedTagIdQuery.setParameter("projectId", project.getProjectId());
                @SuppressWarnings("unchecked")
                List<Integer> selectedProjectTagIds = selectedTagIdQuery.list();

                out.println(
                                "<div id=\"phProjectEditModal\" class=\"ph-modal-overlay\" onclick=\"phCloseProjectEditModal(event)\">");
                out.println("  <div class=\"ph-modal ph-edit-modal\" onclick=\"event.stopPropagation()\">");
                out.println("    <div class=\"ph-modal-head\">");
                out.println("      <h3 id=\"phProjectModalTitle\" class=\"ph-modal-title\">Edit Project</h3>");
                out.println(
                                "      <button class=\"ph-modal-close\" onclick=\"phCloseProjectEditModal(event)\">&times;</button>");
                out.println("    </div>");
                out.println("    <form id=\"phProjectEditForm\" onsubmit=\"return phSubmitProjectEditForm(event)\">");
                out.println(
                                "      <input id=\"phProjectFormAction\" type=\"hidden\" name=\"action\" value=\"saveProjectEdit\" />");
                out.println("      <input id=\"phProjectId\" type=\"hidden\" name=\"projectId\" value=\""
                                + project.getProjectId() + "\" />");
                out.println("      <input type=\"hidden\" name=\"workspaceContextId\" value=\""
                                + (model.getContextWorkspaceId() == null ? "" : model.getContextWorkspaceId())
                                + "\" />");

                out.println("      <div class=\"ph-form-field\"><label>Project Name</label>");
                out.println("      <input id=\"phProjectName\" type=\"text\" name=\"projectName\" value=\""
                                + escapeHtml(n(project.getProjectName())) + "\" /></div>");

                out.println("      <div class=\"ph-form-field\"><label>Project Handle</label>");
                out.println("      <input id=\"phProjectHandle\" type=\"text\" name=\"projectHandle\" value=\""
                                + escapeHtml(n(project.getProjectHandle())) + "\" /></div>");

                Integer workspaceId = model.getContextWorkspaceId() != null ? model.getContextWorkspaceId()
                                : appReq.getActiveWorkspaceId();
                out.println("      <div class=\"ph-form-field\"><label>Tags</label>");
                out.println("      <select id=\"phProjectTags\" name=\"projectTagIds\" multiple size=\"6\""
                                + (project.isExternalManaged() ? " disabled" : "") + ">");
                Query tagQuery = dataSession
                                .createQuery("from ProjectTag where workspaceId = :workspaceId and tagStatus = :tagStatus order by sortOrder, tagName");
                tagQuery.setParameter("workspaceId", workspaceId);
                tagQuery.setParameter("tagStatus", ProjectTag.STATUS_ACTIVE);
                @SuppressWarnings("unchecked")
                List<ProjectTag> tagList = tagQuery.list();
                for (ProjectTag tag : tagList) {
                        String selected = selectedProjectTagIds.contains(tag.getProjectTagId()) ? " selected" : "";
                        out.println("        <option value=\"" + tag.getProjectTagId() + "\"" + selected + ">"
                                        + escapeHtml(tag.getTagName()) + "</option>");
                }
                out.println("      </select>");
                if (project.isExternalManaged()) {
                        for (Integer selectedTagId : selectedProjectTagIds) {
                                out.println("      <input type=\"hidden\" name=\"projectTagIds\" value=\""
                                                + selectedTagId + "\" />");
                        }
                        out.println("      <div class=\"ph-subtle\">Tags are externally managed and cannot be edited here.</div>");
                }
                out.println("      </div>");

                out.println("      <div class=\"ph-form-field\"><label>Project Icon</label>");
                out.println("      <input id=\"phProjectIcon\" type=\"text\" name=\"projectIcon\" value=\""
                                + escapeHtml(n(project.getProjectIcon())) + "\" /></div>");

                out.println("      <div class=\"ph-form-field\"><label>Description</label>");
                out.println("      <textarea id=\"phProjectDescription\" name=\"description\" rows=\"3\">"
                                + escapeHtml(n(project.getDescription())) + "</textarea></div>");

                out.println("      <div class=\"ph-form-field\"><label>Current Focus</label>");
                out.println("      <textarea id=\"phProjectCurrentFocusText\" name=\"currentFocusText\" rows=\"3\">"
                                + escapeHtml(n(project.getCurrentFocusText())) + "</textarea></div>");

                out.println("      <div class=\"ph-form-field\"><label>Project Outcome</label>");
                out.println("      <textarea id=\"phProjectOutcomeText\" name=\"outcomeText\" rows=\"4\">"
                                + escapeHtml(n(project.getOutcomeText())) + "</textarea></div>");

                out.println("      <div class=\"ph-form-field\"><label>Success Criteria</label>");
                out.println("      <textarea id=\"phProjectSuccessCriteriaText\" name=\"successCriteriaText\" rows=\"5\">"
                                + escapeHtml(n(project.getSuccessCriteriaText())) + "</textarea>");
                out.println("      <div class=\"ph-subtle\">Enter one success criterion per line.</div></div>");

                out.println("      <div class=\"ph-form-field\"><label>Status</label>");
                out.println("      <select id=\"phProjectStatus\" name=\"projectStatus\">");
                String selectedProjectStatus = project.getProjectStatusEnum().getDatabaseValue();
                for (ProjectStatus status : ProjectStatus.values()) {
                        String value = status.getDatabaseValue();
                        String selected = value.equalsIgnoreCase(selectedProjectStatus) ? " selected" : "";
                        out.println("        <option value=\"" + escapeHtml(value) + "\"" + selected + ">"
                                        + escapeHtml(value) + "</option>");
                }
                out.println("      </select></div>");

                out.println("      <div class=\"ph-form-field\"><label>Bill Code</label>");
                out.println("      <select id=\"phProjectBillCode\" name=\"billCode\"><option value=\"\">(none)</option>");
                workspaceId = model.getContextWorkspaceId() != null ? model.getContextWorkspaceId()
                                : appReq.getActiveWorkspaceId();
                if (workspaceId == null && webUser != null) {
                        workspaceId = org.openimmunizationsoftware.pt.WorkspaceRegistry
                                        .getWorkspaceIdForWebUserId(webUser.getWebUserId());
                }
                Query billCodeQuery = dataSession
                                .createQuery("from BillCode where workspaceId = :workspaceId and visible = 'Y' order by billLabel");
                billCodeQuery.setParameter("workspaceId", workspaceId);
                @SuppressWarnings("unchecked")
                List<BillCode> billCodes = billCodeQuery.list();
                for (BillCode billCode : billCodes) {
                        String selected = billCode.getBillCode() != null
                                        && billCode.getBillCode().equals(project.getBillCode())
                                                        ? " selected"
                                                        : "";
                        out.println("        <option value=\"" + escapeHtml(n(billCode.getBillCode())) + "\"" + selected
                                        + ">"
                                        + escapeHtml(billCode.getBillLabel()) + "</option>");
                }
                out.println("      </select></div>");

                if (model.isPatchLinksVisible()) {
                        out.println("      <div class=\"ph-form-field\"><label>Linked Patch Workspace</label>");
                        boolean patchDisabled = !model.isCanChangePatchWorkspace();
                        out.println("      <select id=\"phProjectLinkedPatchWorkspaceId\" name=\"linkedPatchWorkspaceId\""
                                        + (patchDisabled ? " disabled" : "") + ">");
                        out.println("        <option value=\"\">(none)</option>");
                        for (Workspace patchWs : model.getAccessiblePatchWorkspaces()) {
                                boolean sel = model.getSelectedProjectLinkedPatchWorkspaceId() != null
                                                && model.getSelectedProjectLinkedPatchWorkspaceId()
                                                                .intValue() == patchWs.getWorkspaceId();
                                out.println("        <option value=\"" + patchWs.getWorkspaceId() + "\""
                                                + (sel ? " selected" : "") + ">"
                                                + escapeHtml(patchWs.getWorkspaceName()) + "</option>");
                        }
                        out.println("      </select>");
                        if (patchDisabled) {
                                out.println(
                                                "      <div class=\"ph-subtle\">Remove all links before changing the patch workspace.</div>");
                        }
                        out.println("      </div>");
                }

                out.println("      <div class=\"ph-form-field\"><label>Update Every</label>");
                out.println(
                                "      <select id=\"phProjectUpdateEvery\" name=\"updateEvery\">\n        <option value=\"0\">none</option>");
                boolean selectedInterval = false;
                if (updateEvery == 0) {
                        selectedInterval = true;
                }
                for (ReviewInterval interval : ReviewInterval.values()) {
                        boolean selected = !selectedInterval && updateEvery > 0 && updateEvery <= interval.getDays();
                        out.println("        <option value=\"" + interval.getDays() + "\""
                                        + (selected ? " selected" : "") + ">"
                                        + escapeHtml(interval.getDescription()) + "</option>");
                        if (selected) {
                                selectedInterval = true;
                        }
                }
                out.println("      </select></div>");

                out.println(
                                "      <div class=\"ph-form-actions\">\n        <button id=\"phProjectSubmitBtn\" type=\"submit\" class=\"ph-btn ph-btn-primary\">Save Project</button>\n        <button type=\"button\" class=\"ph-btn\" onclick=\"phCloseProjectEditModal(event)\">Cancel</button>\n"
                                                + allSettingsLink(dataSession, webUser, model, project) + "      </div>");
                out.println("    </form>");
                out.println("  </div>");
                out.println("</div>");

                out.println("<script>");
                out.println("window.phProjectDefaults = {");
                out.println("  projectId: '" + project.getProjectId() + "',");
                out.println("  projectName: '" + escapeJsString(n(project.getProjectName())) + "',");
                out.println("  projectHandle: '" + escapeJsString(n(project.getProjectHandle())) + "',");
                out.println("  projectTagIds: '" + escapeJsString(joinIntegerList(selectedProjectTagIds)) + "',");
                out.println("  projectIcon: '" + escapeJsString(n(project.getProjectIcon())) + "',");
                out.println("  description: '" + escapeJsString(n(project.getDescription())) + "',");
                out.println("  currentFocusText: '" + escapeJsString(n(project.getCurrentFocusText())) + "',");
                out.println("  outcomeText: '" + escapeJsString(n(project.getOutcomeText())) + "',");
                out.println("  successCriteriaText: '" + escapeJsString(n(project.getSuccessCriteriaText())) + "',");
                out.println("  projectStatus: '" + escapeJsString(selectedProjectStatus) + "',");
                out.println("  billCode: '" + escapeJsString(n(project.getBillCode())) + "',");
                out.println("  updateEvery: '" + updateEvery + "',");
                String linkedPatchWsId = project.getLinkedPatchWorkspaceId() != null
                                ? project.getLinkedPatchWorkspaceId().toString()
                                : "";
                out.println("  linkedPatchWorkspaceId: '" + linkedPatchWsId + "'\n};");
                out.println(
                                "  function phAddDirectProjectLink(evt, projectId) { if (evt) { evt.preventDefault(); } var sel = document.getElementById('phAddDirectProjectSelect'); if (!sel || !sel.value) { alert('Select a project to link.'); return false; } var formData = new URLSearchParams(); formData.append('action','addDirectProjectLink'); formData.append('projectId', projectId); formData.append('patchProjectId', sel.value); fetch('ProjectHealthServlet', { method:'POST', headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'}, body: formData.toString() }).then(function(r){ return r.json(); }).then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to add link'); } }).catch(function(){ alert('Unable to add link'); }); return false; }");
                out.println(
                                "  function phAddTagLink(evt, projectId) { if (evt) { evt.preventDefault(); } var sel = document.getElementById('phAddTagSelect'); if (!sel || !sel.value) { alert('Select a tag to link.'); return false; } var formData = new URLSearchParams(); formData.append('action','addTagLink'); formData.append('projectId', projectId); formData.append('patchTagId', sel.value); fetch('ProjectHealthServlet', { method:'POST', headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'}, body: formData.toString() }).then(function(r){ return r.json(); }).then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to add link'); } }).catch(function(){ alert('Unable to add link'); }); return false; }");
                out.println(
                                "  function phAddPatchAllLink(evt, projectId, replaceExistingLinks) { if (evt) { evt.preventDefault(); } if (replaceExistingLinks && !confirm('Linking all projects in this patch will replace the existing project and tag links. Continue?')) { return false; } var formData = new URLSearchParams(); formData.append('action','addPatchAllLink'); formData.append('projectId', projectId); fetch('ProjectHealthServlet', { method:'POST', headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'}, body: formData.toString() }).then(function(r){ return r.json(); }).then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to link all patch projects'); } }).catch(function(){ alert('Unable to link all patch projects'); }); return false; }");
                out.println(
                                "  function phRemoveProjectPatchLink(evt, linkId, projectId) { if (evt) { evt.preventDefault(); } if (!confirm('Remove this link?')) { return false; } var formData = new URLSearchParams(); formData.append('action','removeProjectPatchLink'); formData.append('projectPatchLinkId', linkId); formData.append('projectId', projectId); fetch('ProjectHealthServlet', { method:'POST', headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'}, body: formData.toString() }).then(function(r){ return r.json(); }).then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to remove link'); } }).catch(function(){ alert('Unable to remove link'); }); return false; }");
                out.println("</script>");
        }

        private void printContextSelector(PrintWriter out, ProjectHealthPageModel model) {
                if (!model.isShowContextSelector()) {
                        return;
                }
                out.println("      <form method=\"GET\" action=\"ProjectHealthServlet\" style=\"float:right;margin-top:10px;\">");
                out.println("        <input type=\"hidden\" name=\"action\" value=\"setContext\" />");
                out.println("        <label for=\"phPatchWorkspaceId\">Dandelion Patch:</label>");
                out.println("        <select id=\"phPatchWorkspaceId\" name=\"patchWorkspaceId\" onchange=\"this.form.submit()\">\n"
                                + "          <option value=\"\">Private</option>");
                for (Workspace workspace : model.getAccessiblePatchWorkspaces()) {
                        boolean selected = model.getContextWorkspaceId() != null
                                        && model.getContextWorkspaceId().intValue() == workspace.getWorkspaceId();
                        out.println("          <option value=\"" + workspace.getWorkspaceId() + "\""
                                        + (selected ? " selected" : "") + ">"
                                        + escapeHtml(workspace.getWorkspaceName()) + "</option>");
                }
                out.println("        </select>");
                out.println("      </form>");
        }

        private void printScripts(PrintWriter out, ProjectHealthPageModel model) {
                out.println("<script>");
                out.println("  window.phSelectedProjectId = " + model.getSelectedProjectId() + ";");
                out.println("  function phCopyReport(evt) {");
                out.println("    if (evt) { evt.preventDefault(); }");
                out.println("    var reportEl = document.getElementById('phReportText');");
                out.println("    if (!reportEl) { return false; }");
                out.println("    var text = reportEl.textContent || reportEl.innerText || ''; ");
                out.println("    if (navigator.clipboard && navigator.clipboard.writeText) {");
                out.println("      navigator.clipboard.writeText(text).then(function(){ alert('Project report copied.'); });");
                out.println("    } else {");
                out.println(
                                "      var t = document.createElement('textarea'); t.value = text; document.body.appendChild(t); t.select();");
                out.println(
                                "      try { document.execCommand('copy'); alert('Project report copied.'); } catch (e) { alert('Copy not supported in this browser.'); }");
                out.println("      document.body.removeChild(t);");
                out.println("    }");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phOpenProjectEditModal(evt) { if (evt) { evt.preventDefault(); } phSetProjectFormMode(false); var m = document.getElementById('phProjectEditModal'); if (m) { m.classList.add('ph-modal-open'); } }");
                out.println(
                                "  function phOpenProjectCreateModal(evt) { if (evt) { evt.preventDefault(); } phSetProjectFormMode(true); var m = document.getElementById('phProjectEditModal'); if (m) { m.classList.add('ph-modal-open'); } }");
                out.println(
                                "  function phCloseProjectEditModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m = document.getElementById('phProjectEditModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");
                out.println("  function phSetProjectFormMode(isCreate) {");
                out.println(
                                "    var defaults = window.phProjectDefaults || {}; var actionField = document.getElementById('phProjectFormAction'); var projectId = document.getElementById('phProjectId');");
                out.println(
                                "    var title = document.getElementById('phProjectModalTitle'); var submit = document.getElementById('phProjectSubmitBtn');");
                out.println(
                                "    var allSettings = document.getElementById('phProjectAllSettings'); if (allSettings) { allSettings.style.display = isCreate ? 'none' : ''; }");
                out.println("    if (!isCreate) {");
                out.println(
                                "      if (actionField) { actionField.value = 'saveProjectEdit'; } if (projectId) { projectId.value = defaults.projectId || ''; }");
                out.println(
                                "      if (title) { title.textContent = 'Edit Project'; } if (submit) { submit.textContent = 'Save Project'; }");
                out.println("      phSetProjectDefaults();");
                out.println("    } else {");
                out.println(
                                "      if (actionField) { actionField.value = 'saveProjectCreate'; } if (projectId) { projectId.value = ''; }");
                out.println(
                                "      if (title) { title.textContent = 'Add Project'; } if (submit) { submit.textContent = 'Add Project'; }");
                out.println("      phClearProjectCreate();");
                out.println("    }");
                out.println("  }");
                out.println("  function phSetProjectDefaults() {");
                out.println("    var d = window.phProjectDefaults || {}; ");
                out.println(
                                "    var map = [['phProjectName','projectName'],['phProjectHandle','projectHandle'],['phProjectIcon','projectIcon'],['phProjectDescription','description'],['phProjectCurrentFocusText','currentFocusText'],['phProjectOutcomeText','outcomeText'],['phProjectSuccessCriteriaText','successCriteriaText'],['phProjectStatus','projectStatus'],['phProjectBillCode','billCode'],['phProjectUpdateEvery','updateEvery'],['phProjectLinkedPatchWorkspaceId','linkedPatchWorkspaceId']];");
                out.println(
                                "    for (var i=0;i<map.length;i++){ var el=document.getElementById(map[i][0]); if (el) { el.value = d[map[i][1]] || ''; } }");
                out.println("    phSetMultiSelectValues('phProjectTags', d.projectTagIds || '');");
                out.println("  }");
                out.println(
                                "  function phClearProjectCreate() { var clearIds=['phProjectName','phProjectHandle','phProjectIcon','phProjectDescription','phProjectCurrentFocusText','phProjectOutcomeText','phProjectSuccessCriteriaText']; for (var i=0;i<clearIds.length;i++){ var el=document.getElementById(clearIds[i]); if (el) { el.value=''; } } var s=document.getElementById('phProjectStatus'); if (s && s.options && s.options.length>0) { s.selectedIndex=0; } var b=document.getElementById('phProjectBillCode'); if (b) { b.value=''; } var u=document.getElementById('phProjectUpdateEvery'); if (u) { u.value='0'; } var lp=document.getElementById('phProjectLinkedPatchWorkspaceId'); if (lp) { lp.value=''; } var tags=document.getElementById('phProjectTags'); if (tags) { for (var j=0;j<tags.options.length;j++){ tags.options[j].selected=false; } } }");
                out.println(
                                "  function phSetMultiSelectValues(id, csvValues) { var select = document.getElementById(id); if (!select) { return; } var selected = {}; if (csvValues) { var parts = csvValues.split(','); for (var i=0;i<parts.length;i++) { var v = parts[i].trim(); if (v.length > 0) { selected[v] = true; } } } for (var j=0;j<select.options.length;j++) { var option = select.options[j]; option.selected = !!selected[option.value]; } }");
                out.println("  function phSubmitProjectEditForm(evt) {");
                out.println(
                                "    evt.preventDefault(); var f=document.getElementById('phProjectEditForm'); if (!f) { return false; }");
                out.println("    var formData = new URLSearchParams(new FormData(f));");
                out.println(
                                "    fetch('DandelionDashboardServlet', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to save project'); } })");
                out.println("      .catch(function(){ alert('Unable to save project'); });");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phOpenReprioritizeProjectModal(evt) { phOpenReprioritizeProjectModalFor(window.phSelectedProjectId, evt); }");
                out.println("  function phOpenReprioritizeProjectModalFor(projectId, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println("    if (!projectId) { return false; }");
                out.println(
                                "    var m=document.getElementById('phReprioritizeModal'); if (m) { m.classList.add('ph-modal-open'); }");
                out.println(
                                "    var c=document.getElementById('phReprioritizeChoices'); if (c) { c.innerHTML = '<p class=\\\"ph-subtle\\\">Loading...</p>'; }");
                out.println(
                                "    var formData = new URLSearchParams(); formData.append('action','loadProjectReprioritizeData'); formData.append('projectId', projectId);");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println("      .then(function(data){");
                out.println("        if (!c) { return; }");
                out.println(
                                "        if (!data || !data.success) { c.innerHTML = '<p class=\\\"ph-subtle\\\">Could not load options</p>'; return; }");
                out.println(
                                "        var html = ''; html += '<button type=\\\"button\\\" class=\\\"ph-btn ph-btn-block\\\" onclick=\\\"phMoveProject(projectId, null, &quot;FIRST&quot;, event)\\\">Move to first in this review period</button>'; html += '<button type=\\\"button\\\" class=\\\"ph-btn ph-btn-block\\\" onclick=\\\"phMoveProject(projectId, null, &quot;LAST&quot;, event)\\\">Move to last in this review period</button>'; var projects = data.projects || []; if (projects.length > 0) { for (var i=0;i<projects.length;i++) { var p=projects[i]; html += '<button type=\\\"button\\\" class=\\\"ph-btn ph-btn-block\\\" onclick=\\\"phMoveProject(projectId,' + p.id + ', &quot;BEFORE&quot;, event)\\\">Move before ' + phEscapeHtml(p.name || 'project') + '</button>'; } } else { html += '<p class=\\\"ph-subtle\\\">No other projects in this review period.</p>'; }");
                out.println("        c.innerHTML = html;");
                out.println("      })");
                out.println(
                                "      .catch(function(){ if (c) { c.innerHTML = '<p class=\\\"ph-subtle\\\">Could not load options</p>'; } });");
                out.println("    return false;");
                out.println("  }");
                out.println("  function phMoveProject(projectId, beforeProjectId, mode, evt) {");
                out.println("    if (evt) { evt.preventDefault(); evt.stopPropagation(); }");
                out.println(
                                "    var formData = new URLSearchParams(); formData.append('action','reprioritizeProject'); formData.append('projectId', projectId); if (beforeProjectId) { formData.append('beforeProjectId', beforeProjectId); } formData.append('moveMode', mode || 'BEFORE');");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to reprioritize project'); } })");
                out.println("      .catch(function(){ alert('Unable to reprioritize project'); });");
                out.println("    return false;");
                out.println("  }");
                out.println(
                                "  function phCloseReprioritizeModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m=document.getElementById('phReprioritizeModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");

                out.println(
                                "  function phOpenReviewScheduleModal(evt) { if (evt) { evt.preventDefault(); } var m=document.getElementById('phScheduleReviewModal'); if (m) { m.classList.add('ph-modal-open'); } var d=document.getElementById('phReviewDate'); if (d && (!d.value || d.value.trim() === '')) { var t=new Date(); var mm=('0' + (t.getMonth()+1)).slice(-2); var dd=('0' + t.getDate()).slice(-2); var yyyy=t.getFullYear(); d.value = mm + '/' + dd + '/' + yyyy; } }");
                out.println(
                                "  function phCloseScheduleReviewModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m=document.getElementById('phScheduleReviewModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");
                out.println("  function phSubmitScheduleReview(evt) {");
                out.println(
                                "    evt.preventDefault(); var f = document.getElementById('phScheduleReviewForm'); if (!f) { return false; }");
                out.println("    var formData = new URLSearchParams(new FormData(f));");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to schedule review'); } })");
                out.println("      .catch(function(){ alert('Unable to schedule review'); });");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phOpenBulkImportModal(evt) { if (evt) { evt.preventDefault(); } if (!window.phSelectedProjectId) { alert('Select a project before bulk importing actions.'); return false; } var m=document.getElementById('phBulkImportModal'); if (m) { m.classList.add('ph-modal-open'); } var t=document.getElementById('phBulkImportText'); if (t) { t.focus(); } return false; }");
                out.println(
                                "  function phCloseBulkImportModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m=document.getElementById('phBulkImportModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");
                out.println("  function phSubmitBulkImport(evt) {");
                out.println(
                                "    evt.preventDefault(); var f = document.getElementById('phBulkImportForm'); if (!f) { return false; }");
                out.println("    var formData = new URLSearchParams(new FormData(f));");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { var count = data.importedCount || 0; alert('Imported ' + count + ' actions.'); window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to import actions'); } })");
                out.println("      .catch(function(){ alert('Unable to import actions'); });");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phOpenProjectDefinitionImportModal(evt) { if (evt) { evt.preventDefault(); } var m=document.getElementById('phProjectDefinitionImportModal'); if (m) { m.classList.add('ph-modal-open'); } var t=document.getElementById('phProjectDefinitionJson'); if (t) { t.focus(); } return false; }");
                out.println(
                                "  function phCloseProjectDefinitionImportModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m=document.getElementById('phProjectDefinitionImportModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");
                out.println("  function phSubmitProjectDefinitionImport(evt) {");
                out.println(
                                "    evt.preventDefault(); var f=document.getElementById('phProjectDefinitionImportForm'); if (!f) { return false; }");
                out.println("    var formData=new FormData(f);");
                out.println("    fetch('ProjectHealthServlet', { method:'POST', body:formData })");
                out.println(
                                "      .then(function(r){ return r.text().then(function(text){ var data=null; try { data=text ? JSON.parse(text) : null; } catch (e) { throw new Error('Unexpected server response (' + r.status + ')'); } if (!r.ok) { throw new Error((data && data.message) ? data.message : ('Request failed (' + r.status + ')')); } return data; }); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { alert(data.message || 'Projects updated.'); window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to import project updates.'); } })");
                out.println(
                                "      .catch(function(error){ alert(error && error.message ? error.message : 'Unable to import project updates.'); });");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phOpenReviewUnscheduledModal(evt) { if (evt) { evt.preventDefault(); } if (!window.phSelectedProjectId) { alert('Select a project before reviewing unscheduled actions.'); return false; } var m=document.getElementById('phReviewUnscheduledModal'); if (m) { m.classList.add('ph-modal-open'); } phLoadReviewUnscheduledList(); return false; }");
                out.println(
                                "  function phCloseReviewUnscheduledModal(evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var m=document.getElementById('phReviewUnscheduledModal'); if (m) { m.classList.remove('ph-modal-open'); } return false; }");
                out.println("  function phLoadReviewUnscheduledList() {");
                out.println(
                                "    var list=document.getElementById('phReviewUnscheduledList'); if (!list) { return; } list.innerHTML = '<p class=\\\"ph-subtle\\\">Loading unscheduled actions...</p>'; ");
                out.println(
                                "    var formData = new URLSearchParams(); formData.append('action','loadUnscheduledReviewData');");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println(
                                "      .then(function(r){ return r.text().then(function(text){ var data = null; try { data = text ? JSON.parse(text) : null; } catch (e) { throw new Error('Unexpected server response (' + r.status + ')'); } if (!r.ok) { var message = (data && data.message) ? data.message : ('Request failed (' + r.status + ')'); throw new Error(message); } return data; }); })");
                out.println("      .then(function(data){");
                out.println(
                                "        if (!data || !data.success) { var message = (data && data.message) ? data.message : 'Could not load unscheduled actions.'; list.innerHTML = '<p class=\\\"ph-subtle\\\">' + phEscapeHtml(message) + '</p>'; return; }");
                out.println(
                                "        var projects = data.projects || []; if (projects.length === 0) { list.innerHTML = '<p class=\\\"ph-subtle\\\">No unscheduled actions found.</p>'; return; }");
                out.println("        var html = ''; ");
                out.println(
                                "        for (var i=0;i<projects.length;i++){ var p=projects[i]; html += '<div class=\\\"ph-review-project\\\">'; html += '<div class=\\\"ph-review-project-title\\\">' + phEscapeHtml(p.projectName || 'Project') + '</div>'; var actions = p.actions || []; for (var j=0;j<actions.length;j++){ var a=actions[j]; html += '<label class=\\\"ph-review-action\\\"><input type=\\\"checkbox\\\" name=\\\"selectedActionId\\\" value=\\\"' + a.actionId + '\\\" /> <span>' + (a.descriptionHtml || '') + '</span></label>'; } html += '</div>'; }");
                out.println("        list.innerHTML = html;");
                out.println("      })");
                out.println(
                                "      .catch(function(err){ var message = (err && err.message) ? err.message : 'Could not load unscheduled actions.'; list.innerHTML = '<p class=\\\"ph-subtle\\\">' + phEscapeHtml(message) + '</p>'; });");
                out.println("  }");
                out.println("  function phSubmitReviewUnscheduled(evt) {");
                out.println(
                                "    evt.preventDefault(); var form = document.getElementById('phReviewUnscheduledForm'); if (!form) { return false; }");
                out.println(
                                "    var checked = form.querySelectorAll('input[name=\\\"selectedActionId\\\"]:checked'); if (!checked || checked.length === 0) { alert('Select at least one unscheduled action to delete.'); return false; }");
                out.println("    var formData = new URLSearchParams();");
                out.println(
                                "    formData.append('action', 'replaceUnscheduledActions'); formData.append('projectId', window.phSelectedProjectId || '0');");
                out.println(
                                "    var bulkText = document.getElementById('phReviewBulkImportText'); formData.append('bulkImportText', bulkText ? (bulkText.value || '') : '');");
                out.println(
                                "    for (var i=0;i<checked.length;i++) { formData.append('selectedActionId', checked[i].value); }");
                out.println(
                                "    fetch('ProjectHealthServlet', { method:'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: formData.toString() })");
                out.println("      .then(function(r){ return r.json(); })");
                out.println(
                                "      .then(function(data){ if (data && data.success) { var cancelled = data.cancelledCount || 0; var imported = data.importedCount || 0; alert('Cancelled ' + cancelled + ' actions and imported ' + imported + ' actions.'); window.location.reload(); } else { alert((data && data.message) ? data.message : 'Unable to replace unscheduled actions'); } })");
                out.println("      .catch(function(){ alert('Unable to replace unscheduled actions'); });");
                out.println("    return false;");
                out.println("  }");

                out.println(
                                "  function phEscapeHtml(value) { return (value || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/\"/g, '&quot;').replace(/'/g, '&#39;'); }");
                out.println(
                                "  function phShowProjectFactTab(panelId) { var tabs = document.querySelectorAll('.ph-project-fact-tab'); var panels = document.querySelectorAll('.ph-project-fact-group'); var activeGroup = null; for (var i=0;i<tabs.length;i++) { var tab = tabs[i]; var isActive = tab.getAttribute('data-ph-fact-tab') === panelId; if (isActive) { tab.classList.add('is-active'); tab.setAttribute('aria-selected','true'); activeGroup = tab.getAttribute('data-ph-fact-group') || ''; } else { tab.classList.remove('is-active'); tab.setAttribute('aria-selected','false'); } } for (var j=0;j<panels.length;j++) { var panel = panels[j]; if (panel.id === panelId) { panel.classList.add('is-active'); } else { panel.classList.remove('is-active'); } } if (activeGroup) { try { localStorage.setItem('ph.projectFacts.selectedGroup', activeGroup); } catch (e) { } } }");
                out.println(
                                "  function phInitProjectFactTabs() { var tabs = document.querySelectorAll('.ph-project-fact-tab'); if (!tabs || tabs.length === 0) { return; } for (var i=0;i<tabs.length;i++) { (function(tab){ tab.addEventListener('click', function(){ phShowProjectFactTab(tab.getAttribute('data-ph-fact-tab')); }); })(tabs[i]); } var savedGroup = null; try { savedGroup = localStorage.getItem('ph.projectFacts.selectedGroup'); } catch (e) { savedGroup = null; } if (savedGroup) { for (var j=0;j<tabs.length;j++) { var tab = tabs[j]; if ((tab.getAttribute('data-ph-fact-group') || '') === savedGroup) { phShowProjectFactTab(tab.getAttribute('data-ph-fact-tab')); return; } } } var active = document.querySelector('.ph-project-fact-tab.is-active'); if (active) { phShowProjectFactTab(active.getAttribute('data-ph-fact-tab')); } else { phShowProjectFactTab(tabs[0].getAttribute('data-ph-fact-tab')); } }");
                out.println(
                                "  function phCloseAllDefinitionEditors() { var editors = document.querySelectorAll('.ph-definition-editor'); for (var i = 0; i < editors.length; i++) { editors[i].style.display = 'none'; } var displays = document.querySelectorAll('.ph-definition-display'); for (var j = 0; j < displays.length; j++) { displays[j].style.display = ''; } }");
                out.println(
                                "  function phOpenDefinitionEditor(fieldName, evt) { if (evt) { evt.preventDefault(); } phCloseAllDefinitionEditors(); var display = document.getElementById('phDefinitionDisplay_' + fieldName); var editor = document.getElementById('phDefinitionEditor_' + fieldName); if (display) { display.style.display = 'none'; } if (editor) { editor.style.display = 'block'; var input = document.getElementById('phDefinitionInput_' + fieldName); if (input) { input.focus(); input.select(); } } return false; }");
                out.println(
                                "  function phCloseDefinitionEditor(fieldName, evt) { if (evt) { evt.preventDefault(); evt.stopPropagation(); } var display = document.getElementById('phDefinitionDisplay_' + fieldName); var editor = document.getElementById('phDefinitionEditor_' + fieldName); if (editor) { editor.style.display = 'none'; } if (display) { display.style.display = ''; } return false; }");
                out.println("  function phInitQuickCaptureSuggestions() {");
                out.println("    var actionVerbs = ['I will', 'I have committed', 'I might', 'I would like to', 'I will meet', 'I have set goal to', 'I am waiting', 'Someone will', 'Someone has committed', 'Someone might', 'Someone would like to', 'Someone will meet', 'Someone has set goal to', 'Someone is waiting'];");
                out.println("    var input = document.getElementById('phQuickCaptureInput');");
                out.println("    var suggestionsBox = document.getElementById('phQuickCaptureSuggestions');");
                out.println("    if (!input || !suggestionsBox) { return; }");
                out.println("    var currentSuggestions = []; var selectedIndex = -1;");
                out.println("    function showSuggestions(suggestions) {");
                out.println("      suggestionsBox.innerHTML = ''; suggestionsBox.style.display = suggestions.length ? 'block' : 'none';");
                out.println("      for (var i = 0; i < suggestions.length; i++) {");
                out.println("        var suggestion = suggestions[i]; var div = document.createElement('div'); div.textContent = suggestion;");
                out.println("        if (i === selectedIndex) { div.style.backgroundColor = '#e0e0e0'; }");
                out.println("        div.addEventListener('click', function(evt) { var text = evt.target.textContent || ''; input.value = text + ' '; suggestionsBox.style.display = 'none'; selectedIndex = -1; input.focus(); });");
                out.println("        suggestionsBox.appendChild(div);");
                out.println("      }");
                out.println("    }");
                out.println("    input.addEventListener('input', function() {");
                out.println("      var text = (input.value || '').trim();");
                out.println("      if (text.length === 0) { currentSuggestions = actionVerbs.slice(0); selectedIndex = -1; showSuggestions(currentSuggestions); return; }");
                out.println("      currentSuggestions = actionVerbs.filter(function(verb) { return verb.toLowerCase().startsWith(text.toLowerCase()); });");
                out.println("      selectedIndex = -1; showSuggestions(currentSuggestions);");
                out.println("    });");
                out.println("    input.addEventListener('focus', function() {");
                out.println("      var text = (input.value || '').trim();");
                out.println("      if (text.length === 0) { currentSuggestions = actionVerbs.slice(0); selectedIndex = -1; showSuggestions(currentSuggestions); }");
                out.println("    });");
                out.println("    input.addEventListener('keydown', function(e) {");
                out.println("      var visible = suggestionsBox.style.display === 'block';");
                out.println("      if (visible && (e.key === 'ArrowDown' || e.key === 'ArrowUp')) {");
                out.println("        e.preventDefault(); var count = currentSuggestions.length; if (count === 0) { return; }");
                out.println("        if (e.key === 'ArrowDown') { selectedIndex = (selectedIndex + 1) % count; } else { selectedIndex = (selectedIndex - 1 + count) % count; }");
                out.println("        showSuggestions(currentSuggestions);");
                out.println("      }");
                out.println("      if (visible && (e.key === 'Enter' || e.key === 'Tab')) {");
                out.println("        if (selectedIndex < 0) { selectedIndex = 0; }");
                out.println("        if (selectedIndex < currentSuggestions.length) { e.preventDefault(); input.value = currentSuggestions[selectedIndex] + ' '; suggestionsBox.style.display = 'none'; selectedIndex = -1; }");
                out.println("      }");
                out.println("      if (e.key === 'Escape') { suggestionsBox.style.display = 'none'; selectedIndex = -1; }");
                out.println("    });");
                out.println("    input.addEventListener('blur', function() { setTimeout(function() { suggestionsBox.style.display = 'none'; }, 150); });");
                out.println("  }");
                out.println("  phInitQuickCaptureSuggestions();");
                out.println("  phInitProjectFactTabs();");
                out.println("</script>");
        }

        private void printStyles(PrintWriter out) {
                out.println("<style>");
                out.println(
                                "  .ph-page { padding: 12px 18px 24px 18px; background: linear-gradient(180deg, #f4f0e8 0%, #efe7db 40%, #f8f6f1 100%); min-height: calc(100vh - 70px); box-sizing: border-box; }");
                out.println("  .ph-intro { margin-bottom: 12px; }");
                out.println("  .ph-intro h1 { margin: 0 0 4px 0; font-size: 30px; color: #344636; }");
                out.println("  .ph-intro p { margin: 0; color: #5f685d; }");
                out.println(
                                "  .ph-shell { display: grid; grid-template-columns: 28% 44% 28%; gap: 14px; align-items: start; }");
                out.println(
                                "  .ph-panel { background: #fbf8f2; border: 1px solid #e4dbcd; border-radius: 8px; padding: 12px; box-shadow: 0 1px 0 rgba(255, 255, 255, 0.75) inset; }");
                out.println("  .ph-section { margin-bottom: 12px; }");
                out.println(
                                "  .ph-section-title-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }");
                out.println("  .ph-section-title-row-sub { margin-top: 8px; }");
                out.println("  .ph-section h2 { margin: 0 0 8px 0; font-size: 17px; color: #2f3a2f; }");
                out.println(
                                "  .ph-subtitle { margin: 10px 0 6px 0; font-size: 12px; color: #5f6d5f; text-transform: uppercase; letter-spacing: 0.04em; }");
                out.println(
                                "  .ph-bucket-title { margin: 10px 0 4px 0; font-size: 11px; color: #6a6053; text-transform: uppercase; letter-spacing: 0.04em; }");
                out.println("  .ph-subtle { color: #807667; font-size: 12px; }");

                out.println("  .ph-project-table { width: 100%; border-collapse: collapse; margin-bottom: 8px; }");
                out.println(
                                "  .ph-project-table th, .ph-project-table td { border-bottom: 1px solid #e3d9cb; padding: 6px 4px; font-size: 12px; vertical-align: middle; }");
                out.println(
                                "  .ph-project-table th { text-align: left; color: #5b6558; font-size: 11px; text-transform: uppercase; letter-spacing: 0.04em; }");
                out.println("  .ph-project-link { color: #2e4a30; text-decoration: none; }");
                out.println("  .ph-project-link:hover { text-decoration: underline; }");
                out.println("  .ph-selected { background: #f1f8ea; }");
                out.println("  .ph-facts-link { font-size: 11px; color: #2e4a30; text-decoration: none; border: 1px solid #cfbea6; border-radius: 4px; padding: 2px 6px; background: #f0ebe0; }");
                out.println("  .ph-facts-link:hover { text-decoration: none; background: #e8e1d3; border-color: #bfa982; }");
                out.println("  .ph-fact-add-row td { background: #f8f4eb; }");
                out.println("  .ph-facts-message { border-radius: 5px; padding: 7px 9px; margin: 0 0 8px 0; font-size: 12px; }");
                out.println("  .ph-facts-message-ok { background: #e9f4e9; color: #2d5b34; border: 1px solid #c8dcc9; }");
                out.println("  .ph-facts-message-error { background: #fdeceb; color: #8d2f2f; border: 1px solid #e6b4b4; }");

                out.println(
                                "  .ph-health { font-size: 11px; border-radius: 999px; padding: 3px 7px; border: 1px solid #d5cdc0; display: inline-block; }");
                out.println("  .ph-health-ok { background: #e9f4e9; color: #2d5b34; border-color: #c8dcc9; }");
                out.println("  .ph-health-warn { background: #fff7e5; color: #7c5d18; border-color: #e8d5a6; }");
                out.println("  .ph-health-bad { background: #fdeceb; color: #8d2f2f; border-color: #e6b4b4; }");

                out.println("  .ph-row-actions { display: inline-flex; gap: 6px; align-items: center; }");
                out.println(
                                "  .ph-mini-btn, .ph-mini-btn-link, .ph-emoji-btn { display: inline-flex; align-items: center; justify-content: center; width: 24px; height: 24px; border-radius: 4px; border: 1px solid #cfbea6; background: #f0ebe0; color: #2d3a2d; text-decoration: none; cursor: pointer; font-size: 13px; }");
                out.println(
                                "  .ph-mini-btn:hover, .ph-mini-btn-link:hover, .ph-emoji-btn:hover { background: #e8e1d3; border-color: #bfa982; }");

                out.println(
                                "  .ph-brief-grid { display: grid; grid-template-columns: 125px 1fr; gap: 7px 10px; margin-bottom: 10px; }");
                out.println("  .ph-key { color: #556154; font-weight: bold; font-size: 12px; }");
                out.println("  .ph-val { color: #3f453d; font-size: 12px; }");
                out.println("  .ph-list { margin: 6px 0 10px 18px; padding: 0; }");
                out.println("  .ph-list li { margin-bottom: 5px; color: #364033; font-size: 12px; }");
                out.println("  .ph-when { color: #6f675a; font-weight: bold; margin-right: 6px; }");
                out.println(
                                "  .ph-report-block { white-space: pre-wrap; border: 1px solid #d9ccb8; border-radius: 6px; background: #fffdfa; padding: 10px; font-family: Consolas, 'Courier New', monospace; font-size: 12px; max-height: 360px; overflow: auto; }");

                out.println(
                                "  .ph-issues { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }");
                out.println(
                                "  .ph-issues li { border: 1px solid #dfd5c8; border-radius: 6px; padding: 8px; font-size: 12px; }");
                out.println("  .ph-issue-info { background: #f6f7f5; color: #455045; }");
                out.println("  .ph-issue-warn { background: #fff8e8; color: #71581b; }");
                out.println("  .ph-issue-critical { background: #feefed; color: #7d2c2c; }");

                out.println("  .ph-divider { height: 1px; background: #ddd3c4; margin: 12px 0; }");
                out.println("  .ph-quick-actions { display: flex; flex-direction: column; gap: 8px; }");
                out.println("  .ph-capture-input-container { position: relative; }");
                out.println("  .ph-open-actions { margin: 8px 0 10px 0; padding: 0; border: none; background: transparent; }");
                out.println("  .ph-open-actions h3 { margin: 0 0 8px 0; font-size: 15px; color: #334033; }");
                out.println("  .ph-open-actions-bucket { margin: 8px 0 4px 0; font-size: 11px; color: #6a6053; text-transform: uppercase; letter-spacing: 0.04em; }");
                out.println("  .ph-open-actions-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 6px; }");
                out.println("  .ph-open-action-item { border: none; border-radius: 0; background: transparent; padding: 2px 0; }");
                out.println("  .ph-open-action-main { display: flex; align-items: baseline; gap: 6px; flex-wrap: wrap; }");
                out.println("  .ph-open-action-check { color: #6a6053; font-size: 12px; }");
                out.println("  .ph-open-action-sentence { color: #2f3a2f; font-size: 12px; }");
                out.println("  .ph-open-action-meta { color: #756c5f; font-size: 11px; margin-left: auto; }");
                out.println("  .ph-open-action-actions { margin-top: 4px; display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }");
                out.println("  .ph-link-btn { border: none; background: none; color: #2f5a33; text-decoration: none; padding: 0; font-size: 12px; cursor: pointer; }");
                out.println("  .ph-link-btn:hover { text-decoration: underline; }");
                out.println("  .ph-open-action-linked { color: #7a715f; font-size: 12px; }");
                out.println("  .ph-open-action-edit { margin-top: 6px; border-top: 1px dashed #ddd2c2; padding-top: 6px; display: flex; flex-direction: column; gap: 4px; }");
                out.println("  .ph-open-action-edit label { font-size: 11px; color: #5f685d; text-transform: uppercase; letter-spacing: 0.03em; }");
                out.println("  .ph-open-action-edit input, .ph-open-action-edit select { border: 1px solid #d2c8ba; border-radius: 4px; padding: 5px 6px; font-size: 12px; background: #fffdfa; }");
                out.println("  .ph-open-action-edit-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px; }");
                out.println("  .ph-open-action-edit-actions { display: flex; gap: 6px; align-items: center; }");
                out.println("  .ph-project-facts { margin: 8px 0 10px 0; display: flex; flex-direction: column; gap: 8px; }");
                out.println("  .ph-project-facts h3 { margin: 0; font-size: 15px; color: #334033; }");
                out.println("  .ph-project-fact-tabs { display: flex; gap: 6px; flex-wrap: wrap; border-bottom: 1px solid #ddd3c4; padding-bottom: 6px; }");
                out.println("  .ph-project-fact-tab { border: 1px solid #d2c2ab; background: #efe8dc; color: #334233; border-radius: 999px; padding: 4px 10px; cursor: pointer; font-size: 12px; }");
                out.println("  .ph-project-fact-tab:hover { background: #e6ddcf; border-color: #bfa982; }");
                out.println("  .ph-project-fact-tab.is-active { background: #dcebd8; border-color: #a9c9a7; color: #2c4a2e; }");
                out.println("  .ph-project-fact-panels { display: block; }");
                out.println("  .ph-project-fact-group { display: none; flex-direction: column; gap: 4px; }");
                out.println("  .ph-project-fact-group.is-active { display: flex; }");
                out.println("  .ph-project-fact-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 3px; }");
                out.println("  .ph-project-fact-item { margin: 0; padding: 0; }");
                out.println("  .ph-project-fact-form { margin: 0; }");
                out.println("  .ph-project-fact-label { display: inline-flex; align-items: center; gap: 6px; color: #2f3a2f; font-size: 12px; cursor: pointer; }");
                out.println("  .ph-project-fact-label input { margin: 0; }");
                out.println("  .ph-capture-suggestions { position: absolute; left: 0; right: 0; top: calc(100% + 2px); z-index: 40; display: none; background: #fffdf8; border: 1px solid #d9ccb8; box-shadow: 0 4px 10px rgba(0, 0, 0, 0.08); max-height: 220px; overflow-y: auto; }");
                out.println("  .ph-capture-suggestions div { padding: 6px 8px; cursor: pointer; }");
                out.println("  .ph-capture-suggestions div:hover { background: #efe7db; }");
                out.println(
                                "  .ph-btn { background: #efe8dc; border: 1px solid #d2c2ab; color: #334233; border-radius: 4px; padding: 7px 10px; cursor: pointer; text-align: left; }");
                out.println("  .ph-btn:hover { background: #e6ddcf; border-color: #bfa982; }");
                out.println("  .ph-btn-primary { background: #dcebd8; border-color: #a9c9a7; }");
                out.println("  .ph-btn-primary:hover { background: #d2e4cf; border-color: #92b990; }");
                out.println("  .ph-btn-block { width: 100%; text-align: left; margin-bottom: 6px; }");
                out.println("  .ph-quick-capture-form { margin: 2px 0 8px 0; }");
                out.println("  .ph-private-context { display: flex; flex-direction: column; gap: 6px; margin-bottom: 6px; }");
                out.println("  .ph-context-row { display: flex; align-items: center; gap: 8px; }");
                out.println("  .ph-context-label { font-size: 12px; color: #4f4b43; white-space: nowrap; min-width: 92px; }");
                out.println("  .ph-context-project { border: 1px solid #d9ccb8; border-radius: 6px; background: #fffdfa; padding: 5px 8px; color: #364033; display: inline-block; }");
                out.println("  .ph-context-empty { color: #807667; font-size: 12px; }");
                out.println("  .ph-inline-form { display: flex; flex-direction: column; gap: 6px; }");
                out.println("  .ph-inline-form-row { display: flex; flex-direction: row; align-items: center; gap: 8px; flex-wrap: nowrap; }");
                out.println("  .ph-form-field-inline { margin-bottom: 0; flex: 1; min-width: 0; }");
                out.println("  .ph-form-field-inline label { display: none; }");
                out.println("  .ph-form-actions-inline { margin-top: 0; flex-shrink: 0; }");
                out.println("  .ph-add-more { margin: 0; }");
                out.println("  .ph-add-more summary { cursor: pointer; color: #2e4a30; font-size: 12px; user-select: none; }");
                out.println("  .ph-add-more[open] { margin-top: 2px; }");
                out.println("  .ph-add-more-inline { margin-left: auto; }");
                out.println("  .ph-project-definition { display: flex; flex-direction: column; gap: 10px; }");
                out.println("  .ph-project-definition h3 { margin: 0; font-size: 15px; color: #2f3a2f; }");
                out.println("  .ph-definition-item { display: flex; flex-direction: column; gap: 4px; }");
                out.println("  .ph-definition-title { font-size: 11px; font-weight: 700; color: #5b6558; text-transform: uppercase; letter-spacing: 0.04em; }");
                out.println("  .ph-definition-display { border: 1px solid #d9ccb8; border-radius: 6px; background: #fffdfa; padding: 8px 9px; cursor: pointer; color: #364033; }");
                out.println("  .ph-definition-display:hover { background: #f8f2e8; border-color: #cdbba0; }");
                out.println("  .ph-definition-display-empty { color: #807667; font-style: italic; }");
                out.println("  .ph-definition-text { margin: 0; line-height: 1.45; }");
                out.println("  .ph-definition-checklist { list-style: none; margin: 0; padding: 0; }");
                out.println("  .ph-definition-checklist li { position: relative; padding-left: 16px; margin-bottom: 4px; line-height: 1.4; }");
                out.println("  .ph-definition-checklist li:last-child { margin-bottom: 0; }");
                out.println("  .ph-definition-checklist li:before { content: '\\2713'; position: absolute; left: 0; top: 0; color: #486448; }");
                out.println("  .ph-definition-editor { display: none; }");
                out.println("  .ph-definition-actions { display: flex; gap: 6px; margin-top: 6px; }");
                out.println("  .ph-btn-small { padding: 5px 8px; font-size: 12px; }");

                out.println(
                                "  .ph-modal-overlay { position: fixed; inset: 0; background: rgba(0,0,0,0.45); display: none; align-items: center; justify-content: center; z-index: 12000; }");
                out.println("  .ph-modal-overlay.ph-modal-open { display: flex; }");
                out.println(
                                "  .ph-modal { width: min(460px, calc(100vw - 30px)); max-height: calc(100vh - 40px); overflow: auto; background: #fff; border: 1px solid #e4dbcd; border-radius: 6px; box-shadow: 0 10px 28px rgba(0,0,0,0.2); padding: 12px 14px; }");
                out.println("  .ph-import-modal { width: min(620px, calc(100vw - 30px)); }");
                out.println("  .ph-import-divider { display: flex; align-items: center; gap: 10px; margin: 10px 0; color: #776f64; font-size: 12px; }");
                out.println("  .ph-import-divider::before, .ph-import-divider::after { content: ''; flex: 1; border-top: 1px solid #e4dbcd; }");
                out.println("  .ph-import-example { margin: 10px 0; }");
                out.println("  .ph-import-example summary { cursor: pointer; color: #5b6653; font-weight: 600; }");
                out.println("  .ph-import-example pre { overflow: auto; padding: 9px; background: #f5f2ec; border: 1px solid #e4dbcd; border-radius: 4px; font-size: 12px; line-height: 1.45; }");
                out.println(
                                "  .ph-modal-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }");
                out.println("  .ph-modal-title { margin: 0; font-size: 16px; color: #2f3a2f; }");
                out.println(
                                "  .ph-modal-close { background: none; border: none; font-size: 20px; line-height: 1; cursor: pointer; color: #6f6659; }");
                out.println("  .ph-form-field { margin-bottom: 8px; }");
                out.println("  .ph-form-field label { display: block; margin-bottom: 4px; font-size: 12px; color: #4f4b43; }");
                out.println(
                                "  .ph-form-field input, .ph-form-field select, .ph-form-field textarea { width: 100%; box-sizing: border-box; padding: 6px 7px; border: 1px solid #d2c8ba; border-radius: 4px; }");
                out.println("  .ph-form-actions { display: flex; gap: 8px; margin-top: 10px; }");
                out.println("  .ph-reprio-choices { margin-top: 8px; }");
                out.println("  .ph-review-unscheduled-modal { width: min(860px, calc(100vw - 30px)); }");
                out.println(
                                "  .ph-review-list { border: 1px solid #d9ccb8; border-radius: 6px; background: #fffdfa; padding: 8px; margin-bottom: 10px; max-height: 300px; overflow: auto; }");
                out.println("  .ph-review-project { margin-bottom: 10px; }");
                out.println("  .ph-review-project-title { font-weight: bold; color: #415341; margin: 4px 0 6px 0; }");
                out.println("  .ph-review-action { display: block; margin: 4px 0; font-size: 12px; color: #364033; }");
                out.println("  .ph-review-action input { margin-right: 6px; }");

                out.println(
                                "  .ph-dev-label { display: none; font-size: 10px; font-weight: bold; letter-spacing: 0.04em; text-transform: uppercase; color: #796f62; margin-bottom: 4px; }");
                out.println("  .ph-dev-labels-enabled .ph-dev-label { display: block; }");

                out.println("  @media (max-width: 1180px) { .ph-shell { grid-template-columns: 1fr; } }");
                out.println(
                                "  .ph-links-list { list-style: none; margin: 6px 0 10px 0; padding: 0; display: flex; flex-direction: column; gap: 6px; }");
                out.println(
                                "  .ph-link-item { display: flex; align-items: flex-start; gap: 6px; font-size: 12px; border: 1px solid #e0d8cb; border-radius: 4px; padding: 5px 7px; background: #faf8f4; }");
                out.println(
                                "  .ph-link-item span { flex: 1; color: #364033; }");
                out.println(
                                "  .ph-link-resolved { list-style: disc; margin: 4px 0 0 16px; padding: 0; }");
                out.println(
                                "  .ph-link-resolved li { color: #5f6d5f; font-size: 11px; margin-bottom: 2px; }");
                out.println(
                                "  .ph-patch-link-form { display: flex; gap: 6px; align-items: center; margin-bottom: 6px; }");
                out.println(
                                "  .ph-patch-link-form select { flex: 1; padding: 5px 6px; border: 1px solid #d2c8ba; border-radius: 4px; font-size: 12px; }");
                out.println(
                                "  @media (max-width: 700px) { .ph-inline-form-row { flex-wrap: wrap; } .ph-context-label { min-width: 0; } .ph-form-actions-inline { width: 100%; } }");
                out.println("</style>");
        }

        private void printDevLabel(PrintWriter out, String label) {
                out.println("<div class=\"ph-dev-label\">" + escapeHtml(label) + "</div>");
        }

        private Project loadSelectedProject(AppReq appReq, ProjectHealthPageModel model) {
                if (appReq == null || model == null || !model.isSelectedProjectAvailable()) {
                        return null;
                }
                return (Project) appReq.getDataSession().get(Project.class, model.getSelectedProjectId());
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

        private String escapeHtmlWithBreaks(String value) {
                if (value == null) {
                        return "";
                }
                return escapeHtml(value).replace("\r\n", "\n").replace("\r", "\n").replace("\n", "<br/>");
        }

        private String projectSelectHref(ProjectHealthPageModel model, int projectId) {
                StringBuilder href = new StringBuilder("ProjectHealthServlet?projectId=")
                                .append(projectId);
                if (model != null && model.isPatchTagMode() && model.getSelectedPatchTagKey() != null) {
                        href.append("&patchTag=").append(escapeUrl(model.getSelectedPatchTagKey()));
                }
                if (model != null && model.getSelectedPrivateProjectId() != null
                                && model.getSelectedPrivateProjectId().intValue() > 0) {
                        href.append("&privateProjectId=").append(model.getSelectedPrivateProjectId().intValue());
                }
                return href.toString();
        }

        private String factsLink(ProjectHealthPageModel model, Integer factDefinitionId, String factGroup) {
                StringBuilder href = new StringBuilder("ProjectHealthServlet?action=editFacts");
                if (factDefinitionId != null && factDefinitionId.intValue() > 0) {
                        href.append("&factDefinitionId=").append(factDefinitionId.intValue());
                }
                if (factGroup != null && factGroup.trim().length() > 0) {
                        href.append("&factGroup=").append(escapeUrl(factGroup.trim()));
                }
                return href.toString();
        }

        private void printFactInputTypeOption(PrintWriter out, String selectedValue, String optionValue) {
                boolean selected = optionValue.equalsIgnoreCase(n(selectedValue));
                out.println("      <option value=\"" + optionValue + "\"" + (selected ? " selected" : "") + ">"
                                + optionValue + "</option>");
        }

        private String escapeUrl(String value) {
                if (value == null) {
                        return "";
                }
                try {
                        return java.net.URLEncoder.encode(value, "UTF-8");
                } catch (Exception e) {
                        return value;
                }
        }

        private String escapeJsString(String value) {
                if (value == null) {
                        return "";
                }
                return value.replace("\\", "\\\\")
                                .replace("'", "\\'")
                                .replace("\"", "\\\"")
                                .replace("\r", "\\r")
                                .replace("\n", "\\n")
                                .replace("</", "<\\/");
        }

        private String n(String value) {
                return value == null ? "" : value;
        }

        private List<String> splitNonEmptyLines(String value) {
                List<String> lines = new ArrayList<String>();
                if (value == null || value.trim().length() == 0) {
                        return lines;
                }
                String[] parts = value.split("\\r?\\n");
                for (String part : parts) {
                        if (part == null) {
                                continue;
                        }
                        String trimmed = part.trim();
                        if (trimmed.length() == 0) {
                                continue;
                        }
                        if (trimmed.startsWith("- ")) {
                                trimmed = trimmed.substring(2).trim();
                        }
                        if (trimmed.length() > 0) {
                                lines.add(trimmed);
                        }
                }
                return lines;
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
}
