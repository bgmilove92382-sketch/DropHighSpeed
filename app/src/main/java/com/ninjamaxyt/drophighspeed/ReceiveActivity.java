package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.zxing.BarcodeFormat;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ReceiveActivity extends AppCompatActivity {

    private final boolean[] beaconRunning = {true};
    private ServerSocket serverSocket;

    private TextView tvReceiveBand, tvReceiveIp, tvReceiveStatus, tvReceiveSpeed;
    private ImageView ivQrCode;
    private ProgressBar progressReceive;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_receive);

        tvReceiveBand = findViewById(R.id.tvReceiveBand);
        tvReceiveIp = findViewById(R.id.tvReceiveIp);
        tvReceiveStatus = findViewById(R.id.tvReceiveStatus);
        tvReceiveSpeed = findViewById(R.id.tvReceiveSpeed);
        ivQrCode = findViewById(R.id.ivQrCode);
        progressReceive = findViewById(R.id.progressReceive);

        ensureNearbyPermissions();

        if (NetworkHelper.isConnectedToExternalWifi(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Wi-Fi Already Connected")
                    .setMessage("Your phone is connected to another Wi-Fi. Turn OFF Wi-Fi so Drop High Speed can create a Direct High-Speed Hotspot for the 3rd device?")
                    .setPositiveButton("Disconnect Wi-Fi", (d, w) -> {
                        startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                    })
                    .setNegativeButton("Keep LAN", (d, w) -> initHotspotAndQr())
                    .show();
        } else {
            initHotspotAndQr();
        }

        TransferEngine.startUdpBeacon(this, beaconRunning);

        serverSocket = TransferEngine.startReceiverServer(new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    tvReceiveStatus.setText("Receiving [" + fileIndex + "/" + totalFiles + "]: " + fileName);
                    progressReceive.setProgress(percent);
                    tvReceiveSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    progressReceive.setProgress(100);
                    tvReceiveStatus.setText("✅ Received " + totalFiles + " file(s)!");
                    tvReceiveSpeed.setText("Saved in: Download/DropHighSpeed");
                    Toast.makeText(ReceiveActivity.this, "All files received!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> tvReceiveStatus.setText("⚠️ " + message));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ivQrCode.getDrawable() == null) {
            initHotspotAndQr();
        }
    }

    private void ensureNearbyPermissions() {
        List<String> perms = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, "android.permission.NEARBY_WIFI_DEVICES") != PackageManager.PERMISSION_GRANTED) {
            perms.add("android.permission.NEARBY_WIFI_DEVICES");
        }
        if (!perms.isEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 301);
        }
    }

    private void initHotspotAndQr() {
        final String fallbackIp = AutoHotspotManager.detectHotspotIp();
        final String band = NetworkHelper.getWifiBandInfo(this);
        tvReceiveBand.setText("Starting Direct Hotspot...");
        tvReceiveIp.setText("Visible on Radar • Or Scan QR");
        generateQr("DROPHS://" + fallbackIp + ":8888");

        AutoHotspotManager.startLocalHotspot(this, new AutoHotspotManager.HotspotCallback() {
            @Override
            public void onHotspotStarted(String ssid, String password, String ipAddress) {
                tvReceiveBand.setText("⚡ Direct Wi-Fi Active: " + ssid);
                tvReceiveIp.setText("Auto-Connect QR Ready • Scan from Sender");
                generateQr("DROPHS://" + ipAddress + ":8888|" + ssid + "|" + password);
            }

            @Override
            public void onHotspotFailed(String reason) {
                String ip = AutoHotspotManager.detectHotspotIp();
                tvReceiveBand.setText(band);
                tvReceiveIp.setText("Visible on Radar • Or Scan QR");
                generateQr("DROPHS://" + ip + ":8888");
            }
        });
    }

    private void generateQr(String content) {
        try {
            BarcodeEncoder encoder = new BarcodeEncoder();
            Bitmap bitmap = encoder.encodeBitmap(content, BarcodeFormat.QR_CODE, 520, 520);
            ivQrCode.setImageBitmap(bitmap);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        beaconRunning[0] = false;
        AutoHotspotManager.stopLocalHotspot();
        try {
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
        } catch (Exception ignored) {}
    }
}
