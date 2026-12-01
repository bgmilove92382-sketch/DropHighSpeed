package com.ninjamaxyt.drophighspeed;

import android.content.ClipData;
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
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SendActivity extends AppCompatActivity {

    private final List<Uri> selectedUris = new ArrayList<>();
    private final boolean[] radarRunning = {true};
    private String detectedIp = null;

    private TextView tvSelectedCount, tvRadarStatus, tvSendFile, tvSendSpeed;
    private Button btnDetectedDevice;
    private LinearLayout sendProgressBox;
    private ProgressBar progressSend;

    private final ActivityResultLauncher<Intent> filePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    selectedUris.clear();
                    Intent data = result.getData();
                    if (data.getClipData() != null) {
                        ClipData clip = data.getClipData();
                        for (int i = 0; i < clip.getItemCount(); i++) {
                            selectedUris.add(clip.getItemAt(i).getUri());
                        }
                    } else if (data.getData() != null) {
                        selectedUris.add(data.getData());
                    }
                    tvSelectedCount.setText(selectedUris.size() + " file(s) ready to send");
                }
            });

    private final ActivityResultLauncher<ScanOptions> qrLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    String scanned = result.getContents().trim();
                    if (scanned.startsWith("DROPHS://")) {
                        String ip = scanned.replace("DROPHS://", "").split(":")[0];
                        startTransfer(ip);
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

        Button btnPickFiles = findViewById(R.id.btnPickFiles);
        Button btnScanQr = findViewById(R.id.btnScanQr);

        btnPickFiles.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            filePickerLauncher.launch(Intent.createChooser(intent, "Select Files"));
        });

        btnDetectedDevice.setOnClickListener(v -> {
            if (detectedIp != null) startTransfer(detectedIp);
        });

        btnScanQr.setOnClickListener(v -> {
            if (selectedUris.isEmpty()) {
                Toast.makeText(this, "Select files first!", Toast.LENGTH_SHORT).show();
                return;
            }
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan Receiver's QR Code");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrLauncher.launch(options);
        });

        TransferEngine.startUdpListener(radarRunning, (deviceName, ipAddress, bandInfo) ->
                runOnUiThread(() -> {
                    detectedIp = ipAddress;
                    tvRadarStatus.setText("Found: " + deviceName + " (" + bandInfo + ")");
                    btnDetectedDevice.setText("SEND TO " + deviceName.toUpperCase());
                    btnDetectedDevice.setVisibility(View.VISIBLE);
                })
        );
    }

    private void startTransfer(String targetIp) {
        if (selectedUris.isEmpty()) {
            Toast.makeText(this, "Please select files first!", Toast.LENGTH_SHORT).show();
            return;
        }
        sendProgressBox.setVisibility(View.VISIBLE);
        progressSend.setProgress(0);

        TransferEngine.sendFiles(this, targetIp, selectedUris, new TransferEngine.TransferCallback() {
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
    }
}
