package com.seekstars.muselauncher;

import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;

/** 在页面脚本执行前屏蔽建连入口，保留本地音视频采集和播放能力。 */
final class WebRtcPolicy {
    private WebRtcPolicy() {}

    private static final String BLOCK = """
            (() => {
              const keys = ['RTCPeerConnection', 'webkitRTCPeerConnection',
                  'mozRTCPeerConnection', 'RTCIceGatherer', 'RTCIceTransport',
                  'RTCDtlsTransport', 'RTCTransport'];
              const guarded = new WeakSet();
              const define = Object.defineProperty;
              const describe = Object.getOwnPropertyDescriptor;
              const apply = Reflect.apply;

              // 带 src/srcdoc 的帧在导航完成前也有一个同步可见的空白窗口。
              // 仅在子窗口增加时检查，避免每次 DOM 更新都遍历页面。
              function watchInsertion(win, proto, key, method = 'value') {
                const desc = describe(proto, key);
                const original = desc?.[method];
                if (!original || !desc.configurable) return;
                define(proto, key, {...desc, [method]: function(...args) {
                  const before = win.length;
                  const result = apply(original, this, args);
                  if (win.length > before) {
                    for (let i = 0; i < win.length; i++) protect(win[i]);
                  }
                  return result;
                }});
              }

              // 初始空白文档可能没有触发 WebView 的文档启动脚本。
              // WindowProxy 会跨导航复用，按文档去重，跨域文档由自身的启动脚本处理。
              function protect(win) {
                if (!win) return;
                let doc;
                try { doc = win.document; } catch (_) { return; }
                if (!doc || guarded.has(doc)) return;
                guarded.add(doc);
                // 正常导航后的同源文档已由自己的启动脚本处理，无需重复包装原型。
                const peer = describe(win, 'RTCPeerConnection');
                if (peer && !peer.configurable && !peer.writable && peer.value === undefined) return;
                for (const key of keys) {
                  if (!(key in win)) continue;
                  try {
                    define(win, key, {value: undefined, writable: false, configurable: false});
                  } catch (_) {
                    try { delete win[key]; } catch (_) {}
                  }
                }

                // 在页面的 onload 回调前处理空白帧，包括通过 window.frames 访问的帧。
                doc.addEventListener('load', event => {
                  const frame = event.target;
                  if (frame?.localName === 'iframe' || frame?.localName === 'frame') {
                    protect(frame.contentWindow);
                  }
                }, true);

                // 同步读取时不能等 MutationObserver 回调。保留原生 getter 的返回值和跨域行为。
                for (const type of [win.HTMLIFrameElement, win.HTMLFrameElement]) {
                  if (!type) continue;
                  for (const prop of ['contentWindow', 'contentDocument']) {
                    const desc = describe(type.prototype, prop);
                    if (!desc?.get || !desc.configurable) continue;
                    const read = desc.get;
                    define(type.prototype, prop, {...desc, get() {
                      const value = apply(read, this, []);
                      protect(prop === 'contentWindow' ? value : value?.defaultView);
                      return value;
                    }});
                  }
                }
                for (const key of ['appendChild', 'insertBefore', 'replaceChild']) {
                  watchInsertion(win, win.Node.prototype, key);
                }
                for (const key of ['append', 'prepend', 'before', 'after', 'replaceWith',
                    'replaceChildren', 'insertAdjacentElement', 'insertAdjacentHTML']) {
                  watchInsertion(win, win.Element.prototype, key);
                }
                watchInsertion(win, win.Element.prototype, 'innerHTML', 'set');
                watchInsertion(win, win.Element.prototype, 'outerHTML', 'set');
              }
              protect(globalThis);
            })();
            """;

    /** 必须在首次导航前调用。无法注册时由调用方停止加载，避免静默放行。 */
    static boolean install(WebView view, boolean blocked) {
        if (!blocked) return true;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false;
        try {
            WebViewCompat.addDocumentStartJavaScript(view, BLOCK, Collections.singleton("*"));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
