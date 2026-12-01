package com.ninjamaxyt.drophighspeed;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

public class AutoHotspotManager {

    public interface HotspotCallback {
        void onHotspotStarted(String ssid, String password, String ipAddress);
        void onHotspotFailed(String reason);
    }

    public interface ConnectCallback {
        void onConnected(Network network);
        void onFailed(String reason);
    }

    private static WifiManager.LocalOnlyHotspotReservation reservation;
    private static ConnectivityManager.NetworkCallback activeNetworkCallback;

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    public static void startLocalHotspot(Context ctx, HotspotCallback callback) {
        stopLocalHotspot();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            callback.onHotspotFailed("Requires Android 8+");
            return;
        }

        WifiManager wifiManager = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifiManager == null) {
            callback.onHotspotFailed("Wi-Fi service unavailable");
            return;
        }

        try {
            wifiManager.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                public void onStarted(WifiManager.LocalOnlyHotspotReservation res) {
                    reservation = res;
                    String ssid = "DropHS_Direct";
                    String pass = "";

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        SoftApConfiguration softAp = res.getSoftApConfiguration();
                        if (softAp != null) {
                            if (softAp.getSsid() != null) ssid = softAp.getSsid();
                            if (softAp.getPassphrase() != null) pass = softAp.getPassphrase();
                        }
                    } else {
                        WifiConfiguration cfg = res.getWifiConfiguration();
                        if (cfg != null) {
                            if (cfg.SSID != null) ssid = cfg.SSID;
                            if (cfg.preSharedKey != null) pass = cfg.preSharedKey;
                        }
                    }

                    final String finalSsid = ssid;
                    final String finalPass = pass;
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        String ip = NetworkHelper.getLocalIpAddress();
                        if (ip == null || "0.0.0.0".equals(ip) || ip.isEmpty()) {
                            ip = "192.168.43.1";
                        }
                        callback.onHotspotStarted(finalSsid, finalPass, ip);
                    }, 900);
                }

                @Override
                public void onStopped() {
                    reservation = null;
                }

                @Override
                public void onFailed(int reason) {
                    callback.onHotspotFailed("Hotspot busy (Code " + reason + ")");
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (Exception e) {
            callback.onHotspotFailed(e.getMessage() != null ? e.getMessage() : "Error");
        }
    }

    public static void stopLocalHotspot() {
        try {
            if (reservation != null) {
                reservation.close();
                reservation = null;
            }
        } catch (Exception ignored) {}
    }

    public static void connectToDirectWifi(Context ctx, String ssid, String password, ConnectCallback callback) {
        disconnectDirectWifi(ctx);
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            callback.onFailed("ConnectivityManager unavailable");
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiNetworkSpecifier.Builder builder = new WifiNetworkSpecifier.Builder().setSsid(ssid);
            if (password != null && !password.isEmpty()) {
                builder.setWpa2Passphrase(password);
            }
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(builder.build())
                    .build();

            activeNetworkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    cm.bindProcessToNetwork(network);
                    new Handler(Looper.getMainLooper()).postDelayed(() -> callback.onConnected(network), 600);
                }

                @Override
                public void onUnavailable() {
                    callback.onFailed("Direct Wi-Fi rejected or timed out");
                }
            };
            cm.requestNetwork(request, activeNetworkCallback);
        } else {
            callback.onConnected(null);
        }
    }

    public static void disconnectDirectWifi(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.bindProcessToNetwork(null);
                if (activeNetworkCallback != null) {
                    cm.unregisterNetworkCallback(activeNetworkCallback);
                    activeNetworkCallback = null;
                }
            }
        } catch (Exception ignored) {}
    }
}
