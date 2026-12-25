package com.seekstars.muselauncher;

import static org.junit.Assert.*;
import org.junit.Test;

public class AccountProfileSyncHelperTest {
    @Test public void genericNamesAndStatusTextNeverReplaceCustomNames() {
        assertEquals("", AccountProfileSyncHelper.sanitizeOnlineProfileName("Muse · Idle"));
        assertEquals("", AccountProfileSyncHelper.sanitizeOnlineProfileName("空闲中"));
        assertEquals("小蓝", AccountProfileSyncHelper.sanitizeOnlineProfileName("小蓝 · 正在预热"));
        assertEquals("Kavi", AccountProfileSyncHelper.sanitizeOnlineProfileName("Kavi • Working"));
    }

    @Test public void onlyInlineImageDataIsAccepted() {
        assertNull(AccountProfileSyncHelper.parseProfileSyncJson("bad"));
        assertFalse(AccountProfileSyncHelper.parseProfileSyncJson(
                "{'name':'Muse','avatarDataUrl':'https://example.org/photo.png'}").hasAnyData());
        assertEquals("data:image/png;base64,AA==", AccountProfileSyncHelper.parseProfileSyncJson(
                "{'avatarDataUrl':'data:image/png;base64,AA=='}").avatarDataUrl);
    }
}
