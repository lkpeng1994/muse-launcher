package com.seekstars.muselauncher;

import android.util.Log;

import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;

import java.util.concurrent.Executor;

/**
 * 按账号应用/清除 WebView 代理。
 * ProxyController 是 App 级全局开关，本应用同一时刻只有一个账号在前台，切换时应用对应代理即可。
 * proxy 为空表示清除覆盖，走系统网络。
 *
 * 隔离纪律：
 * 1. 任何账号的 WebView 被激活 / 加载前，优先通过 applyForAccount() 按该账号重设代理；
 * 2. 每次应用代理记录脱敏日志（账号 id + 协议/主机/端口，绝不含账密）。
 */
public class ProxyHelper {

    private static ProxyController controller;
    private static final Executor EXEC = Runnable::run;
    /** 记录最近一次已下发给 ProxyController 的归一化值，避免 onResume 重复重置网络栈 */
    private static String lastApplied;
    /** 最近一次应用代理的账号 id（-1 表示未指定账号的通用调用） */
    private static long lastAppliedAccountId = -1;

    private ProxyHelper() {
    }

    public static boolean supported() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE);
    }

    public static void apply(String proxy) {
        applyForAccount(-1L, proxy);
    }

    /**
     * 按账号应用代理：先设代理，再由调用方加载/激活该账号的 WebView。
     * 记一条脱敏日志（账号 id + 协议/主机/端口，绝不含账密）。
     */
    public static void applyForAccount(long accountId, String proxy) {
        applyForAccount(accountId, proxy, false, () -> {});
    }

    static void applyForAccount(long accountId, String proxy, boolean force, Runnable applied) {
        if (!supported()) {
            applied.run();
            return;
        }
        String trimmed = proxy == null ? "" : proxy.trim();
        String target = trimmed.isEmpty() ? "" : normalize(trimmed);
        if (!force && target.equals(lastApplied)) {
            // 多个账号共用同一网络配置时，不重复重置 WebView 的全局网络栈。
            lastAppliedAccountId = accountId;
            applied.run();
            return;
        }
        try {
            if (controller == null) controller = ProxyController.getInstance();
            if (target.isEmpty()) {
                controller.clearProxyOverride(EXEC, applied);
                lastApplied = "";
            } else {
                ProxyConfig config = new ProxyConfig.Builder()
                        .addProxyRule(target)
                        .addDirect()
                        .build();
                controller.setProxyOverride(config, EXEC, applied);
                lastApplied = target;
            }
            lastAppliedAccountId = accountId;
            Log.i("MuseProxy", "apply id=" + accountId + " proxy=" + sanitizeForLog(target));
        } catch (Exception ignored) {
            lastApplied = null;
            applied.run();
        }
    }

    /** 最近一次应用代理的账号 id（测试/日志用）。 */
    public static long getLastAppliedAccountId() {
        return lastAppliedAccountId;
    }

    /** 脱敏：只保留协议 + 主机 + 端口，去掉 user:pass@，空代理显示 (direct)。 */
    public static String sanitizeForLog(String proxy) {
        if (proxy == null || proxy.trim().isEmpty()) return "(direct)";
        String p = proxy.trim();
        int at = p.indexOf('@');
        if (at < 0) return p;
        int scheme = p.indexOf("://");
        String head = scheme >= 0 ? p.substring(0, scheme + 3) : "";
        return head + p.substring(at + 1);
    }

    /** 统一代理地址格式：补全 scheme（默认 http） */
    public static String normalize(String p) {
        String lower = p.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("socks5://") || lower.startsWith("socks4://")) {
            return p;
        }
        return "http://" + p;
    }
}
