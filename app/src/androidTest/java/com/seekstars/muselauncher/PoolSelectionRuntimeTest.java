package com.seekstars.muselauncher;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.webkit.WebViewFeature;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Arrays;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PoolSelectionRuntimeTest {
    @Test public void standbyLoadsGroupEvenWhenItsMemberWasLastSelected() throws Exception {
        Assume.assumeTrue(AndroidTestSupport.onMain(() ->
                WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)));
        Context context = AndroidTestSupport.targetContext();
        AccountsStore seed = new AccountsStore(context);
        long original = seed.getCurrentId();
        boolean autoLoad = seed.isAutoLoadOnStartup();
        File root = new File(context.getFilesDir(), "merged_pools");
        MergedPoolStore groups = new MergedPoolStore(root);
        String originalGroup = groups.getActivePoolId();
        Account first = seed.addDefault(), second = seed.addDefault();
        String id = groups.createPool("standby", Arrays.asList(first.id, second.id)).id;
        seed.setCurrent(first.id);
        seed.setAutoLoadOnStartup(false);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(
                new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN))) {
            scenario.onActivity(activity -> {
                ViewGroup pages = activity.findViewById(R.id.webContainer);
                assertEquals(0, pages.getChildCount());
                try {
                    AndroidTestSupport.invoke(activity, "activateMergedPool", new Class<?>[]{String.class}, id);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                assertEquals(1, pages.getChildCount());
                assertEquals(View.GONE, activity.findViewById(R.id.emptyState).getVisibility());
            });
        } finally {
            groups.reload();
            groups.deletePool(id);
            groups.setActivePoolId(originalGroup);
            AccountsStore cleanup = new AccountsStore(context);
            cleanup.setAutoLoadOnStartup(autoLoad);
            cleanup.remove(first.id);
            cleanup.remove(second.id);
            if (original >= 0) cleanup.setCurrent(original);
        }
    }

    @Test public void readyThreadCannotOverrideMemberDuringRevealDelay() throws Exception {
        checkSelection(true);
    }

    @Test public void preloadTimeoutCannotOverrideStandaloneAccount() throws Exception {
        checkSelection(false);
    }

    @Test public void switchingBackDisablesPendingRoutingAndKeepsThePage() throws Exception {
        Assume.assumeTrue(AndroidTestSupport.onMain(() ->
                WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)));
        Context context = AndroidTestSupport.targetContext();
        AccountsStore seed = new AccountsStore(context);
        long original = seed.getCurrentId();
        Account first = seed.addDefault(), second = seed.addDefault();
        seed.setCurrent(first.id);
        File root = new File(context.getFilesDir(), "merged_pools");
        String id = new MergedPoolStore(root).createPool("模式", Arrays.asList(first.id, second.id)).id;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(
                new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN))) {
            scenario.onActivity(activity -> {
                View bar = activity.findViewById(R.id.mergedPoolBar);
                ViewGroup pages = activity.findViewById(R.id.webContainer);
                View originalPage = pages.getChildAt(pages.getChildCount() - 1);
                assertEquals(View.GONE, bar.getVisibility());
                try {
                    Class<?>[] signature = {String.class, boolean.class};
                    AndroidTestSupport.invoke(activity, "setGroupMode", signature, id, true);
                    assertEquals(View.VISIBLE, bar.getVisibility());
                    AndroidTestSupport.invoke(activity, "schedulePoolReveal",
                            new Class<?>[]{long.class, String.class}, second.id, null);
                    AndroidTestSupport.invoke(activity, "setGroupMode", signature, id, false);
                    assertEquals(View.GONE, bar.getVisibility());
                    assertSame(originalPage, pages.getChildAt(pages.getChildCount() - 1));
                    MergedPoolBridgeHelper.ParsedPoolEvent event = new MergedPoolBridgeHelper.ParsedPoolEvent();
                    event.type = "THREAD_TITLE";
                    event.url = "https://muse.ai/thread/late";
                    event.title = "stale";
                    AndroidTestSupport.invoke(activity, "handlePoolBridgeEvent",
                            new Class<?>[]{long.class, MergedPoolBridgeHelper.ParsedPoolEvent.class}, first.id, event);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            Thread.sleep(4100);
            assertEquals(first.id, new AccountsStore(context).getCurrentId());
            MergedPoolStore.MergedAccountPool group = new MergedPoolStore(root).getPool(id);
            assertFalse(group.smartMode);
            assertEquals(Arrays.asList(first.id, second.id), group.memberAccountIds);
            for (MergedPoolStore.MergedPoolThread entry : group.threads) assertNotEquals("stale", entry.title);
        } finally {
            new MergedPoolStore(root).deletePool(id);
            AccountsStore cleanup = new AccountsStore(context);
            cleanup.remove(first.id);
            cleanup.remove(second.id);
            if (original >= 0) cleanup.setCurrent(original);
        }
    }

    private void checkSelection(boolean ready) throws Exception {
        Assume.assumeTrue(AndroidTestSupport.onMain(() ->
                WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)));
        Context context = AndroidTestSupport.targetContext();
        AccountsStore seed = new AccountsStore(context);
        long original = seed.getCurrentId();
        Account first = seed.addDefault(), second = seed.addDefault(), other = seed.addDefault();
        first.avatar = "甲甲";
        other.avatar = "丙丙";
        seed.setCurrent(first.id);
        seed.save();
        File root = new File(context.getFilesDir(), "merged_pools");
        MergedPoolStore pools = new MergedPoolStore(root);
        String pool = pools.createPool("回归", Arrays.asList(first.id, second.id)).id;
        pools.setSmartMode(pool, true);
        Account chosen = ready ? first : other;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(
                new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN))) {
            scenario.onActivity(activity -> {
                String url = "https://muse.ai/thread/preload-fixture";
                try {
                    AndroidTestSupport.invoke(activity, "openMergedPoolThread",
                            new Class<?>[]{String.class, long.class, String.class}, pool, second.id, url);
                    ViewGroup pages = activity.findViewById(R.id.webContainer);
                    WebView target = (WebView) pages.getChildAt(0);
                    target.setWebViewClient(new WebViewClient());
                    target.stopLoading();
                    if (ready) AndroidTestSupport.invoke(activity, "onWebViewPoolPageFinished",
                            new Class<?>[]{WebView.class, long.class, String.class}, target, second.id, url);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                ViewGroup rail = activity.findViewById(R.id.railAvatars);
                for (int i = 0; i < rail.getChildCount(); i++) {
                    if (!ShortcutLifecycleTest.hasText(rail.getChildAt(i), "×2")
                            && ShortcutLifecycleTest.hasText(rail.getChildAt(i), chosen.avatar)) {
                        assertTrue(rail.getChildAt(i).performClick());
                        assertEquals(chosen.id, new AccountsStore(context).getCurrentId());
                        return;
                    }
                }
                fail("Missing account in rail");
            });
            // Wait beyond the 160 ms ready callback or the 3.8 s timeout respectively.
            Thread.sleep(ready ? 500 : 4100);
            scenario.onActivity(a -> assertEquals(chosen.id, new AccountsStore(context).getCurrentId()));
        } finally {
            new MergedPoolStore(root).deletePool(pool);
            AccountsStore cleanup = new AccountsStore(context);
            cleanup.remove(first.id);
            cleanup.remove(second.id);
            cleanup.remove(other.id);
            if (original >= 0) cleanup.setCurrent(original);
        }
    }
}
