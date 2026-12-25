package com.seekstars.muselauncher;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.webkit.WebView;

/** Resume an idle Muse session without activating a chat action or changing the draft. */
final class MusePageWake {
    private MusePageWake() {}

    // Called by Android's foreground timer. Hidden documents can throttle their own timers.
    // Never click, focus, press a button or change the page's visibility state.
    static final String KEEP_ALIVE = """
            (() => {
              if (location.origin !== 'https://muse.ai' || !document.body ||
                  !/^\\/(?:$|(?:thread|chat|space)(?:\\/|$))/.test(location.pathname)) return;
              const move = {bubbles:true, clientX:1 + Date.now() % 17, clientY:1, buttons:0};
              document.body.dispatchEvent(new PointerEvent('pointermove',
                {...move, pointerType:'mouse', isPrimary:true}));
              document.body.dispatchEvent(new MouseEvent('mousemove', move));
            })()
            """;

    static String script(boolean recheck) {
        return """
                (recheck => {
                  if (location.origin !== 'https://muse.ai') return 'active';
                  if (document.hidden || !document.body) return 'hidden';
                  if (recheck) {
                    // Match only a visible status above the conversation, not message text.
                    const nodes = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
                    let idle = false;
                    for (let node; (node = nodes.nextNode());) {
                      if (!/^(空闲中|空閒中|Idle|Away)$/i.test(node.data.trim())) continue;
                      const el = node.parentElement;
                      if (!el || el.closest('[data-message-role],[data-message-item]')) continue;
                      const box = el.getBoundingClientRect();
                      if (box.width && box.bottom > 0 && box.top < innerHeight / 4) {
                        idle = true;
                        break;
                      }
                    }
                    if (!idle) return 'active';
                  }
                  const body = document.body;
                  if (!recheck) {
                    document.dispatchEvent(new Event('visibilitychange', {bubbles:true}));
                    window.dispatchEvent(new FocusEvent('focus'));
                  }
                  // Bubble from the page root, never a button, link, or input field.
                  const pointer = {bubbles:true, pointerType:'touch', isPrimary:true, pointerId:1};
                  body.dispatchEvent(new PointerEvent('pointerdown', {...pointer, buttons:1}));
                  body.dispatchEvent(new PointerEvent('pointercancel', pointer));
                  if (recheck && typeof Touch === 'function' && typeof TouchEvent === 'function') {
                    const touch = new Touch({identifier:1, target:body});
                    body.dispatchEvent(new TouchEvent('touchstart', {
                      bubbles:true, touches:[touch], targetTouches:[touch], changedTouches:[touch]
                    }));
                    body.dispatchEvent(new TouchEvent('touchcancel', {bubbles:true, changedTouches:[touch]}));
                  }
                  body.dispatchEvent(new PointerEvent('pointermove', {bubbles:true, pointerType:'mouse'}));
                  body.dispatchEvent(new MouseEvent('mousemove', {bubbles:true}));
                  return recheck ? 'idle' : 'sent';
                })
                """ + "(" + recheck + ")";
    }

    // Some page listeners ignore JavaScript-generated input. A native hover has no
    // pressed button and cannot complete a tap on a suggestion, call or send control.
    static void hover(WebView page) {
        long now = SystemClock.uptimeMillis();
        float x = page.getWidth() / 2f;
        float y = page.getHeight() / 2f;
        MotionEvent event = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_ENTER, x, y, 0);
        try {
            event.setSource(InputDevice.SOURCE_MOUSE);
            page.dispatchGenericMotionEvent(event);
            event.setAction(MotionEvent.ACTION_HOVER_MOVE);
            event.setLocation(x + 1, y);
            page.dispatchGenericMotionEvent(event);
            event.setAction(MotionEvent.ACTION_HOVER_EXIT);
            page.dispatchGenericMotionEvent(event);
        } finally {
            event.recycle();
        }
    }
}
