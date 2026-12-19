package com.seekstars.muselauncher;

import org.junit.Test;
import static org.junit.Assert.*;

public class WeeklyQuotaCacheTest {
    private final AccountsStoreTest.FakeKv prefs = new AccountsStoreTest.FakeKv();
    private final WeeklyQuotaCache cache = new WeeklyQuotaCache(prefs);
    private final long now = 1_800_000_000_000L;

    private Account logged(long id) {
        Account account = new Account(id, "same name");
        account.logged = true;
        return account;
    }

    @Test public void switchingAccountsAndReloadingPreservesEachDeadline() {
        cache.record(1, 93, now + 51 * 3_600_000L, now);
        cache.record(2, 0, now + 50_000, now);
        WeeklyQuotaCache restored = new WeeklyQuotaCache(prefs);
        assertEquals(0, restored.read(logged(2), null, now).remaining);
        assertEquals(93, restored.read(logged(1), null, now).remaining);
        assertEquals(now + 51 * 3_600_000L, restored.read(logged(1), null, now).resetAt);
        assertEquals(-1, restored.read(logged(3), null, now).remaining);
        assertEquals(-1, restored.read(logged(2), null, now + 50_000).remaining);
        assertEquals(0, restored.read(logged(2), null, now + 50_000).resetAt);
    }

    @Test public void missingDeadlineDoesNotInventACountdown() {
        cache.record(1, 55, 0, now);
        assertEquals(55, cache.read(logged(1), null, now).remaining);
        assertEquals(0, cache.read(logged(1), null, now).resetAt);
        assertEquals(55, cache.read(logged(1), null, now + 90_000).remaining);
        assertEquals(-1, cache.read(logged(1), null, now + 7 * 86_400_000L).remaining);
    }

    @Test public void failedRefreshKeepsLastSuccessUntilReplacedOrReset() {
        long reset = now + 600_000;
        cache.record(1, 63, reset, now);
        cache.record(1, -1, 0, now + 1);
        cache.record(1, -1, reset, now + 2);
        cache.record(1, 101, reset, now + 3);
        cache.record(1, 80, now, now + 4);
        WeeklyQuotaCache restored = new WeeklyQuotaCache(prefs);
        assertEquals(63, restored.read(logged(1), null, now + 5).remaining);
        assertEquals(reset, restored.read(logged(1), null, now + 5).resetAt);
        restored.record(1, 0, 0, now + 6);
        assertEquals(0, restored.read(logged(1), null, now + 7).remaining);
        assertEquals(reset, restored.read(logged(1), null, now + 7).resetAt);
        assertEquals(-1, restored.read(logged(1), null, reset).remaining);
    }

    @Test public void incompletePoolProbeDoesNotHideKnownQuota() {
        cache.record(1, 28, now + 90_000, now);
        MergedPoolStore.PoolMemberStats member = new MergedPoolStore.PoolMemberStats();
        member.quotaCheckedAtMs = now + 1;
        member.weeklyPercentUsed = -1;
        assertEquals(28, cache.read(logged(1), member, now + 1).remaining);
        member.weeklyPercentUsed = 90;
        assertEquals(10, cache.read(logged(1), member, now + 1).remaining);
        assertEquals(now + 90_000, cache.read(logged(1), member, now + 1).resetAt);
        assertEquals(-1, cache.read(logged(1), member, now + 90_000).remaining);
    }

    @Test public void poolDataAndSignOutAreScopedToTheMember() {
        MergedPoolStore.PoolMemberStats member = new MergedPoolStore.PoolMemberStats();
        member.weeklyPercentUsed = 70;
        member.weeklyResetAtMs = now + 120_000;
        member.quotaCheckedAtMs = now;
        assertEquals(30, cache.read(logged(1), member, now).remaining);
        assertEquals(-1, cache.read(new Account(1, "offline"), member, now).remaining);
        cache.record(2, 15, now + 50_000, now);
        cache.forget(1);
        assertEquals(-1, cache.read(logged(1), member, now).remaining);
        assertEquals(15, cache.read(logged(2), null, now).remaining);
        cache.record(1, 75, now + 180_000, now + 1);
        assertEquals(75, cache.read(logged(1), member, now + 1).remaining);
    }
}
