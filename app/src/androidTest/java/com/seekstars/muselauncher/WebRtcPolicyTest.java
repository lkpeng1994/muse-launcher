package com.seekstars.muselauncher;

import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class WebRtcPolicyTest {
    @Test public void blankFramesAreProtectedImmediatelyAndAfterLoad() throws Exception {
        String html = """
                <body><script>
                const available = w => typeof w.RTCPeerConnection === 'function'
                    || typeof w.webkitRTCPeerConnection === 'function';
                const blank = document.createElement('iframe');
                let atLoad;
                blank.onload = () => { atLoad = available(frames[0]); };
                const inserted = document.body.appendChild(blank);
                const indexed = available(frames[0]);
                const child = blank.contentWindow;
                const byDocument = blank.contentDocument.defaultView;
                const nested = child.document.createElement('iframe');
                child.document.body.append(nested);
                const inline = document.createElement('iframe');
                inline.srcdoc = '<p>ok</p>';
                document.body.append(inline);
                const initialInline = available(frames[1]);
                const ordinaryDom = inserted === blank && child === byDocument
                    && child.document.body.firstChild === nested;
                setTimeout(() => {
                  document.title = JSON.stringify([ordinaryDom, atLoad, indexed, available(child),
                      available(byDocument), available(nested.contentWindow), initialInline]);
                }, 50);
                </script>
                """;
        assertEquals("[true,false,false,false,false,false,false]", checkPage(true, html));
        assertEquals("[true,true,true,true,true,true,true]", checkPage(false, html));
    }

    @Test public void appliesBeforeFirstScriptInPageAndCrossOriginFrame() throws Exception {
        String main = "<script>const rtc=typeof RTCPeerConnection==='function'||"
                + "typeof webkitRTCPeerConnection==='function';"
                + "onmessage=e=>document.title=JSON.stringify([rtc,e.data]);</script>"
                + "<iframe src='https://child.invalid/'></iframe>";
        assertEquals("[false,false]", checkPage(true, main));
        assertEquals("[true,true]", checkPage(false, main));
    }

    private String checkPage(boolean blocked, String main) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>();
        WebView page = AndroidTestSupport.onMain(() -> {
            WebView view = new WebView(AndroidTestSupport.targetContext());
            view.getSettings().setJavaScriptEnabled(true);
            assertTrue(WebRtcPolicy.install(view, blocked));
            view.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                    String probe = "<script>const rtc=typeof RTCPeerConnection==='function'||"
                            + "typeof webkitRTCPeerConnection==='function';";
                    String html = req.isForMainFrame() ? main : probe + "parent.postMessage(rtc,'*');</script>";
                    return new WebResourceResponse("text/html", "UTF-8",
                            new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
                }

            });
            view.setWebChromeClient(new WebChromeClient() {
                @Override public void onReceivedTitle(WebView v, String title) {
                    if (title != null && title.startsWith("[")) {
                        result.set(title);
                        done.countDown();
                    }
                }
            });
            view.loadUrl("https://page.invalid/");
            return view;
        });
        try {
            assertTrue(done.await(10, TimeUnit.SECONDS));
            return result.get();
        } finally {
            AndroidTestSupport.onMain(() -> { page.destroy(); return null; });
        }
    }
}
