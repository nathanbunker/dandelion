package org.dandeliondaily.planahead.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.hibernate.Query;
import org.hibernate.Session;
import org.dandeliondaily.shared.service.ActionNotesService;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ActionNextTemplateConfig;
import org.openimmunizationsoftware.pt.model.BillExpected;
import org.openimmunizationsoftware.pt.model.ProjectNextActionStatus;
import org.openimmunizationsoftware.pt.model.TemplateType;

/**
 * Generates and manages recurring template instances.
 *
 * Callers are responsible for wrapping calls in a Hibernate transaction.
 * This service performs DB reads and writes but does not open, commit,
 * or roll back transactions itself.
 */
public class TemplateGenerationService {

    private static final Logger LOGGER = Logger.getLogger(TemplateGenerationService.class.getName());

    private static final String STATUS_READY = ProjectNextActionStatus.READY.getId();
    private static final String STATUS_CANCELLED = ProjectNextActionStatus.CANCELLED.getId();
    private static final int CARRY_SEARCH_DAYS = 366;

    private final SchedulePatternEvaluator patternEvaluator = new SchedulePatternEvaluator();
    private final ActionNotesService actionNotesService = new ActionNotesService();

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Reconcile template instances from today through today+advanceDays for every
     * active template owned by the given workspace/contact. Billable templates are
     * restricted to working days; personal templates use calendar days.
     */
    public int generateForwardWindow(Session session, int workspaceId, int contactId,
            LocalDate today, int advanceDays) {
        LocalDate windowEnd = today.plusDays(advanceDays);
        List<ActionNext> templates = loadTemplateRoots(session, workspaceId, contactId);
        TemplateWorkdayCalendar workdayCalendar = loadWorkdayCalendar(
                session, contactId, today.minusDays(CARRY_SEARCH_DAYS),
                windowEnd.plusDays(CARRY_SEARCH_DAYS));
        LOGGER.fine("[TemplateGeneration] Begin workspace=" + workspaceId
                + " contact=" + contactId
                + " today=" + today
                + " windowEnd=" + windowEnd
                + " templates=" + templates.size());
        int total = 0;
        for (ActionNext template : templates) {
            try {
                int created = generateForTemplate(session, template, today, windowEnd, workdayCalendar, false,
                        false, new TemplateSyncCounts());
                total += created;
                LOGGER.fine("[TemplateGeneration] Template " + template.getActionNextId()
                        + " created=" + created);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "[TemplateGeneration] Error template=" + template.getActionNextId(), e);
            }
        }
        LOGGER.fine("[TemplateGeneration] End workspace=" + workspaceId
                + " contact=" + contactId
                + " totalCreated=" + total);
        return total;
    }

    /**
     * After a template definition is saved, propagate changed fields to all future
     * READY instances (today and later). Today's instance is also updated unless it
     * has BillEntry records, in which case it is left untouched.
     *
     * If autoGenerate was just turned off, all future READY instances are
     * cancelled.
     */
    public void propagateTemplateEdit(Session session, ActionNext template,
            int workspaceId, int contactId, LocalDate today) {
        propagateTemplateEdit(session, template, workspaceId, contactId, today, null, new TemplateSyncCounts());
    }

    /**
     * As {@link #propagateTemplateEdit(Session, ActionNext, int, int, LocalDate)}, counting what
     * changed. When {@code previousNotes} is not null, an instance whose notes still equal the
     * template's previous notes (nobody wrote on that occurrence) gets the template's new notes;
     * an instance with its own notes keeps them.
     */
    void propagateTemplateEdit(Session session, ActionNext template,
            int workspaceId, int contactId, LocalDate today, String previousNotes,
            TemplateSyncCounts counts) {
        Date todayDate = toUtcDate(today);
        ActionNextTemplateConfig config = (ActionNextTemplateConfig) session.get(
                ActionNextTemplateConfig.class, template.getActionNextId());
        boolean rescheduleLocked = isRescheduleLocked(config);

        if (config != null && !config.isAutoGenerate()) {
            counts.cancelled += cancelFutureReadyInstances(session, template.getActionNextId(),
                    workspaceId, contactId, todayDate);
            return;
        }

        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null and an.nextActionDate >= :today "
                        + "and an.nextActionStatusString = :ready");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("templateId", template.getActionNextId());
        query.setParameter("today", todayDate);
        query.setParameter("ready", STATUS_READY);
        @SuppressWarnings("unchecked")
        List<ActionNext> instances = query.list();

        for (ActionNext instance : instances) {
            boolean isToday = isSameDay(instance.getNextActionDate(), todayDate);
            if (shouldPreserveBilledToday(isToday,
                    isToday && hasBillEntries(session, instance.getActionNextId()))) {
                continue; // protect billed work
            }
            copyTemplateFieldsToInstance(template, instance, rescheduleLocked);
            if (previousNotes != null && notesUntouched(instance, previousNotes)) {
                actionNotesService.initialize(instance, template.getNextNotes());
            }
            session.update(instance);
            counts.refreshed++;
        }
    }

    /** True when the instance's notes are still the template notes it was generated with. */
    static boolean notesUntouched(ActionNext instance, String previousTemplateNotes) {
        return normalizeNotes(instance.getNextNotes()).equals(normalizeNotes(previousTemplateNotes));
    }

    private static String normalizeNotes(String notes) {
        String value = notes == null ? "" : notes.replace("\r\n", "\n").replace('\r', '\n');
        return value.trim().length() == 0 ? "" : value;
    }

    /**
     * A deleted template's open actions from today on are cancelled (today's is kept when time
     * has been billed to it). Callers must wrap this in a Hibernate transaction.
     */
    public TemplateSyncCounts cancelFutureInstances(Session session, ActionNext template, LocalDate today) {
        TemplateSyncCounts counts = new TemplateSyncCounts();
        counts.cancelled = cancelFutureReadyInstances(session, template.getActionNextId(),
                workspaceId(template), contactId(template), toUtcDate(today));
        return counts;
    }

    /**
     * Apply missed-action behavior to past READY template instances for all
     * templates owned by the given workspace/contact.
     *
     * AUTO_CANCEL: cancel the instance.
     * CARRY_FORWARD: move to the next eligible working date if no instance already
     * exists for this template on that date; otherwise cancel.
     * IGNORE: leave as-is.
     *
     * Called after generateForwardWindow so duplicate detection includes newly
     * generated occurrences. Routine reconciliation preserves carried instances
     * even when their new dates do not match the recurrence pattern.
     */
    public void applyMissedActionBehavior(Session session, int workspaceId, int contactId,
            LocalDate today) {
        Date todayDate = toUtcDate(today);
        LocalDate carrySearchEnd = today.plusDays(366);
        TemplateWorkdayCalendar workdayCalendar = loadWorkdayCalendar(
                session, contactId, today, carrySearchEnd);
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId is not null "
                        + "and an.nextActionDate is not null and an.nextActionDate < :today "
                        + "and an.nextActionStatusString = :ready");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("today", todayDate);
        query.setParameter("ready", STATUS_READY);
        @SuppressWarnings("unchecked")
        List<ActionNext> pastInstances = query.list();

        for (ActionNext instance : pastInstances) {
            ActionNext template = (ActionNext) session.get(ActionNext.class,
                    instance.getTemplateActionNextId());
            if (template == null) {
                continue;
            }
            ActionNextTemplateConfig config = (ActionNextTemplateConfig) session.get(
                    ActionNextTemplateConfig.class, template.getActionNextId());
            if (config == null) {
                continue;
            }
            String behavior = template.getTemplateType() == TemplateType.INTERVAL
                    ? "CARRY_FORWARD" : config.getMissedActionBehavior();
            if ("AUTO_CANCEL".equals(behavior)) {
                instance.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
                instance.setNextChangeDate(new Date());
                session.update(instance);
            } else if ("CARRY_FORWARD".equals(behavior)) {
                LocalDate carryDate = findNextEligibleDate(
                        workdayCalendar, template.isBillable(), today, carrySearchEnd);
                if (carryDate == null) {
                    continue;
                }
                Date carryDateValue = toUtcDate(carryDate);
                // An Interval template has one open occurrence; an occurrence done on that date
                // earlier must not cancel the one that is still due.
                boolean carryDateAlreadyHasInstance = template.getTemplateType() != TemplateType.INTERVAL
                        && dateHasActiveInstance(session,
                                template.getActionNextId(), workspaceId, contactId, carryDateValue);
                if (carryDateAlreadyHasInstance) {
                    instance.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
                } else {
                    instance.setNextActionDate(carryDateValue);
                    instance.setRescheduleLocked(false);
                }
                instance.setNextChangeDate(new Date());
                session.update(instance);
            }
            // IGNORE: leave as-is
        }
    }

    /**
     * Zero out actual minutes for past active items so today's display starts
     * fresh every day.
     */
    public void cleanupPastActualTimes(Session session, int workspaceId, int contactId,
            LocalDate today) {
        Date todayDate = toUtcDate(today);
        Query query = session.createQuery(
                "update ActionNext an set an.nextTimeActual = 0 "
                        + "where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.nextActionDate is not null and an.nextActionDate < :today "
                        + "and an.nextTimeActual > 0 "
                        + "and an.nextActionStatusString <> :cancelled "
                        + "and an.nextActionStatusString <> :completed");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("today", todayDate);
        query.setParameter("cancelled", STATUS_CANCELLED);
        query.setParameter("completed", ProjectNextActionStatus.COMPLETED.getId());
        query.executeUpdate();
    }

    /**
     * Called immediately after a template definition is saved via the UI.
     * Propagates field changes to future instances, cancels instances that no
     * longer match the updated schedule, and generates new instances for any
     * matching dates in [today, today+advanceDays] that don't yet have one.
     *
     * Callers must wrap this call in a Hibernate transaction.
     */
    public TemplateSyncCounts syncAfterEdit(Session session, ActionNext template,
            int workspaceId, int contactId, LocalDate today, int advanceDays) {
        return syncAfterEdit(session, template, workspaceId, contactId, today, advanceDays, null);
    }

    /**
     * As {@link #syncAfterEdit(Session, ActionNext, int, int, LocalDate, int, String)}, moving an
     * Interval template's open occurrence to its recomputed date (n days after the last one was
     * closed). An Interval template always has its open occurrence moved on this overload.
     */
    public TemplateSyncCounts syncAfterEdit(Session session, ActionNext template,
            int workspaceId, int contactId, LocalDate today, int advanceDays, String previousNotes) {
        return syncAfterEdit(session, template, workspaceId, contactId, today, advanceDays, previousNotes, true);
    }

    /**
     * As {@link #syncAfterEdit(Session, ActionNext, int, int, LocalDate, int)}; with
     * {@code previousNotes} (the template's notes before the edit) new template notes also reach
     * future open instances that still carry the old ones.
     */
    public TemplateSyncCounts syncAfterEdit(Session session, ActionNext template,
            int workspaceId, int contactId, LocalDate today, int advanceDays, String previousNotes,
            boolean intervalChanged) {
        TemplateSyncCounts counts = new TemplateSyncCounts();
        // Step 1 — propagate field changes and handle autoGenerate=N cancellation
        propagateTemplateEdit(session, template, workspaceId, contactId, today, previousNotes, counts);

        ActionNextTemplateConfig config = (ActionNextTemplateConfig) session.get(
                ActionNextTemplateConfig.class, template.getActionNextId());
        if (config == null || !config.isAutoGenerate()) {
            return counts;
        }

        TemplateType type = template.getTemplateType();
        if (type == null) {
            return counts;
        }
        if (template.getContactId() == null || template.getWorkspaceId() == null) {
            return counts;
        }

        LocalDate windowEnd = today.plusDays(advanceDays);
        TemplateWorkdayCalendar workdayCalendar = loadWorkdayCalendar(
                session, contactId, today.minusDays(CARRY_SEARCH_DAYS),
                windowEnd.plusDays(CARRY_SEARCH_DAYS));
        generateForTemplate(session, template, today, windowEnd, workdayCalendar, true, intervalChanged, counts);
        return counts;
    }

    // =========================================================================
    // Private generation helpers
    // =========================================================================

    @SuppressWarnings("unchecked")
    private List<ActionNext> loadTemplateRoots(Session session, int workspaceId, int contactId) {
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateTypeString is not null and an.templateTypeString <> '' "
                        + "and (an.templateActionNextId is null or an.templateActionNextId = 0) "
                        + "and an.nextActionStatusString <> :cancelled");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("cancelled", STATUS_CANCELLED);
        return query.list();
    }

    private int generateForTemplate(Session session, ActionNext template,
            LocalDate today, LocalDate windowEnd, TemplateWorkdayCalendar workdayCalendar,
            boolean templateEdited, boolean intervalChanged, TemplateSyncCounts counts) {
        int templateId = template.getActionNextId();
        ActionNextTemplateConfig config = (ActionNextTemplateConfig) session.get(
                ActionNextTemplateConfig.class, template.getActionNextId());
        if (config == null) {
            LOGGER.fine("[TemplateGeneration] Skip template=" + templateId + " reason=no_config");
            return 0;
        }
        if (!config.isAutoGenerate()) {
            LOGGER.fine("[TemplateGeneration] Skip template=" + templateId + " reason=auto_generate_off");
            return 0;
        }
        TemplateType type = template.getTemplateType();
        if (type == null) {
            LOGGER.fine("[TemplateGeneration] Skip template=" + templateId + " reason=no_template_type");
            return 0;
        }
        if (type == TemplateType.INTERVAL) {
            return generateInterval(session, template, config, today, workdayCalendar,
                    resolveZone(session, contactId(template)), intervalChanged, counts);
        }

        String missedActionBehavior = n(config.getMissedActionBehavior());
        boolean carryForward = template.isBillable() && "CARRY_FORWARD".equals(missedActionBehavior);
        LocalDate recurrenceStart = carryForward ? today.minusDays(CARRY_SEARCH_DAYS) : today;
        LocalDate carrySearchEnd = windowEnd.plusDays(CARRY_SEARCH_DAYS);
        String pattern = resolvePattern(type, config);
        // Working-day rules (last working day of the week, first working Monday, ...) resolve
        // against the person's day availability; for work templates that is the workday calendar.
        List<LocalDate> recurrenceDates = template.isBillable()
                ? patternEvaluator.matchingDates(type, pattern, recurrenceStart, windowEnd,
                        d -> workdayCalendar.isEligible(true, d))
                : patternEvaluator.matchingDates(type, pattern, recurrenceStart, windowEnd);
        Set<LocalDate> scheduledDates = resolveScheduledDates(recurrenceDates, workdayCalendar,
                template.isBillable(), missedActionBehavior, today, carrySearchEnd);
        LocalDate reconciliationEnd = windowEnd;
        for (LocalDate scheduledDate : scheduledDates) {
            if (scheduledDate.isAfter(reconciliationEnd)) {
                reconciliationEnd = scheduledDate;
            }
        }

        if (template.isBillable() && SchedulePatternEvaluator.hasWorkingDayToken(pattern)) {
            moveOffNonWorkingDays(session, template, type, pattern, today, workdayCalendar, counts);
        }

        // A carried instance can legitimately be off-pattern. Only an explicit
        // template edit should invalidate those dates.
        if (templateEdited) {
            // An edit checks every future open instance, not only the advance window: a carried
            // instance can sit beyond it. Dates the new schedule names out there are kept.
            LocalDate editEnd = today.plusDays(CARRY_SEARCH_DAYS);
            Set<LocalDate> eligible = new HashSet<LocalDate>(scheduledDates);
            if (editEnd.isAfter(reconciliationEnd)) {
                List<LocalDate> farDates = template.isBillable()
                        ? patternEvaluator.matchingDates(type, pattern, recurrenceStart, editEnd,
                                d -> workdayCalendar.isEligible(true, d))
                        : patternEvaluator.matchingDates(type, pattern, recurrenceStart, editEnd);
                eligible.addAll(resolveScheduledDates(farDates, workdayCalendar, template.isBillable(),
                        missedActionBehavior, today, editEnd.plusDays(CARRY_SEARCH_DAYS)));
            }
            counts.cancelled += cancelIneligibleReadyInstances(session, template.getActionNextId(),
                    workspaceId(template), contactId(template), today,
                    editEnd.isAfter(reconciliationEnd) ? editEnd : reconciliationEnd, eligible);
        } else if (!"CARRY_FORWARD".equals(missedActionBehavior)) {
            counts.cancelled += cancelIneligibleReadyInstances(session, template.getActionNextId(),
                    workspaceId(template), contactId(template), today, reconciliationEnd, scheduledDates);
        }

        Set<LocalDate> existingDates = loadExistingInstanceDates(session,
                template.getActionNextId(), workspaceId(template), contactId(template),
                today, reconciliationEnd);

        boolean rescheduleLocked = isRescheduleLocked(config);
        int count = 0;
        for (LocalDate date : scheduledDates) {
            if (!existingDates.contains(date)) {
                session.save(createInstance(template, date, rescheduleLocked));
                count++;
                counts.created++;
            }
        }

        LOGGER.fine("[TemplateGeneration] Evaluate template=" + templateId
                + " type=" + type
                + " pattern=" + n(pattern)
                + " from=" + today
                + " to=" + windowEnd
                + " scheduledDates=" + scheduledDates.size()
                + " existingDates=" + existingDates.size()
                + " created=" + count);

        config.setLastGeneratedDate(toUtcDate(windowEnd));
        session.update(config);
        return count;
    }

    Set<LocalDate> resolveScheduledDates(List<LocalDate> recurrenceDates,
            TemplateWorkdayCalendar workdayCalendar, boolean billable,
            String missedActionBehavior, LocalDate earliestDate, LocalDate carrySearchEnd) {
        Set<LocalDate> scheduledDates = new HashSet<LocalDate>();
        String behavior = n(missedActionBehavior);
        for (LocalDate recurrenceDate : recurrenceDates) {
            LocalDate scheduledDate = recurrenceDate;
            if (billable && !workdayCalendar.isEligible(true, recurrenceDate)) {
                if ("IGNORE".equals(behavior)) {
                    scheduledDate = recurrenceDate;
                } else if ("CARRY_FORWARD".equals(behavior)) {
                    scheduledDate = findNextEligibleDate(workdayCalendar, true,
                            recurrenceDate.plusDays(1), carrySearchEnd);
                } else {
                    scheduledDate = null;
                }
            }
            if (scheduledDate != null && !scheduledDate.isBefore(earliestDate)) {
                scheduledDates.add(scheduledDate);
            }
        }
        return scheduledDates;
    }

    private Set<LocalDate> loadExistingInstanceDates(Session session, int templateActionNextId,
            int workspaceId, int contactId, LocalDate from, LocalDate to) {
        Date fromDate = toUtcDate(from);
        Date toDate = toUtcDate(to);
        Query query = session.createQuery(
                "select an.nextActionDate from ActionNext an "
                        + "where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null "
                        + "and an.nextActionDate >= :fromDate and an.nextActionDate <= :toDate "
                        + "and an.nextActionStatusString <> :cancelled");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("templateId", templateActionNextId);
        query.setParameter("fromDate", fromDate);
        query.setParameter("toDate", toDate);
        query.setParameter("cancelled", STATUS_CANCELLED);
        @SuppressWarnings("unchecked")
        List<Date> dates = query.list();
        Set<LocalDate> result = new HashSet<>();
        for (Date d : dates) {
            result.add(toLocalDate(d));
        }
        return result;
    }

    ActionNext createInstance(ActionNext template, LocalDate date, boolean rescheduleLocked) {
        ActionNext instance = new ActionNext();
        instance.setProjectId(template.getProjectId());
        instance.setProject(template.getProject());
        instance.setContactId(template.getContactId());
        instance.setContact(template.getContact());
        instance.setWorkspaceId(template.getWorkspaceId());
        instance.setNextContactId(template.getNextContactId());
        instance.setNextProjectContact(template.getNextProjectContact());
        instance.setNextActionDate(toUtcDate(date));
        instance.setNextActionStatus(ProjectNextActionStatus.READY);
        instance.setTemplateActionNextId(template.getActionNextId());
        instance.setTemplateType(null); // generated instances are not templates
        instance.setNextActionType(template.getNextActionType());
        instance.setNextDescription(n(template.getNextDescription()));
        instance.setNextTimeEstimate(
                template.getNextTimeEstimate() == null ? 0 : template.getNextTimeEstimate());
        instance.setGamePoints(template.getGamePoints());
        instance.setTimeSlot(template.getTimeSlot());
        instance.setLinkUrl(n(template.getLinkUrl()));
        actionNotesService.initialize(instance, template.getNextNotes());
        instance.setProcessStage(template.getProcessStage());
        instance.setBillable(template.isBillable());
        instance.setPriorityLevel(template.getPriorityLevel());
        instance.setCompletionOrder(0);
        instance.setRescheduleLocked(rescheduleLocked);
        instance.setNextChangeDate(new Date());
        copyAgentFields(template, instance);
        return instance;
    }

    /**
     * "Performed by" follows the template like the other template fields: set on every new
     * instance and propagated to future READY instances on a template edit (the same policy that
     * already overwrites description, estimate and link there).
     */
    static void copyAgentFields(ActionNext template, ActionNext instance) {
        instance.setPerformedByAgent(template.getPerformedByAgent());
        instance.setAttentionMode(template.getAttentionMode());
    }

    private int cancelFutureReadyInstances(Session session, int templateActionNextId,
            int workspaceId, int contactId, Date fromDate) {
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null and an.nextActionDate >= :fromDate "
                        + "and an.nextActionStatusString = :ready");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("templateId", templateActionNextId);
        query.setParameter("fromDate", fromDate);
        query.setParameter("ready", STATUS_READY);
        @SuppressWarnings("unchecked")
        List<ActionNext> instances = query.list();
        int cancelled = 0;
        for (ActionNext instance : instances) {
            boolean isToday = isSameDay(instance.getNextActionDate(), fromDate);
            if (shouldPreserveBilledToday(isToday,
                    isToday && hasBillEntries(session, instance.getActionNextId()))) {
                continue;
            }
            instance.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
            instance.setNextChangeDate(new Date());
            session.update(instance);
            cancelled++;
        }
        return cancelled;
    }

    /**
     * For a template on a working-day rule, an open instance never belongs on a day off: the rule
     * always picks a working day. Such an instance (its day was marked off after it was generated,
     * or it was carried there) moves to the rule's free date in the same week or month; when that
     * period has no free rule date (a week off, or the date already has an instance) it is
     * cancelled. Looks at every future open instance, not only the advance window, because a
     * carried instance can sit beyond it.
     */
    @SuppressWarnings("unchecked")
    void moveOffNonWorkingDays(Session session, ActionNext template, TemplateType type, String pattern,
            LocalDate today, TemplateWorkdayCalendar workdayCalendar, TemplateSyncCounts counts) {
        LocalDate searchEnd = today.plusDays(CARRY_SEARCH_DAYS);
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null and an.nextActionDate >= :today "
                        + "and an.nextActionDate <= :searchEnd "
                        + "and an.nextActionStatusString = :ready "
                        + "order by an.nextActionDate, an.actionNextId");
        query.setParameter("workspaceId", workspaceId(template));
        query.setParameter("contactId", contactId(template));
        query.setParameter("templateId", template.getActionNextId());
        query.setParameter("today", toUtcDate(today));
        query.setParameter("searchEnd", toUtcDate(searchEnd));
        query.setParameter("ready", STATUS_READY);
        List<ActionNext> instances = query.list();
        Set<LocalDate> occupied = loadExistingInstanceDates(session, template.getActionNextId(),
                workspaceId(template), contactId(template), today, searchEnd);
        for (ActionNext instance : instances) {
            LocalDate date = toLocalDate(instance.getNextActionDate());
            if (workdayCalendar.isEligible(true, date)) {
                continue;
            }
            Set<LocalDate> periodDates = new HashSet<LocalDate>(patternEvaluator.matchingDates(type, pattern,
                    periodStart(type, date), periodEnd(type, date), d -> workdayCalendar.isEligible(true, d)));
            LocalDate target = findMoveTarget(type, date, today, periodDates, occupied);
            if (target != null) {
                LOGGER.fine("[TemplateGeneration] Move template=" + template.getActionNextId()
                        + " instance=" + instance.getActionNextId() + " from=" + date + " to=" + target);
                instance.setNextActionDate(toUtcDate(target));
                occupied.add(target);
                counts.moved++;
            } else {
                boolean isToday = date.equals(today);
                if (shouldPreserveBilledToday(isToday,
                        isToday && hasBillEntries(session, instance.getActionNextId()))) {
                    continue;
                }
                LOGGER.fine("[TemplateGeneration] Cancel template=" + template.getActionNextId()
                        + " instance=" + instance.getActionNextId() + " on day off " + date);
                instance.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
                counts.cancelled++;
            }
            instance.setNextChangeDate(new Date());
            session.update(instance);
        }
    }

    static LocalDate periodStart(TemplateType type, LocalDate date) {
        return type == TemplateType.MONTHLY ? date.withDayOfMonth(1)
                : date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
    }

    static LocalDate periodEnd(TemplateType type, LocalDate date) {
        return type == TemplateType.MONTHLY ? date.withDayOfMonth(date.lengthOfMonth())
                : periodStart(type, date).plusDays(6);
    }

    /** The free scheduled date nearest {@code date} in the same week (weekly) or month (monthly). */
    static LocalDate findMoveTarget(TemplateType type, LocalDate date, LocalDate today,
            Set<LocalDate> scheduledDates, Set<LocalDate> occupied) {
        LocalDate best = null;
        for (LocalDate candidate : scheduledDates) {
            if (candidate.isBefore(today) || occupied.contains(candidate)
                    || !samePeriod(type, date, candidate)) {
                continue;
            }
            if (best == null || Math.abs(candidate.toEpochDay() - date.toEpochDay())
                    < Math.abs(best.toEpochDay() - date.toEpochDay())) {
                best = candidate;
            }
        }
        return best;
    }

    private static boolean samePeriod(TemplateType type, LocalDate a, LocalDate b) {
        if (type == TemplateType.WEEKLY) {
            return a.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                    .equals(b.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)));
        }
        if (type == TemplateType.MONTHLY) {
            return a.getYear() == b.getYear() && a.getMonthValue() == b.getMonthValue();
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private int cancelIneligibleReadyInstances(Session session, int templateActionNextId,
            int workspaceId, int contactId, LocalDate today, LocalDate windowEnd,
            Set<LocalDate> eligibleDates) {
        Date todayDate = toUtcDate(today);
        Date windowEndDate = toUtcDate(windowEnd);
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null and an.nextActionDate >= :today "
                        + "and an.nextActionDate <= :windowEnd "
                        + "and an.nextActionStatusString = :ready");
        query.setParameter("workspaceId", workspaceId);
        query.setParameter("contactId", contactId);
        query.setParameter("templateId", templateActionNextId);
        query.setParameter("today", todayDate);
        query.setParameter("windowEnd", windowEndDate);
        query.setParameter("ready", STATUS_READY);
        List<ActionNext> instances = query.list();
        int cancelled = 0;
        for (ActionNext instance : instances) {
            if (instance.getNextActionDate() == null) {
                continue;
            }
            LocalDate instanceDate = toLocalDate(instance.getNextActionDate());
            if (!eligibleDates.contains(instanceDate)) {
                boolean isToday = instanceDate.equals(today);
                if (shouldPreserveBilledToday(isToday,
                        isToday && hasBillEntries(session, instance.getActionNextId()))) {
                    continue;
                }
                instance.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
                instance.setNextChangeDate(new Date());
                session.update(instance);
                cancelled++;
            }
        }
        return cancelled;
    }

    void copyTemplateFieldsToInstance(ActionNext template, ActionNext instance,
            boolean rescheduleLocked) {
        instance.setNextActionType(template.getNextActionType());
        instance.setNextDescription(n(template.getNextDescription()));
        instance.setNextTimeEstimate(
                template.getNextTimeEstimate() == null ? 0 : template.getNextTimeEstimate());
        instance.setGamePoints(template.getGamePoints());
        instance.setTimeSlot(template.getTimeSlot());
        instance.setLinkUrl(n(template.getLinkUrl()));
        instance.setProcessStage(template.getProcessStage());
        instance.setRescheduleLocked(rescheduleLocked);
        instance.setNextChangeDate(new Date());
        copyAgentFields(template, instance);
    }

    // =========================================================================
    // Interval templates (every n days from the last closed occurrence)
    // =========================================================================

    /**
     * After an occurrence of an Interval template is completed or cancelled, schedules the next
     * one right away (n days, or n working days for work, after the close date). Does nothing
     * for other templates, a deleted template, or one with auto-generate off. Callers must wrap
     * this in a Hibernate transaction.
     */
    public TemplateSyncCounts scheduleNextInterval(Session session, ActionNext template, LocalDate today,
            ZoneId zone) {
        TemplateSyncCounts counts = new TemplateSyncCounts();
        if (template == null || template.getTemplateType() != TemplateType.INTERVAL
                || STATUS_CANCELLED.equals(template.getNextActionStatusString())) {
            return counts;
        }
        ActionNextTemplateConfig config = (ActionNextTemplateConfig) session.get(
                ActionNextTemplateConfig.class, template.getActionNextId());
        if (config == null || !config.isAutoGenerate()) {
            return counts;
        }
        TemplateWorkdayCalendar workdayCalendar = loadWorkdayCalendar(session, contactId(template),
                today.minusDays(CARRY_SEARCH_DAYS), today.plusDays(2 * CARRY_SEARCH_DAYS));
        generateInterval(session, template, config, today, workdayCalendar, zone, false, counts);
        return counts;
    }

    /**
     * An Interval template keeps exactly one open occurrence. With none open, the next goes on
     * {@link #nextIntervalDate}. With more than one (an undone completion, or a switch from
     * another type) the earliest is kept and the others are cancelled. When the interval was
     * just changed, the open occurrence moves to its recomputed date; otherwise it stays where it
     * is (a hand move is kept; overdue ones are carried to today by missed-action behavior).
     */
    @SuppressWarnings("unchecked")
    int generateInterval(Session session, ActionNext template, ActionNextTemplateConfig config,
            LocalDate today, TemplateWorkdayCalendar workdayCalendar, ZoneId zone,
            boolean intervalChanged, TemplateSyncCounts counts) {
        Integer days = config.getScheduleIntervalDays();
        if (days == null || days.intValue() < 1) {
            LOGGER.fine("[TemplateGeneration] Skip template=" + template.getActionNextId() + " reason=no_interval");
            return 0;
        }
        boolean billable = template.isBillable();
        Query query = session.createQuery(
                "from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate is not null "
                        + "and an.nextActionStatusString = :ready "
                        + "order by an.nextActionDate, an.actionNextId");
        query.setParameter("workspaceId", workspaceId(template));
        query.setParameter("contactId", contactId(template));
        query.setParameter("templateId", template.getActionNextId());
        query.setParameter("ready", STATUS_READY);
        List<ActionNext> open = query.list();

        LocalDate anchor = loadIntervalAnchor(session, template, zone);
        LocalDate target = nextIntervalDate(anchor, days.intValue(), billable,
                d -> workdayCalendar.isEligible(billable, d), today);

        if (open.isEmpty()) {
            session.save(createInstance(template, target, false));
            counts.created++;
            LOGGER.fine("[TemplateGeneration] Interval template=" + template.getActionNextId()
                    + " anchor=" + anchor + " every=" + days + " next=" + target);
            config.setLastGeneratedDate(toUtcDate(target));
            session.update(config);
            return 1;
        }

        ActionNext keep = open.get(0);
        for (int i = 1; i < open.size(); i++) {
            ActionNext extra = open.get(i);
            boolean isToday = toLocalDate(extra.getNextActionDate()).equals(today);
            if (shouldPreserveBilledToday(isToday, isToday && hasBillEntries(session, extra.getActionNextId()))) {
                continue;
            }
            extra.setNextActionStatus(ProjectNextActionStatus.CANCELLED);
            extra.setNextChangeDate(new Date());
            session.update(extra);
            counts.cancelled++;
        }
        if (intervalChanged) {
            LocalDate current = toLocalDate(keep.getNextActionDate());
            boolean isToday = current.equals(today);
            if (!current.equals(target)
                    && !shouldPreserveBilledToday(isToday, isToday && hasBillEntries(session, keep.getActionNextId()))) {
                keep.setNextActionDate(toUtcDate(target));
                keep.setRescheduleLocked(false);
                keep.setNextChangeDate(new Date());
                session.update(keep);
                counts.moved++;
            }
        }
        return 0;
    }

    /**
     * The day the template's last occurrence was completed or cancelled (its change date, in the
     * person's time zone), or null when none has been closed yet.
     */
    private LocalDate loadIntervalAnchor(Session session, ActionNext template, ZoneId zone) {
        Query query = session.createQuery(
                "select max(an.nextChangeDate) from ActionNext an where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and (an.nextActionStatusString = :completed or an.nextActionStatusString = :cancelled)");
        query.setParameter("workspaceId", workspaceId(template));
        query.setParameter("contactId", contactId(template));
        query.setParameter("templateId", template.getActionNextId());
        query.setParameter("completed", ProjectNextActionStatus.COMPLETED.getId());
        query.setParameter("cancelled", STATUS_CANCELLED);
        Date closed = (Date) query.uniqueResult();
        return closed == null ? null : Instant.ofEpochMilli(closed.getTime()).atZone(zone).toLocalDate();
    }

    /**
     * When an Interval template's next occurrence is due: n days after {@code anchor} (personal),
     * or the nth working day after it (work). With no anchor (nothing closed yet) it starts
     * today. Never before today, and for work always on a working day.
     */
    static LocalDate nextIntervalDate(LocalDate anchor, int days, boolean billable,
            Predicate<LocalDate> working, LocalDate today) {
        LocalDate date;
        if (anchor == null) {
            date = today;
        } else if (!billable) {
            date = anchor.plusDays(days);
        } else {
            date = anchor;
            int counted = 0;
            for (int guard = 0; counted < days && guard < 4 * CARRY_SEARCH_DAYS; guard++) {
                date = date.plusDays(1);
                if (working.test(date)) {
                    counted++;
                }
            }
        }
        if (date.isBefore(today)) {
            date = today;
        }
        if (billable) {
            for (int guard = 0; !working.test(date) && guard < CARRY_SEARCH_DAYS; guard++) {
                date = date.plusDays(1);
            }
        }
        return date;
    }

    private static ZoneId resolveZone(Session session, int contactId) {
        return TemplateSchedulerListener.resolveUserTimezone(session,
                TemplateSchedulerListener.resolveUsername(session, contactId)).toZoneId();
    }

    // =========================================================================
    // Small private helpers
    // =========================================================================

    private boolean hasBillEntries(Session session, int actionNextId) {
        Long count = (Long) session.createQuery(
                "select count(*) from BillEntry where action.actionNextId = :id")
                .setParameter("id", actionNextId)
                .uniqueResult();
        return count != null && count > 0;
    }

    private boolean dateHasActiveInstance(Session session, int templateActionNextId,
            int workspaceId, int contactId, Date actionDate) {
        Long count = (Long) session.createQuery(
                "select count(*) from ActionNext an "
                        + "where an.workspaceId = :workspaceId "
                        + "and (an.contactId = :contactId or an.nextContactId = :contactId) "
                        + "and an.templateActionNextId = :templateId "
                        + "and an.nextActionDate = :today "
                        + "and an.nextActionStatusString <> :cancelled")
                .setParameter("workspaceId", workspaceId)
                .setParameter("contactId", contactId)
                .setParameter("templateId", templateActionNextId)
                .setParameter("today", actionDate)
                .setParameter("cancelled", STATUS_CANCELLED)
                .uniqueResult();
        return count != null && count > 0;
    }

    private LocalDate findNextEligibleDate(TemplateWorkdayCalendar workdayCalendar,
            boolean billable, LocalDate from, LocalDate to) {
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (workdayCalendar.isEligible(billable, date)) {
                return date;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private TemplateWorkdayCalendar loadWorkdayCalendar(Session session, int contactId,
            LocalDate from, LocalDate to) {
        Query userQuery = session.createQuery(
                "select wu.webUserId from WebUser wu where wu.contactId = :contactId");
        userQuery.setParameter("contactId", contactId);
        userQuery.setMaxResults(1);
        Integer webUserId = (Integer) userQuery.uniqueResult();
        if (webUserId == null) {
            return new TemplateWorkdayCalendar(Collections.<BillExpected>emptyList());
        }

        Query availabilityQuery = session.createQuery(
                "from BillExpected be where be.id.webUserId = :webUserId "
                        + "and be.id.billDate >= :fromDate and be.id.billDate <= :toDate");
        availabilityQuery.setParameter("webUserId", webUserId);
        availabilityQuery.setParameter("fromDate", toUtcDate(from));
        availabilityQuery.setParameter("toDate", toUtcDate(to));
        return new TemplateWorkdayCalendar((List<BillExpected>) availabilityQuery.list());
    }

    private String resolvePattern(TemplateType type, ActionNextTemplateConfig config) {
        switch (type) {
            case WEEKLY:
                return config.getScheduleDaysOfWeek();
            case MONTHLY:
                return config.getScheduleDaysOfMonth();
            case QUARTERLY:
                return config.getScheduleDaysOfQuarter();
            case YEARLY:
                return config.getScheduleDaysOfYear();
            default:
                return null; // DAILY — pattern field is not used
        }
    }

    private boolean isRescheduleLocked(ActionNextTemplateConfig config) {
        return config != null && "AUTO_CANCEL".equals(config.getMissedActionBehavior());
    }

    private boolean isSameDay(Date a, Date b) {
        if (a == null || b == null) {
            return false;
        }
        return toLocalDate(a).equals(toLocalDate(b));
    }

    static boolean shouldPreserveBilledToday(boolean isToday, boolean hasBillEntries) {
        return isToday && hasBillEntries;
    }

    private int workspaceId(ActionNext template) {
        return template.getWorkspaceId() == null ? 0 : template.getWorkspaceId();
    }

    private int contactId(ActionNext template) {
        Integer value = template.getContactId();
        return value == null ? 0 : value.intValue();
    }

    static LocalDate toLocalDate(Date date) {
        if (date instanceof java.sql.Date) {
            // java.sql.Date.toLocalDate() is timezone-free — use it directly.
            return ((java.sql.Date) date).toLocalDate();
        }
        // Fall back: interpret the instant in the JVM's local timezone, which is
        // how JDBC will have set the time when reading a DATE column.
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    static Date toUtcDate(LocalDate localDate) {
        // java.sql.Date has no time/timezone component, so JDBC writes the date
        // value directly to a DATE column without any timezone shift.
        return java.sql.Date.valueOf(localDate);
    }

    private static String n(String s) {
        return s == null ? "" : s;
    }
}
