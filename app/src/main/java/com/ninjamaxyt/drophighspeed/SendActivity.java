package com.ninjamaxyt.drophighspeed;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.net.wifi.p2p.WifiP2pDevice;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SendActivity extends AppCompatActivity {

    private WifiDirectHelper p2pHelper;
    private WifiP2pDevice discoveredPeer = null;
    private volatile boolean radarActive = true;
    private ServerSocket twoWayReceiverSocket;

    private TextView tvSendHeader, tvSelectedCount, tvRadarStatus, tvDeviceAvatar, tvDetectedName, tvDetectedSub;
    private TextView tvConnectedAvatar, tvConnectedDevice, tvSendFile, tvSendSpeed;
    private LinearLayout scanSectionBox, nearbyDeviceCard, sendProgressBox;
    private ProgressBar progressSend;
    private Button btnViewQueue;
    private final List<Uri> customSendQueue = new ArrayList<>();

    private final ActivityResultLauncher<ScanOptions> qrLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    String scanned = result.getContents().trim();
                    if (scanned.startsWith("DROPHS_P2P://") || scanned.startsWith("DROPHS://")) {
                        String clean = scanned.replace("DROPHS_P2P://", "").replace("DROPHS://", "");
                        String[] parts = clean.split("\\|");
                        String hostIp = parts[0].split(":")[0];
                        if (hostIp.isEmpty() || hostIp.startsWith("127.")) hostIp = "192.168.49.1";

                        if (parts.length >= 3 && !parts[1].isEmpty()) {
                            String ssid = parts[1];
                            String pass = parts[2];
                            final String targetIp = hostIp;
                            tvRadarStatus.setText("Connecting via QR to: " + ssid + "...");
                            AutoHotspotManager.connectToDirectWifi(this, ssid, pass, targetIp, new AutoHotspotManager.ConnectCallback() {
                                @Override
                                public void onConnected(android.net.Network network, String ip) {
                                    runOnUiThread(() -> handleConnectedToReceiver(ssid, ip));
                                }

                                @Override
                                public void onFailed(String reason) {
                                    runOnUiThread(() -> {
                                        Toast.makeText(SendActivity.this, "QR Connect: " + reason, Toast.LENGTH_LONG).show();
                                        tvRadarStatus.setText("⚠️ " + reason);
                                    });
                                }
                            });
                        } else {
                            handleConnectedToReceiver("Receiver Phone", hostIp);
                        }
                    } else {
                        Toast.makeText(this, "Invalid Drop High Speed QR", Toast.LENGTH_SHORT).show();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_send);

        tvSendHeader = findViewById(R.id.tvSendHeader);
        tvSelectedCount = findViewById(R.id.tvSelectedCount);
        tvRadarStatus = findViewById(R.id.tvRadarStatus);
        nearbyDeviceCard = findViewById(R.id.nearbyDeviceCard);
        tvDeviceAvatar = findViewById(R.id.tvDeviceAvatar);
        tvDetectedName = findViewById(R.id.tvDetectedName);
        tvDetectedSub = findViewById(R.id.tvDetectedSub);
        scanSectionBox = findViewById(R.id.scanSectionBox);
        sendProgressBox = findViewById(R.id.sendProgressBox);
        tvConnectedAvatar = findViewById(R.id.tvConnectedAvatar);
        tvConnectedDevice = findViewById(R.id.tvConnectedDevice);
        tvSendFile = findViewById(R.id.tvSendFile);
        progressSend = findViewById(R.id.progressSend);
        tvSendSpeed = findViewById(R.id.tvSendSpeed);
        Button btnScanQr = findViewById(R.id.btnScanQr);
        Button btnSendMore = findViewById(R.id.btnSendMore);
        Button btnDisconnectSession = findViewById(R.id.btnDisconnectSession);

        btnViewQueue = new Button(this);
        btnViewQueue.setBackgroundResource(R.drawable.bg_btn_cyan);
        btnViewQueue.setTextColor(0xFF00E5FF);
        btnViewQueue.setAllCaps(false);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (46 * getResources().getDisplayMetrics().density));
        qlp.bottomMargin = (int) (10 * getResources().getDisplayMetrics().density);
        btnViewQueue.setLayoutParams(qlp);
        ((LinearLayout) tvSelectedCount.getParent()).addView(btnViewQueue, 2);
        updateQueueSummary();

        btnViewQueue.setOnClickListener(v -> showSelectedQueueDialog());

        startTwoWayBackgroundReceiver();

        btnSendMore.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        });

        btnDisconnectSession.setOnClickListener(v -> {
            SelectionStore.clearSession();
            if (p2pHelper != null) p2pHelper.cleanup(true);
            AutoHotspotManager.disconnectDirectWifi(this);
            finish();
        });

        btnScanQr.setOnClickListener(v -> {
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan Receiver's Wi-Fi Direct QR Code");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrLauncher.launch(options);
        });

        nearbyDeviceCard.setOnClickListener(v -> {
            if (discoveredPeer != null) {
                tvRadarStatus.setText("Connecting to " + discoveredPeer.deviceName + "...");
                tvDetectedSub.setText("Accept connection on Receiver if prompted...");
                p2pHelper.connectToPeer(discoveredPeer.deviceAddress);
            }
        });

        p2pHelper = new WifiDirectHelper(this, new WifiDirectHelper.P2pEvents() {
            @Override
            public void onPeersUpdated(List<WifiP2pDevice> peers) {
                runOnUiThread(() -> {
                    if (peers.isEmpty()) {
                        tvRadarStatus.setText("🔍 Searching nearby Wi-Fi Direct phones...");
                        nearbyDeviceCard.setVisibility(View.GONE);
                        return;
                    }
                    WifiP2pDevice target = peers.get(0);
                    discoveredPeer = target;
                    tvRadarStatus.setText("1 Nearby Phone Found (Wi-Fi Direct)");
                    tvDeviceAvatar.setText(getInitials(target.deviceName));
                    tvDetectedName.setText(target.deviceName);
                    tvDetectedSub.setText("Tap to Connect Two-Way");
                    nearbyDeviceCard.setVisibility(View.VISIBLE);
                });
            }

            @Override
            public void onGroupCredentialsReady(String ssid, String passphrase, String ownerIp) {}

            @Override
            public void onConnected(boolean isGroupOwner, String groupOwnerIp) {
                runOnUiThread(() -> {
                    String label = discoveredPeer != null ? discoveredPeer.deviceName : "Connected Phone";
                    handleConnectedToReceiver(label, groupOwnerIp);
                });
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    SelectionStore.activeTargetIp = null;
                    tvSendHeader.setText("Select Receiver");
                });
            }
        });

        p2pHelper.register();

        Handler h = new Handler(Looper.getMainLooper());
        Runnable scanLoop = new Runnable() {
            @Override
            public void run() {
                if (!radarActive) return;
                p2pHelper.startDiscovery();
                h.postDelayed(this, 5000);
            }
        };
        h.post(scanLoop);

        if (SelectionStore.activeTargetIp != null) {
            handleConnectedToReceiver(
                    SelectionStore.activeTargetName != null ? SelectionStore.activeTargetName : "Connected Phone",
                    SelectionStore.activeTargetIp
            );
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateQueueSummary();
        if (!customSendQueue.isEmpty()) { customSendQueue.clear(); customSendQueue.addAll(SelectionStore.getSelectedUris()); customSendQueue.clear(); SelectionStore.clear(); }
        if (SelectionStore.activeTargetIp != null && !customSendQueue.isEmpty()) {
            startTransfer(SelectionStore.activeTargetIp);
        }
    }

    private void updateQueueSummary() {
        if (customSendQueue.isEmpty() && !SelectionStore.getSelectedUris().isEmpty()) { customSendQueue.addAll(SelectionStore.getSelectedUris()); }
        List<Uri> uris = customSendQueue;
        long totalBytes = 0;
        for (Uri u : uris) totalBytes += querySize(this, u);
        tvSelectedCount.setText(uris.isEmpty()
                ? "Connect first, then select files anytime"
                : uris.size() + " file(s) • " + readableSize(totalBytes));
        btnViewQueue.setText("📋 View / Edit Selected Files (" + uris.size() + ")");
    }

    private void showSelectedQueueDialog() {
        List<Uri> list = new ArrayList<>(customSendQueue);
        if (list.isEmpty()) {
            Toast.makeText(this, "No files selected! Tap 'Send More Files' to pick.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Uri u = list.get(i);
            labels[i] = (i + 1) + ". " + queryName(this, u) + " (" + readableSize(querySize(this, u)) + ")";
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Selected Queue (" + list.size() + ") — Tap to remove")
                .setItems(labels, (dialog, which) -> {
                    customSendQueue.remove(which);
                    updateQueueSummary();
                    showSelectedQueueDialog();
                })
                .setNegativeButton("Close", null);

        if (SelectionStore.activeTargetIp != null) {
            b.setPositiveButton("➤ SEND ALL NOW", (d, w) -> startTransfer(SelectionStore.activeTargetIp));
        }
        b.show();
    }

    private void handleConnectedToReceiver(String deviceLabel, String ip) {
        SelectionStore.activeTargetIp = ip;
        SelectionStore.activeTargetName = deviceLabel;
        scanSectionBox.setVisibility(View.GONE);
        tvSendHeader.setText("Connected (Two-Way)");
        sendProgressBox.setVisibility(View.VISIBLE);
        tvConnectedAvatar.setText(getInitials(deviceLabel));
        tvConnectedDevice.setText("🔗 Connected: " + deviceLabel);

        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(ip, TransferEngine.TCP_PORT), 4000);
                DataOutputStream dos = new DataOutputStream(s.getOutputStream());
                DataInputStream dis = new DataInputStream(s.getInputStream());
                dos.writeInt(0);
                dos.writeUTF(NetworkHelper.getDeviceName());
                dos.flush();
                s.setSoTimeout(3000);
                dis.readBoolean();
            } catch (Exception ignored) {}
        }).start();

        if (!customSendQueue.isEmpty()) {
            startTransfer(ip);
        } else {
            tvSendFile.setText("Connected! Tap 'Send More Files' or Receive anytime");
        }
    }

    private void startTwoWayBackgroundReceiver() {
        twoWayReceiverSocket = TransferEngine.startReceiverServer(new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    scanSectionBox.setVisibility(View.GONE);
                    sendProgressBox.setVisibility(View.VISIBLE);
                    tvSendFile.setText("⬇ Receiving [" + fileIndex + "/" + totalFiles + "]: " + fileName);
                    progressSend.setProgress(percent);
                    tvSendSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    if (totalFiles <= 0) return;
                    progressSend.setProgress(100);
                    tvSendFile.setText("✅ Received " + totalFiles + " file(s)!");
                    tvSendSpeed.setText("Saved in: Download/DropHighSpeed");
                    Toast.makeText(SendActivity.this, "Received " + totalFiles + " file(s)!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {}
        });
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "PH";
        String clean = name.trim().replaceAll("[^A-Za-z0-9 ]", "");
        String[] words = clean.split("\\s+");
        if (words.length >= 2 && !words[0].isEmpty() && !words[1].isEmpty()) {
            return ("" + words[0].charAt(0) + words[1].charAt(0)).toUpperCase(Locale.US);
        }
        return clean.length() >= 2 ? clean.substring(0, 2).toUpperCase(Locale.US) : clean.toUpperCase(Locale.US);
    }

    private void startTransfer(String targetIp) {
        if (customSendQueue.isEmpty() && !SelectionStore.getSelectedUris().isEmpty()) { customSendQueue.addAll(SelectionStore.getSelectedUris()); }
        List<Uri> uris = customSendQueue;
        if (uris.isEmpty()) return;

        sendProgressBox.setVisibility(View.VISIBLE);
        progressSend.setProgress(0);

        TransferEngine.sendFiles(this, targetIp, uris, new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    tvSendFile.setText("⬆ Sending [" + fileIndex + "/" + totalFiles + "]: " + fileName);
                    progressSend.setProgress(percent);
                    tvSendSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    progressSend.setProgress(100);
                    tvSendFile.setText("✅ Sent " + totalFiles + " file(s)!");
                    customSendQueue.clear(); SelectionStore.clear();
                    updateQueueSummary();
                    Toast.makeText(SendActivity.this, "All " + totalFiles + " files sent!", Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    tvSendFile.setText("⚠️ " + message);
                    Toast.makeText(SendActivity.this, message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static String queryName(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {}
        String last = uri.getLastPathSegment();
        return last != null ? last : "file";
    }

    private static long querySize(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0) return c.getLong(idx);
            }
        } catch (Exception ignored) {}
        return 0L;
    }

    private static String readableSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        radarActive = false;
        if (p2pHelper != null) p2pHelper.cleanup(false);
        try {
            if (twoWayReceiverSocket != null && !twoWayReceiverSocket.isClosed()) twoWayReceiverSocket.close();
        } catch (Exception ignored) {}
    }
}
