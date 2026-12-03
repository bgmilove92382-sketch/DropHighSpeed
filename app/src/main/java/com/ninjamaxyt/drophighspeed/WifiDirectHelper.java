package com.ninjamaxyt.drophighspeed;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.NetworkInfo;
import android.net.wifi.WpsInfo;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;

public class WifiDirectHelper {

    public interface P2pEvents {
        void onPeersUpdated(List<WifiP2pDevice> peers);
        void onGroupCredentialsReady(String ssid, String passphrase, String ownerIp);
        void onConnected(boolean isGroupOwner, String groupOwnerIp);
        void onDisconnected();
    }

    private final Context context;
    private final WifiP2pManager manager;
    private final WifiP2pManager.Channel channel;
    private final P2pEvents listener;
    private BroadcastReceiver receiver;

    public WifiDirectHelper(Context ctx, P2pEvents listener) {
        this.context = ctx.getApplicationContext();
        this.listener = listener;
        this.manager = (WifiP2pManager) context.getSystemService(Context.WIFI_P2P_SERVICE);
        this.channel = manager != null ? manager.initialize(context, Looper.getMainLooper(), null) : null;
    }

    public void register() {
        if (manager == null || channel == null) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);

        receiver = new BroadcastReceiver() {
            @SuppressLint("MissingPermission")
            @Override
            public void onReceive(Context c, Intent intent) {
                String action = intent.getAction();
                if (WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(action)) {
                    manager.requestPeers(channel, (WifiP2pDeviceList peers) -> {
                        if (listener != null) {
                            listener.onPeersUpdated(new ArrayList<>(peers.getDeviceList()));
                        }
                    });
                } else if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
                    NetworkInfo netInfo = intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO);
                    if (netInfo != null && netInfo.isConnected()) {
                        manager.requestConnectionInfo(channel, (WifiP2pInfo info) -> {
                            if (info != null && info.groupFormed && info.groupOwnerAddress != null) {
                                String ownerIp = info.groupOwnerAddress.getHostAddress();
                                if (listener != null) {
                                    listener.onConnected(info.isGroupOwner, ownerIp != null ? ownerIp : "192.168.49.1");
                                }
                            }
                        });
                        manager.requestGroupInfo(channel, (WifiP2pGroup group) -> {
                            if (group != null && listener != null) {
                                listener.onGroupCredentialsReady(
                                        group.getNetworkName(),
                                        group.getPassphrase(),
                                        "192.168.49.1"
                                );
                            }
                        });
                    } else {
                        if (listener != null) listener.onDisconnected();
                    }
                }
            }
        };

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    @SuppressLint("MissingPermission")
    public void startDiscovery() {
        if (manager == null || channel == null) return;
        manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override public void onSuccess() {}
            @Override public void onFailure(int reason) {}
        });
    }

    @SuppressLint("MissingPermission")
    public void createReceiverGroup() {
        if (manager == null || channel == null) return;
        manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
            @Override public void onSuccess() { doCreateGroup(); }
            @Override public void onFailure(int reason) { doCreateGroup(); }
        });
    }

    @SuppressLint("MissingPermission")
    private void doCreateGroup() {
        manager.createGroup(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                manager.requestGroupInfo(channel, group -> {
                    if (group != null && listener != null) {
                        listener.onGroupCredentialsReady(group.getNetworkName(), group.getPassphrase(), "192.168.49.1");
                    }
                });
            }
            @Override public void onFailure(int reason) {}
        });
    }

    @SuppressLint("MissingPermission")
    public void connectToPeer(String deviceAddress) {
        if (manager == null || channel == null) return;
        WifiP2pConfig config = new WifiP2pConfig();
        config.deviceAddress = deviceAddress;
        config.wps.setup = WpsInfo.PBC;
        config.groupOwnerIntent = 0; // Prefer Receiver to stay Group Owner (192.168.49.1)
        manager.connect(channel, config, new WifiP2pManager.ActionListener() {
            @Override public void onSuccess() {}
            @Override public void onFailure(int reason) {}
        });
    }

    @SuppressLint("MissingPermission")
    public void cleanup(boolean removeGroup) {
        try {
            if (receiver != null) {
                context.unregisterReceiver(receiver);
                receiver = null;
            }
        } catch (Exception ignored) {}
        if (removeGroup && manager != null && channel != null) {
            try {
                manager.removeGroup(channel, null);
            } catch (Exception ignored) {}
        }
    }
}
