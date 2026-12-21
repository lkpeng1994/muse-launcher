package com.seekstars.muselauncher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.webkit.WebViewFeature;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class ShortcutLifecycleTest {
    private Context context;
    private Account first;
    private Account second;

    @Before
    public void setUp() throws Exception {
        context = AndroidTestSupport.targetContext();
        Assume.assumeTrue("Activity tests require WebView multi-profile support",
                AndroidTestSupport.onMain(() ->
                        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)));
        AccountsStore seed = new AccountsStore(context);
        first = seed.addDefault();
        second = seed.addDefault();
        first.name = "启动回归甲";
        first.avatar = "甲甲";
        first.shortcutToken = "test-" + first.id;
        second.name = "启动回归乙";
        second.avatar = "乙乙";
        second.shortcutToken = "test-" + second.id;
        seed.setCurrent(first.id);
        seed.setFullscreen(false);
        seed.save();
    }

    @After
    public void tearDown() {
        if (context == null || first == null) return;
        AccountsStore cleanup = new AccountsStore(context);
        cleanup.remove(first.id);
        cleanup.remove(second.id);
        cleanup.setFullscreen(false);
        AvatarStore.clear(context, first.id);
        AvatarStore.clear(context, second.id);
    }

    /**
     * 真实冷启动由宿主侧 E2E（am start + 快捷方式 extra）与 PinnedShortcutRuntimeTest
     * 的桌面点击覆盖：ActivityScenario 对 FLAG_ACTIVITY_NEW_TASK 的快捷方式 intent
     * 观察不到生命周期（PRE_ON_CREATE 超时），属测试工具限制而非应用行为。
     */
    @Test
    public void invalidShortcutIntent_fallsBackToUsableMainScreen() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.onActivity(a -> a.onNewIntent(ShortcutsHelper.launchIntent(context, second)
                    .putExtra(ShortcutsHelper.EXTRA_TOKEN, "wrong")));
            scenario.onActivity(a -> {
                assertEquals(first.id, new AccountsStore(context).getCurrentId());
                assertTrue("Invalid shortcut must not leave the UI with no browser or empty state",
                        ((ViewGroup) a.findViewById(R.id.webContainer)).getChildCount() > 0);
                assertEquals(View.VISIBLE, a.findViewById(R.id.rail).getVisibility());
            });
        }
    }

    @Test
    public void validShortcutWarmLaunch_usesLatestPersistedToken() throws Exception {
        AccountsStore seed = new AccountsStore(context);
        seed.findById(second.id).shortcutToken = null;
        seed.save();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            AccountsStore configStore = new AccountsStore(context);
            Account fresh = configStore.findById(second.id);
            fresh.shortcutToken = "new-token-created-in-config";
            configStore.save();
            Intent shortcut = ShortcutsHelper.launchIntent(context, fresh);
            scenario.onActivity(a -> a.onNewIntent(shortcut));
            scenario.onActivity(a -> assertCurrentFullscreen(a, second.id));
        }
    }

    @Test
    public void invalidShortcutIntent_wrongTokenDoesNotSwitch() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.onActivity(a -> a.onNewIntent(ShortcutsHelper.launchIntent(context, second)
                    .putExtra(ShortcutsHelper.EXTRA_TOKEN, "wrong")));
            scenario.onActivity(a ->
                    assertEquals(first.id, new AccountsStore(context).getCurrentId()));
        }
    }

    @Test
    public void missingOrWrongToken_isRejectedByResolver() {
        AccountsStore store = new AccountsStore(context);
        Intent missing = new Intent(context, MainActivity.class)
                .putExtra(ShortcutsHelper.EXTRA_ACCOUNT, second.id);
        assertNull(ShortcutsHelper.resolve(store, missing));
        Intent wrong = ShortcutsHelper.launchIntent(context, second)
                .putExtra(ShortcutsHelper.EXTRA_TOKEN, "bad-token");
        assertNull(ShortcutsHelper.resolve(store, wrong));
        assertNotNull(ShortcutsHelper.resolve(store, ShortcutsHelper.launchIntent(context, second)));
        store.remove(second.id);
        assertNull(ShortcutsHelper.resolve(store, ShortcutsHelper.launchIntent(context, second)));
    }

    @Test
    public void activityRecreation_doesNotReplayConsumedShortcut() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.onActivity(a -> {
                a.onNewIntent(ShortcutsHelper.launchIntent(context, first)); // 快捷方式 → 全屏
                a.onBackPressed();                                           // 退出全屏
                invoke(a, "switchTo", new Class<?>[]{long.class, boolean.class}, second.id, false);
            });
            scenario.recreate();
            scenario.onActivity(a -> {
                assertEquals(second.id, new AccountsStore(context).getCurrentId());
                assertEquals(View.VISIBLE, a.findViewById(R.id.rail).getVisibility());
            });
        }
    }

    @Test
    public void loadedPageSurvivesSwitchAndBackgroundWithoutSplash() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            WebView[] original = new WebView[1];
            scenario.onActivity(a -> {
                ViewGroup pages = a.findViewById(R.id.webContainer);
                WebView page = (WebView) pages.getChildAt(pages.getChildCount() - 1);
                original[0] = page;
                // 模拟已加载完成，不依赖测试设备的网络速度。
                page.getWebViewClient().onPageFinished(page, "about:blank");
                invoke(a, "switchTo", new Class<?>[]{long.class, boolean.class}, second.id, true);
                invoke(a, "switchTo", new Class<?>[]{long.class, boolean.class}, first.id, true);
                assertEquals(View.GONE, a.findViewById(R.id.splash).getVisibility());
                assertEquals(View.VISIBLE, page.getVisibility());
            });
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            scenario.onActivity(a -> {
                ViewGroup pages = a.findViewById(R.id.webContainer);
                org.junit.Assert.assertSame(original[0], pages.getChildAt(pages.getChildCount() - 1));
                assertEquals(View.GONE, a.findViewById(R.id.splash).getVisibility());
            });
        }
    }

    @Test
    public void groupsStartExpandedAndRailSelectionUpdatesTheActiveMember() throws Exception {
        java.io.File root = new java.io.File(context.getFilesDir(), "merged_pools");
        String poolId = new MergedPoolStore(root).createPool("侧栏回归组",
                java.util.Arrays.asList(first.id, second.id)).id;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.onActivity(a -> {
                ViewGroup rail = a.findViewById(R.id.railAvatars);
                View drawer = a.findViewById(R.id.accountList);
                assertTrue(hasText(drawer, second.name));
                int i = 0;
                while (i < rail.getChildCount() && !hasText(rail.getChildAt(i), second.avatar)) i++;
                assertTrue("Group members should follow the group tile", i >= 2 && i < rail.getChildCount());
                assertTrue(hasText(rail.getChildAt(i - 2), "×2"));
                assertTrue(hasText(rail.getChildAt(i - 1), first.avatar));
                WeeklyQuotaRing groupRing = railRing(rail.getChildAt(i - 2));
                WeeklyQuotaRing memberRing = railRing(rail.getChildAt(i));
                assertTrue(groupRing.getLayoutParams().width > memberRing.getLayoutParams().width);
                assertTrue(((ViewGroup.MarginLayoutParams) memberRing.getLayoutParams()).getMarginStart() > 0);
                rail.getChildAt(i).performClick();
                assertEquals(second.id, new AccountsStore(context).getCurrentId());
                invoke(a, "togglePoolExpanded", new Class<?>[]{String.class}, poolId);
                assertFalse(hasText(rail, first.avatar));
                assertFalse(hasText(drawer, first.name));
            });
            assertEquals(second.id, new MergedPoolStore(root).getPool(poolId).activeAccountId);
            scenario.recreate();
            scenario.onActivity(a -> {
                assertTrue(hasText(a.findViewById(R.id.railAvatars), first.avatar));
                assertTrue(hasText(a.findViewById(R.id.accountList), first.name));
            });
        } finally {
            new MergedPoolStore(root).deletePool(poolId);
        }
    }

    @Test
    public void railUsesRingsAndOnlyChatShowsCurrentBalanceDigits() throws Exception {
        java.lang.reflect.Field accounts = MainActivity.class.getDeclaredField("store");
        accounts.setAccessible(true);
        WeeklyQuotaCache cache = new WeeklyQuotaCache(new SharedPreferencesStore(context, "drawer_weekly_quota"));
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.onActivity(a -> {
                AccountsStore store;
                try {
                    store = (AccountsStore) accounts.get(a);
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
                Account one = store.findById(first.id);
                Account two = store.findById(second.id);
                one.logged = two.logged = true;
                long now = System.currentTimeMillis();
                cache.record(one.id, 79, now + 60_000, now);
                cache.record(two.id, 0, now + 90_000, now);
                ViewGroup rail = a.findViewById(R.id.railAvatars);
                ViewGroup pages = a.findViewById(R.id.webContainer);
                int opened = pages.getChildCount();
                ChatQuotaBadge chat = a.findViewById(R.id.chatQuotaBadge);
                invoke(a, "renderAccounts", new Class<?>[0]);
                assertEquals(opened, pages.getChildCount());
                assertRailQuota(rail, one, 79);
                assertRailQuota(rail, two, 0);
                assertEquals("79", chat.getText().toString());

                invoke(a, "switchTo", new Class<?>[]{long.class, boolean.class}, two.id, false);
                assertRailQuota(rail, one, 79);
                assertRailQuota(rail, two, 0);
                assertEquals("0", chat.getText().toString());
                cache.record(one.id, 100, now + 60_000, now);
                invoke(a, "refreshRailQuota", new Class<?>[0]);
                assertRailQuota(rail, one, 100);
                assertEquals("0", chat.getText().toString());

                one.logged = false;
                invoke(a, "refreshRailQuota", new Class<?>[0]);
                assertRailQuota(rail, one, WeeklyQuotaRing.UNKNOWN);
                assertRailQuota(rail, two, 0);
            });
        } finally {
            cache.forget(first.id);
            cache.forget(second.id);
        }
    }

    private void assertRailQuota(ViewGroup rail, Account account, int remaining) {
        String description = remaining == WeeklyQuotaRing.UNKNOWN
                ? context.getString(R.string.rail_quota_unknown, account.name)
                : context.getString(R.string.rail_quota_remaining, account.name, remaining);
        for (int i = 0; i < rail.getChildCount(); i++) {
            View row = rail.getChildAt(i);
            if (description.equals(row.getContentDescription())) {
                assertEquals(View.VISIBLE, railRing(row).getVisibility());
                assertFalse(hasText(row, Integer.toString(remaining)));
                return;
            }
        }
        throw new AssertionError(description);
    }

    private WeeklyQuotaRing railRing(View row) {
        ViewGroup group = (ViewGroup) row;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof WeeklyQuotaRing) return (WeeklyQuotaRing) group.getChildAt(i);
        }
        throw new AssertionError("Missing quota ring");
    }

    @Test
    public void returningFromBackgroundWakesIdleChatWithoutClickOrReload() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            CountDownLatch loaded = new CountDownLatch(1);
            AtomicReference<WebView> page = new AtomicReference<>();
            String url = "https://muse.ai/thread/resume-fixture";
            scenario.onActivity(a -> {
                ViewGroup pages = a.findViewById(R.id.webContainer);
                WebView web = (WebView) pages.getChildAt(pages.getChildCount() - 1);
                page.set(web);
                web.stopLoading();
                web.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView view, String finished) {
                        if (url.equals(finished)) loaded.countDown();
                    }
                });
                web.loadDataWithBaseURL(url, "<body><input id='draft'><script>"
                        + "let wakes=0,clicks=0;document.addEventListener('click',()=>clicks++);"
                        + "document.addEventListener('pointermove',()=>{if(!document.hidden)wakes++});"
                        + "</script></body>", "text/html", "UTF-8", url);
            });
            assertTrue(loaded.await(10, TimeUnit.SECONDS));
            assertEquals("\"keep\"", evaluate(page.get(), "document.getElementById('draft').value='keep'"));
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            String state = null;
            for (int i = 0; i < 40; i++) {
                state = evaluate(page.get(), "[wakes,clicks,document.getElementById('draft').value]");
                if ("[1,0,\"keep\"]".equals(state)) break;
                Thread.sleep(100);
            }
            assertEquals("[1,0,\"keep\"]", state);
        }
    }

    private String evaluate(WebView page, String script) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>();
        AndroidTestSupport.onMain(() -> {
            page.evaluateJavascript(script, value -> {
                result.set(value);
                done.countDown();
            });
            return null;
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        return result.get();
    }

    @Test
    public void quickResume_rechecksLoginBeforeShowingQuota() throws Exception {
        // Keep the normal throttle closed for the whole transition, even on slow devices.
        java.lang.reflect.Field last = MainActivity.class.getDeclaredField("lastLoggedProbeAt");
        last.setAccessible(true);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED);
            scenario.onActivity(a -> {
                try {
                    last.setLong(a, Long.MAX_VALUE);
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            });
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            scenario.onActivity(a -> {
                try {
                    assertTrue("reload dropped the runtime login flag without a fresh check",
                            last.getLong(a) < Long.MAX_VALUE);
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    @Test
    public void resume_rerendersChangedUnloggedNameAndAvatar() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            AccountsStore other = new AccountsStore(context);
            other.findById(first.id).name = "未登录改名";
            other.findById(first.id).avatar = "新名";
            other.save();
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            scenario.onActivity(a -> {
                assertTrue(hasText(a.findViewById(R.id.accountList), "未登录改名"));
                assertTrue(hasText(a.findViewById(R.id.railAvatars), "新名"));
            });
        }
    }

    @Test
    public void configurationSave_returnRendersLatestMetadata() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(normalIntent())) {
            AccountsStore config = new AccountsStore(context);
            config.findById(first.id).name = "配置保存后";
            config.findById(first.id).avatar = "配置";
            config.save();
            scenario.onActivity(a -> a.onActivityResult(10002, Activity.RESULT_OK,
                    new Intent().putExtra("account_id", first.id)));
            scenario.onActivity(a -> {
                assertTrue(hasText(a.findViewById(R.id.accountList), "配置保存后"));
                assertTrue(hasText(a.findViewById(R.id.railAvatars), "配置"));
            });
        }
    }

    @Test
    public void configAvatarInput_doesNotSplitCompositeEmoji() {
        Intent intent = new Intent(context, AccountConfigActivity.class)
                .putExtra("account_id", first.id);
        try (ActivityScenario<AccountConfigActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(a -> {
                String emoji = "👨‍👩‍👧‍👦👍🏽";
                ((EditText) a.findViewById(R.id.cfgAvatar)).setText(emoji);
                invoke(a, "persist", new Class<?>[0]);
                assertEquals(emoji, new AccountsStore(context).findById(first.id).avatar);
            });
        }
    }

    @Test
    public void releaseIgnoresDebugMutationExtras() {
        Assume.assumeFalse("This check targets Release", BuildConfig.DEBUG);
        AccountsStore before = new AccountsStore(context);
        int count = before.all().size();
        Intent debug = normalIntent().putExtra("add_account", true)
                .putExtra("del_account", first.id).putExtra("start_account", second.id);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(debug)) {
            scenario.onActivity(a -> {
                AccountsStore actual = new AccountsStore(context);
                assertEquals(count, actual.all().size());
                assertNotNull(actual.findById(first.id));
                assertEquals(first.id, actual.getCurrentId());
            });
        }
    }

    private Intent normalIntent() {
        return new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN);
    }

    private void assertCurrentFullscreen(MainActivity a, long id) {
        assertEquals(id, new AccountsStore(context).getCurrentId());
        assertEquals(View.GONE, a.findViewById(R.id.rail).getVisibility());
        assertEquals(View.VISIBLE, a.findViewById(R.id.edgeSwipe).getVisibility());
        assertTrue(new AccountsStore(context).isFullscreen());
        assertTrue(((ViewGroup) a.findViewById(R.id.webContainer)).getChildCount() > 0);
    }

    static boolean hasText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return true;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }

    private void invoke(Object a, String method, Class<?>[] types, Object... args) {
        try {
            AndroidTestSupport.invoke(a, method, types, args);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
