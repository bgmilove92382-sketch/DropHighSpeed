package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Locale;

public class SendActivity extends AppCompatActivity {

    private final boolean[] radarRunning = {true};
    private String detectedIp = null;
    private String detectedDeviceName = "Receiver";
    private ServerSocket twoWayReceiverSocket;
    private WifiManager.LocalOnlyHotspotReservation hotspotReservation;

    private TextView tvSendHeader, tvSelectedCount, tvRadarStatus, tvDeviceAvatar, tvDetectedName, tvDetectedSub;
    private TextView tvConnectedAvatar, tvConnectedDevice, tvSendFile, tvSendSpeed;
    private LinearLayout scanSectionBox, nearbyDeviceCard, sendProgressBox;
    private ProgressBar progressSend;

    private final ActivityResultLauncher<ScanOptions> qrLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    String scanned = result.getContents().trim();
                    if (scanned.startsWith("DROPHS://")) {
                        String payload = scanned.replace("DROPHS://", "");
                        String[] parts = payload.split("\\|");
                        String qrIp = parts[0].split(":")[0];

                        if (qrIp.startsWith("127.") || qrIp.equals("0.0.0.0")) {
                            Toast.makeText(this, "PC Wi-Fi is not connected! Connect PC to Phone Hotspot first.", Toast.LENGTH_LONG).show();
                            return;
                        }

                        if (parts.length >= 3 && !parts[1].isEmpty()) {
                            String ssid = parts[1];
                            String pass = parts[2];
                            tvRadarStatus.setText("Connecting to Direct Wi-Fi: " + ssid + "...");
                            AutoHotspotManager.connectToDirectWifi(this, ssid, pass, qrIp, new AutoHotspotManager.ConnectCallback() {
                                @Override
                                public void onConnected(android.net.Network network, String hostIp) {
                                    runOnUiThread(() -> {
                                        onDeviceConnectedUI(ssid, hostIp);
                                        sendTwoWayPairHandshake(hostIp);
                                        startTransfer(hostIp);
                                    });
                                }

                                @Override
                                public void onFailed(String reason) {
                                    runOnUiThread(() -> {
                                        tvRadarStatus.setText("⚠️ Connection failed: " + reason);
                                        Toast.makeText(SendActivity.this, reason, Toast.LENGTH_LONG).show();
                                    });
                                }
                            });
                        } else {
                            onDeviceConnectedUI("PC / Receiver", qrIp);
                            sendTwoWayPairHandshake(qrIp);
                            startTransfer(qrIp);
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

        startTwoWayBackgroundReceiver();

        List<Uri> uris = SelectionStore.getSelectedUris();
        tvSelectedCount.setText(uris.isEmpty() ? "Connect first, then select files anytime" : uris.size() + " item(s) ready to send");

        Button btnStartPcHotspot = new Button(this);
        btnStartPcHotspot.setText("📡 START HOTSPOT FOR PC CONNECT");
        btnStartPcHotspot.setBackgroundResource(R.drawable.bg_btn_cyan);
        btnStartPcHotspot.setTextColor(0xFF00E5FF);
        btnStartPcHotspot.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (50 * getResources().getDisplayMetrics().density));
        lp.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        btnStartPcHotspot.setLayoutParams(lp);
        scanSectionBox.addView(btnStartPcHotspot);

        btnStartPcHotspot.setOnClickListener(v -> startNativeDirectHotspot(btnStartPcHotspot));

        btnSendMore.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        });

        btnDisconnectSession.setOnClickListener(v -> {
            SelectionStore.clearSession();
            if (hotspotReservation != null) {
                try { hotspotReservation.close(); } catch (Exception ignored) {}
                hotspotReservation = null;
            }
            AutoHotspotManager.disconnectDirectWifi(this);
            finish();
        });

        if (SelectionStore.activeTargetIp != null) {
            onDeviceConnectedUI(SelectionStore.activeTargetName != null ? SelectionStore.activeTargetName : "Receiver", SelectionStore.activeTargetIp);
            sendTwoWayPairHandshake(SelectionStore.activeTargetIp);
            if (!uris.isEmpty()) {
                startTransfer(SelectionStore.activeTargetIp);
            }
            return;
        }

        nearbyDeviceCard.setOnClickListener(v -> {
            if (detectedIp != null) {
                onDeviceConnectedUI(detectedDeviceName, detectedIp);
                sendTwoWayPairHandshake(detectedIp);
                startTransfer(detectedIp);
            }
        });

        btnScanQr.setOnClickListener(v -> {
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan PC or Receiver QR Code");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrLauncher.launch(options);
        });

        String myIp = NetworkHelper.getLocalIpAddress();
        String myName = NetworkHelper.getDeviceName();

        TransferEngine.startUdpListener(radarRunning, (deviceName, ipAddress, bandInfo) ->
                runOnUiThread(() -> {
                    if (ipAddress.equals(myIp) || ipAddress.startsWith("127.") || deviceName.equals(myName)) {
                        return;
                    }
                    detectedIp = ipAddress;
                    detectedDeviceName = deviceName;
                    tvRadarStatus.setText("1 Nearby Device Found");
                    tvDeviceAvatar.setText(getInitials(deviceName));
                    tvDetectedName.setText(deviceName);
                    tvDetectedSub.setText("Tap to Connect Two-Way");
                    nearbyDeviceCard.setVisibility(View.VISIBLE);
                })
        );
    }

    private void startNativeDirectHotspot(Button btn) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            openHotspotFallback();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            openHotspotFallback();
            return;
        }
        tvRadarStatus.setText("Starting Direct Hotspot for PC...");
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) {
                openHotspotFallback();
                return;
            }
            wm.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                public void onStarted(WifiManager.LocalOnlyHotspotReservation reservation) {
                    super.onStarted(reservation);
                    hotspotReservation = reservation;
                    String ssid = "AndroidShare";
                    String pass = "";
                    if (reservation.getWifiConfiguration() != null) {
                        ssid = reservation.getWifiConfiguration().SSID;
                        pass = reservation.getWifiConfiguration().preSharedKey;
                    }
                    final String finalSsid = ssid;
                    final String finalPass = pass;
                    runOnUiThread(() -> {
                        tvRadarStatus.setText("📶 Connect PC Wi-Fi to:\nName: " + finalSsid + "   |   Pass: " + finalPass);
                        btn.setText("✅ Hotspot Active: " + finalSsid);
                    });
                }

                @Override
                public void onFailed(int reason) {
                    super.onFailed(reason);
                    runOnUiThread(() -> openHotspotFallback());
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (Exception e) {
            openHotspotFallback();
        }
    }

    private void openHotspotFallback() {
        tvRadarStatus.setText("⚠️ Turn ON Personal Hotspot & connect PC Wi-Fi");
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setComponent(new ComponentName("com.android.settings", "com.android.settings.TetherSettings"));
            startActivity(intent);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private void sendTwoWayPairHandshake(String targetIp) {
        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(targetIp, TransferEngine.TCP_PORT), 4000);
                DataOutputStream dos = new DataOutputStream(s.getOutputStream());
                DataInputStream dis = new DataInputStream(s.getInputStream());
                dos.writeInt(0);
                dos.writeUTF(NetworkHelper.getDeviceName());
                dos.flush();
                s.setSoTimeout(3000);
                dis.readBoolean();
            } catch (Exception ignored) {}
        }).start();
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
                    tvSendFile.setText("✅ Received " + totalFiles + " file(s) from PC!");
                    tvSendSpeed.setText("Saved in: Download/DropHighSpeed");
                    Toast.makeText(SendActivity.this, "Received " + totalFiles + " file(s)!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {}
        });
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "PC";
        String clean = name.trim().replaceAll("[^A-Za-z0-9 ]", "");
        String[] words = clean.split("\\s+");
        if (words.length >= 2 && !words[0].isEmpty() && !words[1].isEmpty()) {
            return ("" + words[0].charAt(0) + words[1].charAt(0)).toUpperCase(Locale.US);
        }
        return clean.length() >= 2 ? clean.substring(0, 2).toUpperCase(Locale.US) : clean.toUpperCase(Locale.US);
    }

    private void onDeviceConnectedUI(String deviceLabel, String ip) {
        SelectionStore.activeTargetIp = ip;
        SelectionStore.activeTargetName = deviceLabel;
        scanSectionBox.setVisibility(View.GONE);
        tvSendHeader.setText("Connected (Two-Way)");
        sendProgressBox.setVisibility(View.VISIBLE);
        tvConnectedAvatar.setText(getInitials(deviceLabel));
        tvConnectedDevice.setText("🔗 Connected: " + deviceLabel);
    }

    private void startTransfer(String targetIp) {
        List<Uri> uris = SelectionStore.getSelectedUris();
        if (uris.isEmpty()) {
            tvSendFile.setText("Connected • Tap 'Send More Files' or Receive from PC");
            return;
        }
        sendProgressBox.setVisibility(View.VISIBLE);
        progressSend.setProgress(0);

        TransferEngine.sendFiles(this, targetIp, uris, new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    tvSendFile.setText("⬆ Sending [" + fileIndex + "/" + totalFiles + "] " + fileName);
                    progressSend.setProgress(percent);
                    tvSendSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    progressSend.setProgress(100);
                    tvSendFile.setText("✅ Sent " + totalFiles + " file(s)!");
                    tvSelectedCount.setText("Connected • Send More or Receive anytime");
                    SelectionStore.clear();
                    Toast.makeText(SendActivity.this, "Transfer Complete!", Toast.LENGTH_SHORT).show();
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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        radarRunning[0] = false;
        if (hotspotReservation != null) {
            try { hotspotReservation.close(); } catch (Exception ignored) {}
        }
        try {
            if (twoWayReceiverSocket != null && !twoWayReceiverSocket.isClosed()) twoWayReceiverSocket.close();
        } catch (Exception ignored) {}
    }
}
