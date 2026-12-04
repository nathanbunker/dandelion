package org.openimmunizationsoftware.pt.manager;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

public class TimeAdder {

    private int completedAct = 0;
    private int committedEst = 0;
    private int committedAct = 0;
    private int willEst = 0;
    private int willAct = 0;
    private int willMeetEst = 0;
    private int willMeetAct = 0;
    private int mightEst = 0;
    private int mightAct = 0;
    private int otherEst = 0;
    private int otherAct = 0;

    public int getCommittedAct() {
        return committedAct;
    }

    public int getCompletedAct() {
        return completedAct;
    }

    public int getCommittedEst() {
        return committedEst;
    }

    public int getWillAct() {
        return willAct;
    }

    public int getWillEst() {
        return willEst;
    }

    public int getWillMeetAct() {
        return willMeetAct;
    }

    public int getWillMeetEst() {
        return willMeetEst;
    }

    public int getMightAct() {
        return mightAct;
    }

    public int getMightEst() {
        return mightEst;
    }

    public int getOtherAct() {
        return otherAct;
    }

    public int getOtherEst() {
        return otherEst;
    }

    /** Which load group an action's estimate falls in (Plan Ahead, the day gauge, MCP dayLoad). */
    public enum LoadKind { COMMITTED, WILL, MEETING, MIGHT, OTHER }

    /**
     * The load group for an action by its verb. COMMITTED, WILL and MEETING count toward the day's
     * planned minutes; MIGHT and OTHER don't. Callers skip non-billable (personal) actions.
     */
    public static LoadKind loadKind(ActionNext pa) {
        String type = pa.getNextActionType();
        if (ProjectNextActionType.COMMITTED_TO.equals(type) || ProjectNextActionType.OVERDUE_TO.equals(type)) {
            return LoadKind.COMMITTED;
        }
        if (ProjectNextActionType.WILL.equals(type) || ProjectNextActionType.WILL_CONTACT.equals(type)
                || ProjectNextActionType.WILL_DOCUMENT.equals(type)
                || ProjectNextActionType.WILL_FOLLOW_UP.equals(type)
                || ProjectNextActionType.WILL_REVIEW.equals(type)) {
            return LoadKind.WILL;
        }
        if (ProjectNextActionType.WILL_MEET.equals(type)) {
            return LoadKind.MEETING;
        }
        if (ProjectNextActionType.MIGHT.equals(type)) {
            return LoadKind.MIGHT;
        }
        return LoadKind.OTHER;
    }

    public static int calculateRemainingEstimate(Integer nextTimeEstimate, Integer nextTimeActual) {
        if (nextTimeEstimate == null) {
            return 0;
        }
        int estimate = nextTimeEstimate;
        int actual = nextTimeActual == null ? 0 : nextTimeActual;
        return Math.max(estimate - actual, 0);
    }

    public TimeAdder(List<ActionNext> projectActionList, AppReq appReq) {
        this(projectActionList, appReq, null);
    }

    public TimeAdder(List<ActionNext> projectActionList, AppReq appReq, Date evaluationDate) {
        boolean isToday = true;
        if (evaluationDate == null) {
            evaluationDate = new Date();
        } else {
            isToday = false;
        }

        WebUser webUser = appReq.getWebUser();
        Calendar cIndicated = webUser.getCalendar();
        cIndicated.setTime(evaluationDate);
        completedAct = 0;
        if (isToday) {
            TimeTracker timeTracker = appReq.getTimeTracker();
            if (timeTracker != null) {
                completedAct = timeTracker.getTotalMinsBillable();
            }
        }
        committedEst = 0;
        willEst = 0;
        willMeetEst = 0;
        mightEst = 0;
        otherEst = 0;
        for (ActionNext pa : projectActionList) {
            if (isToday && !webUser.sameDay(cIndicated, pa.getNextActionDate())) {
                continue;
            }
            if (!pa.isBillable()) {
                continue;
            }
            if (pa.getNextTimeEstimate() != null) {
                int nextTimeEstimate = calculateRemainingEstimate(pa.getNextTimeEstimate(), pa.getNextTimeActual());
                switch (loadKind(pa)) {
                    case COMMITTED:
                        committedEst += nextTimeEstimate;
                        break;
                    case WILL:
                        willEst += nextTimeEstimate;
                        break;
                    case MEETING:
                        willMeetEst += nextTimeEstimate;
                        break;
                    case MIGHT:
                        mightEst += nextTimeEstimate;
                        break;
                    default:
                        otherEst += nextTimeEstimate;
                }
            }
        }
        committedAct = completedAct + committedEst;
        willMeetAct = committedAct + willMeetEst;
        willAct = willMeetAct + willEst;
        mightAct = willAct + mightEst;
        otherAct = mightAct + otherEst;
    }

}
