package com.seekstars.muselauncher;

import java.util.HashMap;
import java.util.Map;

/** Display-only snapshots, keyed by WebView profile. Never used to select an account or authorize spending. */
final class WeeklyQuotaCache {
    static final class Snapshot {
        static final Snapshot UNKNOWN = new Snapshot(-1, 0, 0);
        final int remaining;
        final long resetAt;
        final long expiresAt;

        Snapshot(int remaining, long resetAt, long expiresAt) {
            this.remaining = remaining;
            this.resetAt = resetAt;
            this.expiresAt = expiresAt;
        }
    }

    private final KeyValueStore prefs;

    WeeklyQuotaCache(KeyValueStore prefs) {
        this.prefs = prefs;
    }

    void record(long id, int remaining, long resetAt, long now) {
        String key = id + ".";
        Map<String, Object> values = new HashMap<>();
        values.put(key + "remaining", (long) remaining);
        values.put(key + "reset", resetAt);
        values.put(key + "checked", now);
        prefs.putAll(values);
    }

    void forget(long id) {
        // A prior pool snapshot must not reappear if a different user signs into this profile.
        if (prefs.getLong(id + ".checked", 0) != -1) record(id, -1, 0, -1);
    }

    Snapshot read(Account account, MergedPoolStore.PoolMemberStats member, long now) {
        if (!account.logged) return Snapshot.UNKNOWN;
        String key = account.id + ".";
        long checked = prefs.getLong(key + "checked", 0);
        if (checked == -1) return Snapshot.UNKNOWN;
        long reset = prefs.getLong(key + "reset", 0);
        int remaining = (int) prefs.getLong(key + "remaining", -1);
        if (member != null && member.quotaCheckedAtMs > checked) {
            checked = member.quotaCheckedAtMs;
            reset = member.weeklyResetAtMs;
            remaining = MergedPoolBridgeHelper.remainingWeeklyQuota(member.weeklyPercentUsed,
                    member.weeklyQuotaStatus, reset, now);
        }
        // If no deadline was returned, keep the percentage for at most one normal probe interval.
        long expiry = reset > 0 ? reset : checked + 90_000L;
        if (checked <= 0 || expiry <= now) return Snapshot.UNKNOWN;
        return new Snapshot(remaining, reset, expiry);
    }
}
