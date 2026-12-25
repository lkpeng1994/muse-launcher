package com.seekstars.muselauncher;

import android.content.Context;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class MusePageRuntimeTest {
    private WebView page;

    @Before public void loadLocalPage() throws Exception {
        CountDownLatch loaded = new CountDownLatch(1);
        page = AndroidTestSupport.onMain(() -> {
            WebView web = new WebView(AndroidTestSupport.targetContext());
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setBlockNetworkLoads(true);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView view, String url) {
                    loaded.countDown();
                }
            });
            web.loadDataWithBaseURL("https://muse.ai/library/artifacts",
                    "<body><textarea>draft</textarea><button aria-label='Send'>Send</button>"
                    + "<input type='file'><script>window.fetch=async()=>new Response('fixture');"
                    + "window.sent=0;document.querySelector('button').onclick=()=>sent++;</script></body>",
                    "text/html", "UTF-8", null);
            return web;
        });
        assertTrue(loaded.await(10, TimeUnit.SECONDS));
    }

    @After public void destroyPage() throws Exception {
        if (page != null) AndroidTestSupport.onMain(() -> { page.destroy(); return null; });
    }

    private String eval(String script) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>();
        AndroidTestSupport.onMain(() -> {
            page.evaluateJavascript(script, value -> { result.set(value); done.countDown(); });
            return null;
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        return result.get();
    }

    @Test public void hiddenChatKeepAliveOnlyMovesPointerAndPreservesDraft() throws Exception {
        eval("window.moves=0;window.actions=0;"
                + "for(const type of ['pointermove','mousemove'])"
                + " window.addEventListener(type,e=>{if(e.buttons===0&&e.target===document.body)moves++});"
                + "for(const type of ['pointerdown','touchstart','click','input','focus','visibilitychange'])"
                + " window.addEventListener(type,()=>actions++,true);"
                + "Object.defineProperty(document,'hidden',{value:true})");
        eval(MusePageWake.KEEP_ALIVE); // library page
        assertEquals("0", eval("moves"));
        eval("history.replaceState({},'', '/thread/fixture')");
        eval(MusePageWake.KEEP_ALIVE);
        assertEquals("2", eval("moves"));
        assertEquals("0", eval("actions+sent"));
        assertEquals("\"draft\"", eval("document.querySelector('textarea').value"));
    }

    @Test public void navigationSubsetDoesNotEraseLibraryOrJoinSearchTerms() throws Exception {
        Context c = AndroidTestSupport.targetContext();
        MuseSpaceProjects projects = new MuseSpaceProjects(c.getSharedPreferences("test_space", Context.MODE_PRIVATE));
        Account a = new Account(42, "A");
        a.logged = true;
        projects.forget(a.id);
        eval("document.body.innerHTML='<span id=one-title>A、B</span><span id=two-title>Camera</span>"
                + "<button data-pel-click=library_space_row_click aria-labelledby=one-title></button>"
                + "<button data-pel-click=library_space_row_click aria-labelledby=two-title></button>'");
        assertTrue(projects.update(a, eval(MuseSpaceProjects.READ)));
        assertTrue(projects.matches(a, "a、b"));
        assertFalse(projects.matches(a, "b、camera"));
        eval("history.replaceState({},'', '/thread/fixture');"
                + "document.body.innerHTML='<button data-pel-click=space_tab_click aria-label=Camera></button>'");
        projects.update(a, eval(MuseSpaceProjects.READ));
        assertTrue(projects.matches(a, "a、b"));
        assertTrue(projects.matches(a, "camera"));
        eval("history.replaceState({},'', '/library/artifacts');document.body.innerText='No spaces yet'");
        assertTrue(projects.update(a, eval(MuseSpaceProjects.READ)));
        assertEquals("", projects.names(a));
        projects.forget(a.id);
    }

    @Test public void quotaSignalRequiresASendAndIgnoresReplayedWarnings() throws Exception {
        eval("window.events=[];window.MusePool={onPoolEvent:s=>events.push(s)};"
                + MergedPoolBridgeHelper.buildStartBridgeScript("group", "Group", 1));
        eval("window.__musePoolBridge.onQuotaSignal('ws:out_of_credits')");
        assertFalse(lastQuotaEvent().sendFailure);
        eval("document.querySelector('button').click();"
                + "window.__musePoolBridge.onQuotaSignal('ws:out_of_credits')");
        assertTrue(lastQuotaEvent().sendFailure);
    }

    private MergedPoolBridgeHelper.ParsedPoolEvent lastQuotaEvent() throws Exception {
        String raw = eval("events.map(s=>JSON.parse(s)).filter(e=>e.type==='QUOTA_DETECTED').pop()");
        MergedPoolBridgeHelper.ParsedPoolEvent event = MergedPoolBridgeHelper.parsePoolEvent(raw);
        assertNotNull(raw, event);
        return event;
    }

    @Test public void ordinaryModeRestoresNativeChatWithoutLosingDraft() throws Exception {
        eval("window.events=[];window.MusePool={onPoolEvent:s=>events.push(JSON.parse(s))};"
                + "window.initialFetch=window.fetch;document.querySelector('button').dataset.testid='hatch-chat-compose'");
        for (int i = 1; i <= 2; i++) {
            eval(MergedPoolBridgeHelper.buildStartBridgeScript("group", "Group", 1));
            eval(MergedPoolBridgeHelper.buildStitchHistoryScript("<div>history</div>", false));
            eval("document.querySelector('button').click()");
            assertEquals("true", eval("!!document.getElementById('__muse_stitched_history__')"));
            eval(MergedPoolBridgeHelper.buildStopScript());
            eval("document.querySelector('button').click()");
            assertEquals(Integer.toString(i), eval("events.filter(e=>e.type==='NEW_CHAT_REQUEST').length"));
            assertEquals("true", eval("initialFetch===window.fetch && !window.__musePoolBridge"
                    + " && !document.getElementById('__muse_stitched_history__')"
                    + " && document.querySelector('textarea').value==='draft'"));
        }
    }

    @Test public void cancelledHandoffDoesNotSendAndActiveOneSendsOnce() throws Exception {
        File attachment = File.createTempFile("handoff", ".md", AndroidTestSupport.targetContext().getCacheDir());
        try {
            Files.write(attachment.toPath(), new byte[]{1});
            String script = MergedPoolBridgeHelper.buildAttachFilesViaVirtualUrlScript("fixture",
                    Collections.singletonList(attachment), "reveal", true);
            eval("window.consumed=0;window.checks=0;window.allowed=false;"
                    + "window.MusePool={onHandoffStreamConsumed:()=>consumed++,"
                    + "canSendHandoff:t=>{checks++;return allowed&&t==='reveal'}};"
                    + "const input=document.querySelector('input');"
                    + "setTimeout(()=>input.__reactPropsTest={},100);");
            eval(script);
            awaitChecks(1);
            assertEquals("[1,0]", eval("[consumed,sent]"));
            eval("allowed=true;" + script);
            awaitChecks(2);
            assertEquals("[2,1]", eval("[consumed,sent]"));
        } finally {
            Files.deleteIfExists(attachment.toPath());
        }
    }

    private void awaitChecks(int count) throws Exception {
        for (int i = 0; i < 60; i++) {
            if (Integer.toString(count).equals(eval("checks"))) return;
            Thread.sleep(100);
        }
        fail("Missing handoff permission check " + count);
    }
}
