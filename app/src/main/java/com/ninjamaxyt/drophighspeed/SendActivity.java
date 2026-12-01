package com.ninjamaxyt.drophighspeed;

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

    private TextView tvSelectedCount, tvRadarStatus, tvSendFile, tvSendSpeed;
    private Button btnDetectedDevice;
    private LinearLayout sendProgressBox;
    private ProgressBar progressSend;

    private final ActivityResultLauncher<ScanOptions> qrLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    String scanned = result.getContents().trim();
                    if (scanned.startsWith("DROPHS://")) {
                        String payload = scanned.replace("DROPHS://", "");
                        String[] parts = payload.split("\\|");
                        String ip = parts[0].split(":")[0];

                        if (parts.length >= 3 && !parts[1].isEmpty()) {
                            String ssid = parts[1];
                            String pass = parts[2];
                            tvRadarStatus.setText("Auto-connecting to Direct Wi-Fi: " + ssid + "...");
                            AutoHotspotManager.connectToDirectWifi(this, ssid, pass, new AutoHotspotManager.ConnectCallback() {
                                @Override
                                public void onConnected(android.net.Network network) {
                                    runOnUiThread(() -> {
                                        tvRadarStatus.setText("✅ Connected to " + ssid);
                                        startTransfer(ip);
                                    });
                                }

                                @Override
                                public void onFailed(String reason) {
                                    runOnUiThread(() -> {
                                        tvRadarStatus.setText("⚠️ Direct connect fallback: " + reason);
                                        startTransfer(ip);
                                    });
                                }
                            });
                        } else {
                            startTransfer(ip);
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

        tvSelectedCount = findViewById(R.id.tvSelectedCount);
        tvRadarStatus = findViewById(R.id.tvRadarStatus);
        btnDetectedDevice = findViewById(R.id.btnDetectedDevice);
        sendProgressBox = findViewById(R.id.sendProgressBox);
        tvSendFile = findViewById(R.id.tvSendFile);
        progressSend = findViewById(R.id.progressSend);
        tvSendSpeed = findViewById(R.id.tvSendSpeed);
        Button btnScanQr = findViewById(R.id.btnScanQr);

        List<Uri> uris = SelectionStore.getSelectedUris();
        tvSelectedCount.setText(uris.size() + " item(s) ready to send");

        btnDetectedDevice.setOnClickListener(v -> {
            if (detectedIp != null) startTransfer(detectedIp);
        });

        btnScanQr.setOnClickListener(v -> {
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan Receiver's QR Code (Auto-Connects Direct Wi-Fi)");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrLauncher.launch(options);
        });

        TransferEngine.startUdpListener(radarRunning, (deviceName, ipAddress, bandInfo) ->
                runOnUiThread(() -> {
                    detectedIp = ipAddress;
                    tvRadarStatus.setText("Found: " + deviceName + "\n" + bandInfo);
                    btnDetectedDevice.setText("TAP TO SEND TO " + deviceName.toUpperCase());
                    btnDetectedDevice.setVisibility(View.VISIBLE);
                })
        );
    }

    private void startTransfer(String targetIp) {
        List<Uri> uris = SelectionStore.getSelectedUris();
        if (uris.isEmpty()) {
            Toast.makeText(this, "No items selected!", Toast.LENGTH_SHORT).show();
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
                    SelectionStore.clear();
                    Toast.makeText(SendActivity.this, "Transfer Complete!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    tvSendFile.setText("❌ " + message);
                    Toast.makeText(SendActivity.this, message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        radarRunning[0] = false;
        AutoHotspotManager.disconnectDirectWifi(this);
    }
}
