package org.dandeliondaily.planahead.service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import org.dandeliondaily.dashboard.service.DashboardCurrentActionService;
import org.dandeliondaily.planahead.model.PlanAheadBoardModel;
import org.dandeliondaily.planahead.model.PlanAheadMutationResult;
import org.dandeliondaily.planahead.render.PlanAheadPageRenderer;
import org.dandeliondaily.shared.service.LinkedMeetingService;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.model.BillCode;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.ProjectStatus;
import org.openimmunizationsoftware.pt.model.TemplateType;
import org.openimmunizationsoftware.pt.model.TimeSlot;

public class PlanAheadMutationService {

    static final String STATUS_ACTIVE = ProjectStatus.ACTIVE.getDatabaseValue();
    static final String BILLABLE_YES = "Y";
    private static final TimeZone UTC_TIME_ZONE = TimeZone.getTimeZone("UTC");

    private final PlanAheadBoardService boardService = new PlanAheadBoardService();
    private final PlanAheadPageRenderer renderer = new PlanAheadPageRenderer();
    private final DashboardCurrentActionService dashboardCurrentActionService = new DashboardCurrentActionService();
    private final TemplateEditService templateEditService = new TemplateEditService();

    public PlanAheadMutationResult moveCard(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        boolean personalMode = isPersonalMode(appReq);
        String actionNextIdString = appReq.getRequest().getParameter("actionNextId");
        String targetDateString = appReq.getRequest().getParameter("targetDate");
        String targetRow = n(appReq.getRequest().getParameter("targetRow")).trim().toLowerCase();

        int actionNextId;
        try {
            actionNextId = Integer.parseInt(n(actionNextIdString).trim());
        } catch (NumberFormatException nfe) {
            result.setSuccess(false);
            result.setMessage("actionNextId must be a whole number");
            return result;
        }

        Date targetDate = parseDay(targetDateString);
        if (targetDate == null) {
            result.setSuccess(false);
            result.setMessage("targetDate must be in yyyy-MM-dd format");
            return result;
        }

        String targetActionType = boardService.resolveActionTypeForRowKey(targetRow);
        TimeSlot targetTimeSlot = boardService.resolveTimeSlotForRowKey(targetRow);
        if (!personalMode && targetActionType.length() == 0) {
            result.setSuccess(false);
            result.setMessage("targetRow is invalid");
            return result;
        }
        if (personalMode && targetTimeSlot == null) {
            result.setSuccess(false);
            result.setMessage("targetRow is invalid");
            return result;
        }

        String todayKey = toDayKey(stripToDate(appReq.getWebUser().getToday(), appReq));
        if (isBeforeDay(targetDate, todayKey)) {
            result.setSuccess(false);
            result.setMessage("Cannot move cards to a past date");
            return result;
        }

        Session dataSession = appReq.getDataSession();
        Transaction transaction = dataSession.beginTransaction();
        String sourceDayKey;
        String sourceRowKey;
        try {
            ActionNext action = (ActionNext) dataSession.get(ActionNext.class, actionNextId);
            if (action == null) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action not found");
                return result;
            }
            if (!isOwnedByCurrentWorkspace(action.getWorkspaceId(), appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action is not available for this workspace");
                return result;
            }
            if (!isActionCompatibleWithMode(action, appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage(personalMode ? "Only personal actions are available in Personal mode"
                        : "Only work actions are available in Work mode");
                return result;
            }

            String meetingError = LinkedMeetingService.actionTypeError(
                    dataSession, action, personalMode ? ProjectNextActionType.WILL : targetActionType);
            if (meetingError != null) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage(meetingError);
                return result;
            }
            Date actionDate = action.getNextActionDate();
            if (actionDate != null && toDayKey(actionDate).compareTo(todayKey) < 0) {
                sourceDayKey = todayKey;
                sourceRowKey = PlanAheadBoardService.ROW_OVERDUE;
            } else {
                sourceDayKey = toDayKey(actionDate);
                sourceRowKey = resolveRowKeyForAction(action, appReq);
            }

            if (personalMode) {
                action.setTimeSlot(targetTimeSlot);
                action.setNextActionType(ProjectNextActionType.WILL);
            } else {
                action.setNextActionType(targetActionType);
            }
            action.setNextActionDate(targetDate);
            action.setNextChangeDate(new Date());
            dataSession.update(action);
            transaction.commit();
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }

        dashboardCurrentActionService.handoffCurrentActionIfMovedOffToday(appReq,
                (ActionNext) dataSession.get(ActionNext.class, actionNextId));

        Date windowStart = boardService.resolveWindowStart(appReq);
        PlanAheadBoardModel boardModel = boardService.buildBoard(appReq, windowStart);

        Set<String> cellIds = new LinkedHashSet<String>();
        if (sourceDayKey.length() > 0 && sourceRowKey.length() > 0) {
            cellIds.add(PlanAheadPageRenderer.kanbanCellDomId(sourceDayKey, sourceRowKey));
        }
        String targetDayKey = toDayKey(targetDate);
        cellIds.add(PlanAheadPageRenderer.kanbanCellDomId(targetDayKey, targetRow));

        String overdueCellId = PlanAheadPageRenderer.kanbanCellDomId(todayKey,
                PlanAheadBoardService.ROW_OVERDUE);
        if (cellIds.contains(overdueCellId)) {
            result.getAffectedCellsHtml().put(overdueCellId,
                    renderer.renderOverdueCellHtml(boardModel.getOverdueRow(), boardModel.isWorkMode()));
            cellIds.remove(overdueCellId);
        }
        for (PlanAheadBoardModel.RowModel rowModel : boardModel.getRows()) {
            for (PlanAheadBoardModel.CellModel cellModel : rowModel.getCells()) {
                String domId = PlanAheadPageRenderer.kanbanCellDomId(cellModel.getDayKey(), cellModel.getRowKey());
                if (cellIds.contains(domId)) {
                    result.getAffectedCellsHtml().put(domId,
                            renderer.renderKanbanCellHtml(cellModel, boardModel.isWorkMode()));
                }
            }
        }

        Set<String> headerDayKeys = new LinkedHashSet<String>();
        if (sourceDayKey.length() > 0) {
            headerDayKeys.add(sourceDayKey);
        }
        headerDayKeys.add(targetDayKey);
        for (PlanAheadBoardModel.DayHeaderModel dayHeaderModel : boardModel.getDayHeaders()) {
            if (headerDayKeys.contains(dayHeaderModel.getDayKey())) {
                result.getAffectedHeadersHtml().put(
                        PlanAheadPageRenderer.dayHeaderDomId(dayHeaderModel.getDayKey()),
                        renderer.renderDayHeader(dayHeaderModel));
            }
        }

        result.setSuccess(true);
        result.setMessage("Card moved");
        return result;
    }

    public PlanAheadMutationResult saveCardEstimate(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        boolean personalMode = isPersonalMode(appReq);
        if (personalMode) {
            result.setSuccess(false);
            result.setMessage("Estimate editing is only available in Work mode");
            return result;
        }
        String actionNextIdString = appReq.getRequest().getParameter("actionNextId");
        int actionNextId;
        try {
            actionNextId = Integer.parseInt(n(actionNextIdString).trim());
        } catch (NumberFormatException nfe) {
            result.setSuccess(false);
            result.setMessage("actionNextId must be a whole number");
            return result;
        }

        Integer nextTimeEstimate = parseIntegerOrNull(appReq.getRequest().getParameter("nextTimeEstimate"));
        if (nextTimeEstimate == null) {
            nextTimeEstimate = Integer.valueOf(0);
        }
        if (nextTimeEstimate.intValue() < 0) {
            result.setSuccess(false);
            result.setMessage("nextTimeEstimate cannot be negative");
            return result;
        }

        Session dataSession = appReq.getDataSession();
        Transaction transaction = dataSession.beginTransaction();
        String dayKey;
        String rowKey;
        try {
            ActionNext action = (ActionNext) dataSession.get(ActionNext.class, actionNextId);
            if (action == null) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action not found");
                return result;
            }
            if (!isOwnedByCurrentWorkspace(action.getWorkspaceId(), appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action is not available for this workspace");
                return result;
            }
            if (!isActionCompatibleWithMode(action, appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Only work actions are available in Work mode");
                return result;
            }

            dayKey = toDayKey(action.getNextActionDate());
            rowKey = boardService.resolveRowKeyForActionType(action.getNextActionType());
            String estTodayKey = toDayKey(stripToDate(appReq.getWebUser().getToday(), appReq));
            if (dayKey.compareTo(estTodayKey) < 0) {
                dayKey = estTodayKey;
                rowKey = PlanAheadBoardService.ROW_OVERDUE;
            } else if (rowKey.length() == 0) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action type is not editable in Plan Ahead");
                return result;
            }

            action.setNextTimeEstimate(nextTimeEstimate);
            action.setNextChangeDate(new Date());
            dataSession.update(action);
            transaction.commit();
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }

        Date windowStart = boardService.resolveWindowStart(appReq);
        PlanAheadBoardModel boardModel = boardService.buildBoard(appReq, windowStart);

        String cellId = PlanAheadPageRenderer.kanbanCellDomId(dayKey, rowKey);
        if (PlanAheadBoardService.ROW_OVERDUE.equals(rowKey)) {
            result.getAffectedCellsHtml().put(cellId,
                    renderer.renderOverdueCellHtml(boardModel.getOverdueRow(), boardModel.isWorkMode()));
        } else {
            for (PlanAheadBoardModel.RowModel rowModel : boardModel.getRows()) {
                for (PlanAheadBoardModel.CellModel cellModel : rowModel.getCells()) {
                    String domId = PlanAheadPageRenderer.kanbanCellDomId(cellModel.getDayKey(),
                            cellModel.getRowKey());
                    if (cellId.equals(domId)) {
                        result.getAffectedCellsHtml().put(domId,
                                renderer.renderKanbanCellHtml(cellModel, boardModel.isWorkMode()));
                    }
                }
            }
        }

        for (PlanAheadBoardModel.DayHeaderModel dayHeaderModel : boardModel.getDayHeaders()) {
            if (dayKey.equals(dayHeaderModel.getDayKey())) {
                result.getAffectedHeadersHtml().put(
                        PlanAheadPageRenderer.dayHeaderDomId(dayHeaderModel.getDayKey()),
                        renderer.renderDayHeader(dayHeaderModel));
                break;
            }
        }

        result.setSuccess(true);
        result.setMessage("Estimate updated");
        return result;
    }

    public PlanAheadMutationResult saveCardDescriptionInline(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        boolean personalMode = isPersonalMode(appReq);
        String actionNextIdString = appReq.getRequest().getParameter("actionNextId");
        int actionNextId;
        try {
            actionNextId = Integer.parseInt(n(actionNextIdString).trim());
        } catch (NumberFormatException nfe) {
            result.setSuccess(false);
            result.setMessage("actionNextId must be a whole number");
            return result;
        }

        String nextDescription = clip(n(appReq.getRequest().getParameter("nextDescription")), 12000);

        Session dataSession = appReq.getDataSession();
        Transaction transaction = dataSession.beginTransaction();
        String dayKey;
        String rowKey;
        try {
            ActionNext action = (ActionNext) dataSession.get(ActionNext.class, actionNextId);
            if (action == null) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action not found");
                return result;
            }
            if (!isOwnedByCurrentWorkspace(action.getWorkspaceId(), appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action is not available for this workspace");
                return result;
            }
            if (!isActionCompatibleWithMode(action, appReq)) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage(personalMode ? "Only personal actions are available in Personal mode"
                        : "Only work actions are available in Work mode");
                return result;
            }
            if (action.getNextActionDate() == null) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action date is required for inline description editing");
                return result;
            }

            dayKey = toDayKey(action.getNextActionDate());
            rowKey = resolveRowKeyForAction(action, appReq);
            String descTodayKey = toDayKey(stripToDate(appReq.getWebUser().getToday(), appReq));
            if (dayKey.compareTo(descTodayKey) < 0) {
                dayKey = descTodayKey;
                rowKey = PlanAheadBoardService.ROW_OVERDUE;
            } else if (rowKey.length() == 0) {
                transaction.rollback();
                result.setSuccess(false);
                result.setMessage("Action type is not editable in Plan Ahead");
                return result;
            }

            action.setNextDescription(nextDescription);
            action.setNextChangeDate(new Date());
            dataSession.update(action);
            transaction.commit();
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }

        Date windowStart = boardService.resolveWindowStart(appReq);
        PlanAheadBoardModel boardModel = boardService.buildBoard(appReq, windowStart);

        String cellId = PlanAheadPageRenderer.kanbanCellDomId(dayKey, rowKey);
        if (PlanAheadBoardService.ROW_OVERDUE.equals(rowKey)) {
            result.getAffectedCellsHtml().put(cellId,
                    renderer.renderOverdueCellHtml(boardModel.getOverdueRow(), boardModel.isWorkMode()));
        } else {
            for (PlanAheadBoardModel.RowModel rowModel : boardModel.getRows()) {
                for (PlanAheadBoardModel.CellModel cellModel : rowModel.getCells()) {
                    String domId = PlanAheadPageRenderer.kanbanCellDomId(cellModel.getDayKey(),
                            cellModel.getRowKey());
                    if (cellId.equals(domId)) {
                        result.getAffectedCellsHtml().put(domId,
                                renderer.renderKanbanCellHtml(cellModel, boardModel.isWorkMode()));
                    }
                }
            }
        }

        for (PlanAheadBoardModel.DayHeaderModel dayHeaderModel : boardModel.getDayHeaders()) {
            if (dayKey.equals(dayHeaderModel.getDayKey())) {
                result.getAffectedHeadersHtml().put(
                        PlanAheadPageRenderer.dayHeaderDomId(dayHeaderModel.getDayKey()),
                        renderer.renderDayHeader(dayHeaderModel));
                break;
            }
        }

        result.setSuccess(true);
        result.setMessage("Description updated");
        return result;
    }

    /**
     * The Templates page's save. The form always sends every field, so this replaces the whole
     * template; {@link TemplateEditService} does the work (shared with MCP's update_template).
     */
    public PlanAheadMutationResult saveTemplateEdit(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        TemplateEditService.Edit edit = new TemplateEditService.Edit();
        edit.allowConvertAction = true;
        edit.mode = isPersonalMode(appReq) ? TemplateEditService.MODE_PERSONAL : TemplateEditService.MODE_WORK;

        String actionNextIdString = n(appReq.getRequest().getParameter("actionNextId")).trim();
        if (actionNextIdString.length() > 0) {
            try {
                edit.templateId = Integer.valueOf(Integer.parseInt(actionNextIdString));
            } catch (NumberFormatException nfe) {
                result.setSuccess(false);
                result.setMessage("actionNextId must be a whole number");
                return result;
            }
        }
        edit.description = n(appReq.getRequest().getParameter("nextDescription"));
        String templateTypeId = n(appReq.getRequest().getParameter("templateType")).trim();
        edit.templateType = TemplateType.getTemplateType(templateTypeId);
        if (edit.templateType == null) {
            result.setSuccess(false);
            result.setMessage("templateType is required");
            return result;
        }
        if (isPersonalMode(appReq)) {
            TimeSlot timeSlot = TimeSlot.getTimeSlot(n(appReq.getRequest().getParameter("timeSlot")).trim());
            edit.timeSlot = (timeSlot == null ? TimeSlot.AFTERNOON : timeSlot).getId();
        } else {
            edit.nextActionType = n(appReq.getRequest().getParameter("nextActionType")).trim();
        }
        Integer nextTimeEstimate = parseIntegerOrNull(appReq.getRequest().getParameter("nextTimeEstimate"));
        edit.estimateMinutes = nextTimeEstimate == null ? Integer.valueOf(0) : nextTimeEstimate;
        edit.missedActionBehavior = n(appReq.getRequest().getParameter("missedActionBehavior"));
        edit.autoGenerate = Boolean.valueOf("Y".equals(n(appReq.getRequest().getParameter("autoGenerate")).trim()));
        edit.scheduleDaysOfWeek = n(appReq.getRequest().getParameter("scheduleDaysOfWeek"));
        edit.scheduleDaysOfMonth = n(appReq.getRequest().getParameter("scheduleDaysOfMonth"));
        edit.scheduleDaysOfQuarter = n(appReq.getRequest().getParameter("scheduleDaysOfQuarter"));
        edit.scheduleDaysOfYear = n(appReq.getRequest().getParameter("scheduleDaysOfYear"));
        if (edit.templateType == TemplateType.INTERVAL) {
            edit.scheduleIntervalDays = parseIntegerOrNull(appReq.getRequest().getParameter("scheduleIntervalDays"));
        }
        edit.linkUrl = n(appReq.getRequest().getParameter("linkUrl"));
        edit.notes = n(appReq.getRequest().getParameter("nextNote"));
        Integer projectId = parseIntegerOrNull(appReq.getRequest().getParameter("projectId"));
        edit.projectId = projectId == null ? Integer.valueOf(0) : projectId;
        edit.attentionMode = appReq.getRequest().getParameter("attentionMode");
        // "Performed by" and the agent handoff are only changed when the form sent them, so older
        // callers of saveTemplate leave them as they are.
        if (appReq.getRequest().getParameter("performedByAgent") != null) {
            edit.agentSent = true;
            edit.agent = appReq.getRequest().getParameter("performedByAgent");
            edit.agentHandoffMode = appReq.getRequest().getParameter("agentHandoffMode");
            try {
                edit.agentHandoffTemplateId = parseHandoffId(appReq.getRequest().getParameter("agentHandoffTemplateId"),
                        "template");
                edit.agentHandoffProjectId = parseHandoffId(appReq.getRequest().getParameter("agentHandoffProjectId"),
                        "project");
            } catch (IllegalArgumentException invalid) {
                result.setSuccess(false);
                result.setMessage(invalid.getMessage());
                return result;
            }
            edit.agentWorkloadKey = appReq.getRequest().getParameter("agentWorkloadKey");
        }

        TemplateEditService.Owner owner = templateOwner(appReq);
        Session dataSession = appReq.getDataSession();
        TemplateEditService.Saved saved;
        Transaction transaction = dataSession.beginTransaction();
        try {
            saved = templateEditService.save(dataSession, owner, edit);
            transaction.commit();
        } catch (TemplateEditService.TemplateEditException invalid) {
            transaction.rollback();
            result.setSuccess(false);
            result.setMessage(invalid.getMessage());
            return result;
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }

        if (saved.isPerTargetAgent()) {
            result.setSuccess(true);
            result.setMessage("Template saved. Dandelion makes its agent preps from each occurrence of the other "
                    + "template, so it has no schedule of its own and its open preps were left as they are.");
            return result;
        }
        String summary = syncTemplate(dataSession, owner, saved);
        result.setSuccess(true);
        result.setMessage((saved.isCreated() ? "Template created" : "Template saved")
                + (summary.length() > 0 ? ": " + summary : ""));
        return result;
    }

    /** Deletes a template and cancels its open actions from today on. */
    public PlanAheadMutationResult deleteTemplateEdit(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        Integer templateId = requireTemplateId(appReq, result);
        if (templateId == null) {
            return result;
        }
        Session dataSession = appReq.getDataSession();
        TemplateSyncCounts counts;
        Transaction transaction = dataSession.beginTransaction();
        try {
            counts = templateEditService.delete(dataSession, templateOwner(appReq), templateId.intValue());
            transaction.commit();
        } catch (TemplateEditService.TemplateEditException invalid) {
            transaction.rollback();
            result.setSuccess(false);
            result.setMessage(invalid.getMessage());
            return result;
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }
        String summary = counts.summary();
        result.setSuccess(true);
        result.setMessage("Template deleted" + (summary.length() > 0 ? ": " + summary : ""));
        return result;
    }

    /** Turns a template's auto-generate back on and generates its upcoming actions. */
    public PlanAheadMutationResult reactivateTemplate(AppReq appReq) {
        PlanAheadMutationResult result = new PlanAheadMutationResult();
        Integer templateId = requireTemplateId(appReq, result);
        if (templateId == null) {
            return result;
        }
        TemplateEditService.Owner owner = templateOwner(appReq);
        Session dataSession = appReq.getDataSession();
        TemplateEditService.Saved saved;
        Transaction transaction = dataSession.beginTransaction();
        try {
            saved = templateEditService.reactivate(dataSession, owner, templateId.intValue());
            transaction.commit();
        } catch (TemplateEditService.TemplateEditException invalid) {
            transaction.rollback();
            result.setSuccess(false);
            result.setMessage(invalid.getMessage());
            return result;
        } catch (RuntimeException re) {
            transaction.rollback();
            throw re;
        }
        String summary = syncTemplate(dataSession, owner, saved);
        result.setSuccess(true);
        result.setMessage("Template reactivated" + (summary.length() > 0 ? ": " + summary : ""));
        return result;
    }

    /**
     * Cascades a saved template to its actions in its own transaction; the template stays saved
     * if this fails, and the nightly scheduler catches up.
     */
    private String syncTemplate(Session dataSession, TemplateEditService.Owner owner,
            TemplateEditService.Saved saved) {
        Transaction syncTx = dataSession.beginTransaction();
        try {
            TemplateSyncCounts counts = templateEditService.sync(dataSession, owner, saved);
            syncTx.commit();
            return counts.summary();
        } catch (RuntimeException e) {
            syncTx.rollback();
            System.err.println("[TemplateManagement] Schedule sync failed for template "
                    + saved.getTemplateId() + ": " + e.getMessage());
            return "";
        }
    }

    private TemplateEditService.Owner templateOwner(AppReq appReq) {
        return new TemplateEditService.Owner(appReq.getActiveWorkspaceId(), appReq.getWebUser().getContactId(),
                appReq.getWebUser().getProjectContact(),
                LocalDate.now(appReq.getWebUser().getTimeZone().toZoneId()));
    }

    private Integer requireTemplateId(AppReq appReq, PlanAheadMutationResult result) {
        try {
            return Integer.valueOf(Integer.parseInt(n(appReq.getRequest().getParameter("actionNextId")).trim()));
        } catch (NumberFormatException nfe) {
            result.setSuccess(false);
            result.setMessage("actionNextId must be a whole number");
            return null;
        }
    }

    private static Integer parseHandoffId(String raw, String what) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() == 0) {
            return null;
        }
        try {
            int number = Integer.parseInt(value);
            if (number > 0) {
                return Integer.valueOf(number);
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw new IllegalArgumentException("The handoff " + what + " must be a number.");
    }

    Date parseDay(String value) {
        if (value == null || value.trim().length() == 0) {
            return null;
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        sdf.setTimeZone(UTC_TIME_ZONE);
        try {
            return sdf.parse(value.trim());
        } catch (ParseException e) {
            return null;
        }
    }

    private Date stripToDate(Date date, AppReq appReq) {
        java.util.Calendar calendar = appReq.getWebUser().getCalendar();
        calendar.setTime(date);
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0);
        calendar.set(java.util.Calendar.MINUTE, 0);
        calendar.set(java.util.Calendar.SECOND, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    String toDayKey(Date day) {
        if (day == null) {
            return "";
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setTimeZone(UTC_TIME_ZONE);
        return sdf.format(day);
    }

    boolean isBeforeDay(Date day, String referenceDayKey) {
        if (day == null || referenceDayKey == null) {
            return false;
        }
        String dayKey = toDayKey(day);
        if (dayKey.length() == 0 || referenceDayKey.length() == 0) {
            return false;
        }
        return dayKey.compareTo(referenceDayKey) < 0;
    }

    private boolean isOwnedByCurrentWorkspace(Integer actionWorkspaceId, AppReq appReq) {
        if (actionWorkspaceId == null || appReq.getWebUser() == null || appReq.getActiveWorkspaceId() == null) {
            return false;
        }
        return actionWorkspaceId.equals(appReq.getActiveWorkspaceId());
    }

    String n(String value) {
        return value == null ? "" : value;
    }

    Integer parseIntegerOrNull(String value) {
        if (value == null || value.trim().length() == 0) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException nfe) {
            return null;
        }
    }

    String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        String v = value.trim();
        if (v.length() <= max) {
            return v;
        }
        return v.substring(0, max);
    }

    private String resolveMode(AppReq appReq) {
        return boardService.resolveMode(appReq);
    }

    private boolean isPersonalMode(AppReq appReq) {
        return PlanAheadBoardService.MODE_PERSONAL.equalsIgnoreCase(resolveMode(appReq));
    }

    private boolean isActionCompatibleWithMode(ActionNext action, AppReq appReq) {
        if (action == null) {
            return false;
        }
        boolean personalMode = isPersonalMode(appReq);
        return personalMode ? !action.isBillable() : action.isBillable();
    }

    private String resolveRowKeyForAction(ActionNext action, AppReq appReq) {
        if (action == null) {
            return "";
        }
        if (isPersonalMode(appReq)) {
            return boardService.resolveRowKeyForTimeSlot(action.getTimeSlot());
        }
        return boardService.resolveRowKeyForActionType(action.getNextActionType());
    }

    List<Project> filterProjectsForTemplateMode(List<Project> projects, Map<String, BillCode> billCodeMap,
            boolean personalMode) {
        List<Project> result = new ArrayList<Project>();
        for (Project project : projects) {
            boolean billable = isBillableProject(project, billCodeMap);
            if (personalMode ? !billable : billable) {
                result.add(project);
            }
        }
        return result;
    }

    boolean isBillableProject(Project project, Map<String, BillCode> billCodeMap) {
        if (project == null) {
            return false;
        }
        String code = project.getBillCode();
        if (code == null || code.trim().length() == 0) {
            return false;
        }
        BillCode billCode = billCodeMap.get(code);
        if (billCode == null) {
            return false;
        }
        return BILLABLE_YES.equals(billCode.getBillable());
    }

    /** "MON, TUE, WED" stays as typed when it fits the column; longer lists become "MON,TUE,...". */
    static String compactDays(String value) {
        if (value == null || value.length() <= 30) {
            return value == null ? "" : value;
        }
        StringBuilder sb = new StringBuilder();
        for (String part : value.toUpperCase().split("[,\\s]+")) {
            if (part.length() > 0) {
                sb.append(sb.length() == 0 ? "" : ",").append(part);
            }
        }
        return sb.toString();
    }
}
