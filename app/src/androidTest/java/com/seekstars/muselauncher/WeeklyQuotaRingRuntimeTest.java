package com.seekstars.muselauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.widget.FrameLayout;
import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class WeeklyQuotaRingRuntimeTest {
    @Test public void poolRailShowsOnlyActiveMemberRingAndAnnouncesExpiry() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context c = AndroidTestSupport.targetContext();
            WeeklyQuotaCache cache = new WeeklyQuotaCache(new SharedPreferencesStore(c, "rail_pool_test"));
            Account account = new Account(42, "M2");
            account.logged = true;
            MergedPoolStore.MergedAccountPool pool = new MergedPoolStore.MergedAccountPool();
            pool.name = "Pool";
            pool.activeAccountId = account.id;
            MergedPoolStore.PoolMemberStats stats = new MergedPoolStore.PoolMemberStats();
            stats.quotaCheckedAtMs = 1_800_000_000_000L;
            stats.weeklyPercentUsed = 15;
            stats.weeklyResetAtMs = stats.quotaCheckedAtMs + 60_000;
            pool.memberStats.put("42", stats);
            FrameLayout row = new FrameLayout(c);
            RailAccountQuota quota = new RailAccountQuota(c, row, account, pool,
                    new FrameLayout.LayoutParams(48, 48));
            assertEquals(stats.weeklyResetAtMs, quota.refresh(cache, stats.quotaCheckedAtMs).expiresAt);
            assertEquals(1, row.getChildCount());
            assertTrue(row.getChildAt(0) instanceof WeeklyQuotaRing);
            assertEquals(c.getString(R.string.rail_quota_remaining, "Pool · M2", 85), row.getContentDescription());
            quota.refresh(cache, stats.weeklyResetAtMs);
            assertFalse(ShortcutLifecycleTest.hasText(row, "85"));
            assertEquals(c.getString(R.string.rail_quota_unknown, "Pool · M2"), row.getContentDescription());
            return null;
        });
    }

    @Test public void fullHalfAndQuarterUseProportionalBluePerimeters() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context context = AndroidTestSupport.targetContext();
            WeeklyQuotaRing view = new WeeklyQuotaRing(context);
            int blue = ContextCompat.getColor(context, R.color.blue);
            int size = Math.round(context.getResources().getDisplayMetrics().density * 44);
            AndroidTestSupport.layout(view, size, size);
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            int full = count(view, b, blue, 100);
            assertTrue(full > 0);
            assertEquals(0.5, count(view, b, blue, 50) / (double) full, 0.04);
            assertEquals(0.25, count(view, b, blue, 25) / (double) full, 0.04);
            assertEquals(0, count(view, b, blue, 0));
            int track = ContextCompat.getColor(context, R.color.dot_off);
            int zeroTrack = count(view, b, track, 0);
            int unknownTrack = count(view, b, track, -1);
            assertTrue(unknownTrack > 0 && unknownTrack < zeroTrack);
            b.recycle();
            return null;
        });
    }

    private int count(WeeklyQuotaRing ring, Bitmap b, int color, int remaining) {
        ring.setRemaining(remaining);
        b.eraseColor(Color.TRANSPARENT);
        ring.draw(new Canvas(b));
        int hits = 0;
        for (int y = 0; y < b.getHeight(); y++)
            for (int x = 0; x < b.getWidth(); x++)
                if (b.getPixel(x, y) == color) hits++;
        return hits;
    }
}
