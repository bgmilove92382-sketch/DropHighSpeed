package com.ninjamaxyt.drophighspeed;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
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
import java.util.List;
import java.util.Locale;

public class SendActivity extends AppCompatActivity {

    private final boolean[] radarRunning = {true};
    private String detectedIp = null;
    private String detectedDeviceName = "Receiver";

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

                        if (parts.length >= 3 && !parts[1].isEmpty()) {
                            String ssid = parts[1];
                            String pass = parts[2];
                            tvRadarStatus.setText("Connecting to Direct Wi-Fi: " + ssid + "...");
                            AutoHotspotManager.connectToDirectWifi(this, ssid, pass, qrIp, new AutoHotspotManager.ConnectCallback() {
                                @Override
                                public void onConnected(android.net.Network network, String hostIp) {
                                    runOnUiThread(() -> {
                                        onDeviceConnectedUI(ssid, hostIp);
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
                            onDeviceConnectedUI(detectedDeviceName, qrIp);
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

        List<Uri> uris = SelectionStore.getSelectedUris();
        tvSelectedCount.setText(uris.size() + " item(s) ready to send");

        btnSendMore.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        });

        btnDisconnectSession.setOnClickListener(v -> {
            SelectionStore.clearSession();
            AutoHotspotManager.disconnectDirectWifi(this);
            finish();
        });

        // If already connected from previous batch, send immediately without re-scanning
        if (SelectionStore.activeTargetIp != null) {
            onDeviceConnectedUI(SelectionStore.activeTargetName != null ? SelectionStore.activeTargetName : "Receiver", SelectionStore.activeTargetIp);
            if (!uris.isEmpty()) {
                startTransfer(SelectionStore.activeTargetIp);
            }
            return;
        }

        nearbyDeviceCard.setOnClickListener(v -> {
            if (detectedIp != null) {
                onDeviceConnectedUI(detectedDeviceName, detectedIp);
                startTransfer(detectedIp);
            }
        });

        btnScanQr.setOnClickListener(v -> {
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan Receiver's QR Code");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrLauncher.launch(options);
        });

        TransferEngine.startUdpListener(radarRunning, (deviceName, ipAddress, bandInfo) ->
                runOnUiThread(() -> {
                    detectedIp = ipAddress;
                    detectedDeviceName = deviceName;
                    tvRadarStatus.setText("1 Nearby Device Found");
                    tvDeviceAvatar.setText(getInitials(deviceName));
                    tvDetectedName.setText(deviceName);
                    tvDetectedSub.setText("Nearby Device • Tap to Send");
                    nearbyDeviceCard.setVisibility(View.VISIBLE);
                })
        );
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "DV";
        String clean = name.trim().replaceAll("[^A-Za-z0-9 ]", "");
        String[] words = clean.split("\\s+");
        if (words.length >= 2 && !words[0].isEmpty() && !words[1].isEmpty()) {
            return ("" + words[0].charAt(0) + words[1].charAt(0)).toUpperCase(Locale.US);
        }
        return clean.length() >= 2 ? clean.substring(0, 2).toUpperCase(Locale.US) : clean.toUpperCase(Locale.US);
    }

    private void onDeviceConnectedUI(String deviceLabel, String ip) {
        radarRunning[0] = false;
        SelectionStore.activeTargetIp = ip;
        SelectionStore.activeTargetName = deviceLabel;
        scanSectionBox.setVisibility(View.GONE);
        tvSendHeader.setText("Connected");
        sendProgressBox.setVisibility(View.VISIBLE);
        tvConnectedAvatar.setText(getInitials(deviceLabel));
        tvConnectedDevice.setText("🔗 Connected to " + deviceLabel);
    }

    private void startTransfer(String targetIp) {
        List<Uri> uris = SelectionStore.getSelectedUris();
        if (uris.isEmpty()) {
            tvSendFile.setText("Ready for next files");
            return;
        }
        sendProgressBox.setVisibility(View.VISIBLE);
        progressSend.setProgress(0);

        TransferEngine.sendFiles(this, targetIp, uris, new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    tvSendFile.setText("[" + fileIndex + "/" + totalFiles + "] " + fileName);
                    progressSend.setProgress(percent);
                    tvSendSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    progressSend.setProgress(100);
                    tvSendFile.setText("✅ Sent " + totalFiles + " file(s)!");
                    tvSelectedCount.setText("Connected • Tap 'Send More Files' to add more");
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
    }
}
