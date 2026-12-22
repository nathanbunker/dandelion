package org.dandeliondaily.lanes.service;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.openimmunizationsoftware.pt.model.ActionNext;

public class LaneServiceTest {

    private static ActionNext action(int projectId, boolean billable, Integer templateId) {
        ActionNext action = new ActionNext();
        action.setProjectId(projectId);
        action.setBillable(billable);
        action.setTemplateActionNextId(templateId);
        return action;
    }

    private static Map<Integer, Integer> picks() {
        Map<Integer, Integer> slotByProject = new HashMap<Integer, Integer>();
        slotByProject.put(Integer.valueOf(100), Integer.valueOf(2));
        slotByProject.put(Integer.valueOf(200), Integer.valueOf(3));
        return slotByProject;
    }

    @Test
    public void workTemplateActionsGoToWorkHygieneEvenInAPickedProject() {
        assertEquals(LaneService.LANE_HYGIENE, LaneService.laneOf(action(100, true, Integer.valueOf(9)), picks()));
        assertEquals(LaneService.LANE_HYGIENE, LaneService.laneOf(action(555, true, Integer.valueOf(9)), picks()));
    }

    @Test
    public void workInAPickedProjectGoesToItsLane() {
        assertEquals(2, LaneService.laneOf(action(100, true, null), picks()));
        assertEquals(3, LaneService.laneOf(action(200, true, null), picks()));
    }

    @Test
    public void unpickedWorkAndAllPersonalGoToOther() {
        assertEquals(LaneService.LANE_OTHER, LaneService.laneOf(action(555, true, null), picks()));
        assertEquals(LaneService.LANE_OTHER, LaneService.laneOf(action(100, false, null), picks()));
        // A personal template action (prayers, YNAB) is personal, not Work hygiene.
        assertEquals(LaneService.LANE_OTHER, LaneService.laneOf(action(555, false, Integer.valueOf(9)), picks()));
    }

    private static Map<String, Object> tile(int id, int projectId, String agentState, boolean personal,
            String partOfDay) {
        Map<String, Object> tile = new LinkedHashMap<String, Object>();
        tile.put("actionNextId", Integer.valueOf(id));
        tile.put("projectId", Integer.valueOf(projectId));
        tile.put("order", Integer.valueOf(id));
        tile.put("personal", Boolean.valueOf(personal));
        if (partOfDay != null) {
            tile.put("partOfDay", partOfDay);
        }
        if (agentState != null) {
            Map<String, Object> agent = new LinkedHashMap<String, Object>();
            agent.put("state", agentState);
            tile.put("agent", agent);
        }
        return tile;
    }

    private static String ids(List<Map<String, Object>> tiles) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> tile : tiles) {
            sb.append(sb.length() == 0 ? "" : ",").append(tile.get("actionNextId"));
        }
        return sb.toString();
    }

    @Test
    public void otherPutsAgentsFirstThenWorkByProjectThenMorningThenAfternoon() {
        List<Map<String, Object>> tiles = new ArrayList<Map<String, Object>>();
        tiles.add(tile(1, 10, null, true, "afternoon"));
        tiles.add(tile(2, 20, null, false, null));
        tiles.add(tile(3, 10, null, true, "morning"));
        tiles.add(tile(4, 30, null, false, null));
        tiles.add(tile(5, 20, "working", false, null));
        tiles.add(tile(6, 20, null, false, null));
        tiles.add(tile(7, 30, "needs", false, null));
        tiles.add(tile(8, 30, "closed", false, null));
        LaneService.sortTiles(tiles, true);
        assertEquals("7,5,2,6,4,3,1,8", ids(tiles));
    }

    @Test
    public void aProjectLaneKeepsTheDaysOrderAfterAgents() {
        List<Map<String, Object>> tiles = new ArrayList<Map<String, Object>>();
        tiles.add(tile(1, 10, null, false, null));
        tiles.add(tile(2, 10, "ready", false, null));
        tiles.add(tile(3, 10, "working", false, null));
        tiles.add(tile(4, 10, null, false, null));
        LaneService.sortTiles(tiles, false);
        assertEquals("3,1,2,4", ids(tiles));
    }
}
