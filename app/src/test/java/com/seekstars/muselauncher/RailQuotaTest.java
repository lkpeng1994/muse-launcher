package com.seekstars.muselauncher;

import static org.junit.Assert.*;
import org.junit.Test;

public class RailQuotaTest {
    @Test public void usesRemainingNotUsedAndRejectsStaleOrUnknownData() {
        assertEquals(100, remaining(0, ""));
        assertEquals(75, remaining(25, ""));
        assertEquals(1, remaining(99, "LOW"));
        assertEquals(0, remaining(100, ""));
        assertEquals(0, remaining(-1, "EXHAUSTED"));
        assertEquals(0, remaining(99, "LIMIT_REACHED"));
        assertEquals(-1, remaining(-1, "NEAR_LIMIT"));
        assertEquals(100, remaining(-1, "UNLIMITED"));
        assertEquals(-1, remaining(101, ""));
        assertEquals(-1, MergedPoolBridgeHelper.remainingWeeklyQuota(100, "EXHAUSTED", 100, 100));
    }

    private int remaining(int used, String status) {
        return MergedPoolBridgeHelper.remainingWeeklyQuota(used, status, 200, 100);
    }

    @Test public void settingsFallbackIsDisplayOnlyAndCannotAuthorizeHandoff() {
        MergedPoolBridgeHelper.ParsedPoolEvent event = MergedPoolBridgeHelper.parsePoolEvent(
                "{'__musePool':true,'type':'QUOTA_STATUS','displayOnly':true,'weeklyPercentUsed':32}");
        assertNotNull(event);
        assertTrue(event.displayOnly);
        assertEquals(68, remaining(event.weeklyPercentUsed, event.weeklyQuotaStatus));
    }

    @Test public void standaloneProbeDoesNotInstallPoolBehavior() {
        String script = MergedPoolBridgeHelper.buildRailQuotaProbeScript("123");
        assertTrue(script.contains("RAIL_WEEKLY_QUOTA"));
        assertTrue(script.contains("document.hidden"));
        assertFalse(script.contains("setInterval("));
        assertFalse(script.contains("PRE_SEND_GUARD"));
        assertFalse(script.contains("MutationObserver"));
        assertFalse(script.contains("window.fetch="));
    }
}
