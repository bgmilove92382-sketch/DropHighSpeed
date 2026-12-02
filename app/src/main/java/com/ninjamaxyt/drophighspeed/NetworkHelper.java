package com.ninjamaxyt.drophighspeed;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.List;

public class NetworkHelper {

    public static String getDeviceName() {
        String manufacturer = Build.MANUFACTURER;
        String model = Build.MODEL;
        if (model.toLowerCase().startsWith(manufacturer.toLowerCase())) {
            return capitalize(model);
        } else {
            return capitalize(manufacturer) + " " + model;
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.length() == 0) return "";
        char first = s.charAt(0);
        return Character.isUpperCase(first) ? s : Character.toUpperCase(first) + s.substring(1);
    }

    public static boolean isPersonalHotspotOn(Context context) {
        try {
            WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                Method method = wm.getClass().getDeclaredMethod("isWifiApEnabled");
                method.setAccessible(true);
                Object res = method.invoke(wm);
                if (res instanceof Boolean && (Boolean) res) {
                    return true;
                }
            }
        } catch (Exception ignored) {}

        // Fallback check via network interfaces (ap0 / swlan0 / wlan1) when Wi-Fi is off
        try {
            if (!isWifiEnabled(context)) {
                for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!nif.isUp() || nif.isLoopback()) continue;
                    String name = nif.getName().toLowerCase();
                    if (name.contains("ap") || name.contains("swlan") || name.contains("wlan1")) {
                        for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                            if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static boolean isWifiEnabled(Context context) {
        try {
            WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return wm != null && wm.isWifiEnabled();
        } catch (Exception ignored) {}
        return false;
    }

    public static boolean isConnectedToExternalWifi(Context context) {
        try {
            WifiManager wifiManager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                WifiInfo info = wifiManager.getConnectionInfo();
                if (info != null && info.getNetworkId() != -1) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static String getLocalIpAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                String name = intf.getName().toLowerCase();
                if (name.contains("wlan") || name.contains("ap") || name.contains("swlan")) {
                    List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                    for (InetAddress addr : addrs) {
                        if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                            String ip = addr.getHostAddress();
                            if (ip != null && !ip.startsWith("192.0.0.")) return ip;
                        }
                    }
                }
            }
            for (NetworkInterface intf : interfaces) {
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        String ip = addr.getHostAddress();
                        if (ip != null && !ip.startsWith("192.0.0.")) return ip;
                    }
                }
            }
        } catch (Exception ignored) {}
        return "0.0.0.0";
    }

    public static String getWifiBandInfo(Context context) {
        try {
            if (isPersonalHotspotOn(context)) {
                return "⚠️ Personal Hotspot is ON";
            }
            WifiManager wifiManager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                WifiInfo info = wifiManager.getConnectionInfo();
                if (info != null && info.getNetworkId() != -1) {
                    int freq = info.getFrequency();
                    int speed = info.getLinkSpeed();
                    if (freq >= 4900 && freq <= 5900) {
                        return "⚡ 5 GHz Band (" + speed + " Mbps)";
                    } else if (freq >= 2400 && freq <= 2500) {
                        return "📶 2.4 GHz Band (" + speed + " Mbps)";
                    }
                }
                return "✅ Wi-Fi Ready for Direct Connect";
            }
        } catch (Exception ignored) {}
        return "⚠️ Turn ON Wi-Fi";
    }
}
