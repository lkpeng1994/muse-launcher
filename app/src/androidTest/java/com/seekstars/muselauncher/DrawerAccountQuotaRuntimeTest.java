package com.seekstars.muselauncher;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DrawerAccountQuotaRuntimeTest {
    @Test public void chatBadgeShowsOnlyDigitsAndHidesInvalidQuota() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context themed = new android.view.ContextThemeWrapper(AndroidTestSupport.targetContext(),
                    R.style.Theme_MuseLauncher);
            View root = android.view.LayoutInflater.from(themed).inflate(R.layout.activity_main, null);
            ChatQuotaBadge badge = root.findViewById(R.id.chatQuotaBadge);
            badge.setPage("https://muse.ai/thread/123");
            assertEquals(View.GONE, badge.getVisibility());
            for (int remaining : new int[]{68, 0, 100}) {
                badge.setRemaining(remaining);
                assertEquals(View.VISIBLE, badge.getVisibility());
                assertEquals(Integer.toString(remaining), badge.getText().toString());
            }
            assertFalse(badge.isClickable());
            badge.setPage("https://example.org/");
            assertEquals(View.GONE, badge.getVisibility());
            badge.setPage("https://muse.ai/");
            assertEquals(View.VISIBLE, badge.getVisibility());
            badge.setRemaining(-1);
            assertEquals(View.GONE, badge.getVisibility());
            assertEquals("", badge.getText().toString());
            return null;
        });
    }

    @Test public void countdownUsesTheLargestTwoUnitsAndHidesAtReset() {
        Context base = AndroidTestSupport.targetContext();
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.SIMPLIFIED_CHINESE);
        Context zh = base.createConfigurationContext(config);
        assertEquals("2天3小时后重置", DrawerAccountQuota.formatReset(zh, 51 * 3_600_000L));
        assertEquals("1天后重置", DrawerAccountQuota.formatReset(zh, 86_400_000L));
        assertEquals("1小时5分钟后重置", DrawerAccountQuota.formatReset(zh, 65 * 60_000L));
        assertEquals("1小时后重置", DrawerAccountQuota.formatReset(zh, 3_600_000L));
        assertEquals("5分钟后重置", DrawerAccountQuota.formatReset(zh, 300_000));
        assertEquals("1分钟内重置", DrawerAccountQuota.formatReset(zh, 59_999));
        assertEquals("", DrawerAccountQuota.formatReset(zh, 0));
        assertEquals("", DrawerAccountQuota.formatReset(zh, -1));
    }

    @Test public void ordinaryAndGroupRowsKeepRingAndWrapLongName() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context c = AndroidTestSupport.targetContext();
            WeeklyQuotaCache cache = new WeeklyQuotaCache(new SharedPreferencesStore(c, "quota_row_test"));
            long now = 1_800_000_000_000L;
            long reset = now + 51 * 3_600_000L;
            for (boolean compact : new boolean[]{false, true}) {
                Account a = new Account(compact ? 2 : 1, "Long account name that needs all available space");
                a.logged = true;
                cache.record(a.id, compact ? 0 : 93, reset, now);
                TextView name = new TextView(c);
                name.setText(a.name);
                name.setMaxLines(1);
                DrawerAccountQuota title = new DrawerAccountQuota(c, a, null, name, 0xff888888, compact);
                assertTrue(title.refresh(cache, now) > 0);
                int width = Math.round(140 * c.getResources().getDisplayMetrics().density);
                title.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                assertEquals(LinearLayout.VERTICAL, title.getOrientation());
                assertTrue(title.avatar.getChildAt(0) instanceof WeeklyQuotaRing);
                assertEquals(c.getString(R.string.rail_quota_remaining, a.name, compact ? 0 : 93),
                        title.avatar.getContentDescription());
                assertEquals(View.VISIBLE, title.getChildAt(1).getVisibility());
                title.refresh(cache, reset);
                assertEquals(View.GONE, title.getChildAt(1).getVisibility());
                assertEquals(c.getString(R.string.rail_quota_unknown, a.name), title.avatar.getContentDescription());
            }
            return null;
        });
    }
}
