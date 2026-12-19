package com.seekstars.muselauncher;

import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.ByteArrayInputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Exercise the actual Android WebView bridge with a local, account-free subscription fixture. */
@RunWith(AndroidJUnit4.class)
public class RailQuotaWebViewTest {
    @Test public void quotaFromSubscriptionBelongsToOneProbeAndDoesNotIncludePaidBalance() throws Exception {
        checkProbe("window.fetch=async(u,o)=>{if(u!=='/'||o.method!=='POST')throw Error('unexpected');"
                + "return response;};");
    }

    @Test public void staleActionRecoversFromLazySettingsBundle() throws Exception {
        checkProbe("const next='a'.repeat(42),chunk='https://muse.ai/_next/static/chunks/settings.js';"
                + "performance.getEntriesByType=()=>[];"
                + "let script=document.createElement('script');script.type='text/plain';"
                + "script.src=chunk;document.head.appendChild(script);"
                + "let calls=0;window.fetch=async(u,o)=>{"
                + "if(u===chunk)return {ok:true,text:async()=>"
                + "'(0,t.createServerReference)(\"'+next+'\",t.callServer,void 0,t.findSourceMapURL,\"fetchSubscriptionAction\")'};"
                + "if(u!=='/'||o.method!=='POST')throw Error('unexpected');"
                + "if(++calls===1)return {ok:false,status:409};"
                + "if(calls!==2||o.headers['Next-Action']!==next)throw Error('wrong retry');"
                + "return response;};");
    }

    private void checkProbe(String mockFetch) throws Exception {
        CountDownLatch result = new CountDownLatch(1);
        AtomicReference<String> payload = new AtomicReference<>();
        WebView web = AndroidTestSupport.onMain(() -> {
            WebView v = new WebView(AndroidTestSupport.targetContext());
            v.getSettings().setJavaScriptEnabled(true);
            v.addJavascriptInterface(new Object() {
                @JavascriptInterface public void onPoolEvent(String value) {
                    payload.set(value);
                    result.countDown();
                }
            }, "MusePool");
            v.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                }
                @Override public void onPageFinished(WebView v, String url) {
                    v.evaluateJavascript(MergedPoolBridgeHelper.buildRailQuotaProbeScript("fixture"), null);
                }
            });
            String html = "<script>Object.defineProperty(document,'hidden',{value:false});"
                    + "const response={ok:true,text:async()=>'1:'+JSON.stringify({subscription:{"
                    + "usage:{percentUsed:75,quotaStatus:'LOW'},topupBalance:999999}})};"
                    + mockFetch + "</script>";
            v.loadDataWithBaseURL("https://muse.ai/", html, "text/html", "utf-8", null);
            return v;
        });
        try {
            assertTrue("No quota event from WebView", result.await(10, TimeUnit.SECONDS));
            MergedPoolBridgeHelper.ParsedPoolEvent e = MergedPoolBridgeHelper.parsePoolEvent(payload.get());
            assertNotNull(e);
            assertEquals("RAIL_WEEKLY_QUOTA", e.type);
            assertEquals("fixture", e.token);
            assertEquals(25, MergedPoolBridgeHelper.remainingWeeklyQuota(
                    e.weeklyPercentUsed, e.weeklyQuotaStatus, e.weeklyResetAtMs, System.currentTimeMillis()));
            assertFalse(payload.get().contains("topup"));
        } finally {
            AndroidTestSupport.onMain(() -> { web.destroy(); return null; });
        }
    }
}
