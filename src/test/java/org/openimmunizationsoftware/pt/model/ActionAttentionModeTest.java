package org.openimmunizationsoftware.pt.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class ActionAttentionModeTest {

    @Test
    public void parseAcceptsBothModesAndBlankIsFocus() {
        assertEquals("FOCUS", ActionAttentionMode.parse(null));
        assertEquals("FOCUS", ActionAttentionMode.parse(" "));
        assertEquals("CONCURRENT", ActionAttentionMode.parse(" concurrent "));
        try {
            ActionAttentionMode.parse("LISTEN");
            fail("LISTEN isn't a mode yet");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("FOCUS or CONCURRENT"));
        }
    }

    @Test
    public void followUpInheritsConcurrentUnlessSetOnPurpose() {
        ActionNext source = new ActionNext();
        source.setAttentionMode(ActionAttentionMode.CONCURRENT);
        ActionNext next = new ActionNext();
        ActionAttentionMode.inherit(next, source);
        assertTrue(next.isConcurrent());

        ActionNext chosen = new ActionNext();
        chosen.setAttentionMode(ActionAttentionMode.FOCUS);
        ActionAttentionMode.inherit(chosen, source);
        assertFalse(chosen.isConcurrent());

        ActionNext fromFocus = new ActionNext();
        ActionAttentionMode.inherit(fromFocus, new ActionNext());
        assertNull(fromFocus.getAttentionMode());
        assertEquals("FOCUS", ActionAttentionMode.of(fromFocus));
    }
}
