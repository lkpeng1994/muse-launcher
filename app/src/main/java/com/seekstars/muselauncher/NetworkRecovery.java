package com.seekstars.muselauncher;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.util.Log;

import androidx.annotation.NonNull;

/** Serialize default-route changes with foreground and account changes on the UI thread. */
final class NetworkRecovery extends ConnectivityManager.NetworkCallback {
    private final Handler handler;
    private final Runnable recover;
    private ConnectivityManager manager;
    private Network current;
    private boolean usable;
    private boolean vpn;
    private boolean pending;
    private boolean resumed;

    NetworkRecovery(Handler handler, Runnable recover) {
        this.handler = handler;
        this.recover = recover;
    }

    void start(ConnectivityManager connectivity) {
        if (connectivity == null) return;
        try {
            current = connectivity.getActiveNetwork();
            NetworkCapabilities caps = connectivity.getNetworkCapabilities(current);
            usable = ready(caps);
            vpn = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
            connectivity.registerDefaultNetworkCallback(this, handler);
            manager = connectivity;
        } catch (RuntimeException ex) {
            Log.w("MuseNetwork", "Cannot monitor default network", ex);
        }
    }

    private static boolean ready(NetworkCapabilities caps) {
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    @Override public void onAvailable(@NonNull Network network) {
        if (!network.equals(current)) {
            current = network;
            usable = false;
            schedule();
        }
    }

    @Override public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities caps) {
        if (!network.equals(current)) return;
        boolean nextVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        boolean nextUsable = ready(caps);
        if (nextUsable && (!usable || vpn != nextVpn)) pending = true;
        if (usable == nextUsable && vpn == nextVpn) return;
        usable = nextUsable;
        vpn = nextVpn;
        schedule();
    }

    @Override public void onLost(@NonNull Network network) {
        if (!network.equals(current)) return;
        current = null;
        usable = false;
        schedule();
    }

    void setResumed(boolean value) {
        resumed = value;
        schedule();
    }

    private final Runnable deliver = this::deliverRecovery;

    private void deliverRecovery() {
        pending = false;
        recover.run();
    }

    private void schedule() {
        handler.removeCallbacks(deliver);
        if (resumed && pending && usable) handler.postDelayed(deliver, 400);
    }

    void stop() {
        setResumed(false);
        if (manager != null) {
            manager.unregisterNetworkCallback(this);
            manager = null;
        }
    }
}
