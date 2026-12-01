package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.core.content.ContextCompat;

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

    public static void startLocalHotspot(Context ctx, HotspotCallback callback) {
        stopLocalHotspot();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            callback.onHotspotFailed("Auto-Hotspot requires Android 8+");
            return;
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            callback.onHotspotFailed("Location permission required for Auto-Hotspot");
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
                    String ssid = "";
                    String pass = "";
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && res.getSoftApConfiguration() != null) {
                        ssid = res.getSoftApConfiguration().getSsid();
                        pass = res.getSoftApConfiguration().getPassphrase();
                    } else if (res.getWifiConfiguration() != null) {
                        WifiConfiguration cfg = res.getWifiConfiguration();
                        ssid = cfg.SSID;
                        pass = cfg.preSharedKey;
                    }
                    String finalSsid = ssid != null ? ssid : "DropHS_Direct";
                    String finalPass = pass != null ? pass : "";
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        String ip = NetworkHelper.getLocalIpAddress(ctx);
                        if ("0.0.0.0".equals(ip)) ip = "192.168.43.1";
                        callback.onHotspotStarted(finalSsid, finalPass, ip);
                    }, 900);
                }

                @Override
                public void onStopped() {
                    reservation = null;
                }

                @Override
                public void onFailed(int reason) {
                    callback.onHotspotFailed("System Hotspot busy (Code " + reason + ")");
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (Exception e) {
            callback.onHotspotFailed(e.getMessage());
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
                    callback.onFailed("Direct Wi-Fi connection rejected or timed out");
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
