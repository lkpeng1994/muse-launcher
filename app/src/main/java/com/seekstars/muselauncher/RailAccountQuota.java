package com.seekstars.muselauncher;

import android.content.Context;
import android.widget.FrameLayout;

/** The collapsed rail shows the quota of the account represented by each tile. */
final class RailAccountQuota {
    final Account account;
    private final MergedPoolStore.PoolMemberStats member;
    private final FrameLayout row;
    private final WeeklyQuotaRing ring;
    private final String name;
    private int displayed = Integer.MIN_VALUE;

    RailAccountQuota(Context context, FrameLayout row, Account account, MergedPoolStore.MergedAccountPool pool,
                     FrameLayout.LayoutParams ringLayout) {
        this.row = row;
        this.account = account;
        member = pool == null ? null : pool.memberStats.get(String.valueOf(account.id));
        name = pool == null ? account.name : pool.name + " · " + account.name;
        ring = new WeeklyQuotaRing(context);
        row.addView(ring, 0, ringLayout);
    }

    WeeklyQuotaCache.Snapshot refresh(WeeklyQuotaCache cache, long now) {
        WeeklyQuotaCache.Snapshot value = cache.read(account, member, now);
        int remaining = value.remaining;
        if (displayed == remaining) return value;
        displayed = remaining;
        ring.setRemaining(remaining);
        row.setContentDescription(remaining < 0
                ? row.getContext().getString(R.string.rail_quota_unknown, name)
                : row.getContext().getString(R.string.rail_quota_remaining, name, remaining));
        return value;
    }
}
