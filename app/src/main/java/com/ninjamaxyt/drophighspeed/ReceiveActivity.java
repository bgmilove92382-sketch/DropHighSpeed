package com.ninjamaxyt.drophighspeed;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.zxing.BarcodeFormat;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.net.ServerSocket;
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

        final String fallbackIp = AutoHotspotManager.detectHotspotIp();
        final String band = NetworkHelper.getWifiBandInfo(this);
        tvReceiveBand.setText("Creating Direct Wi-Fi Hotspot...");
        tvReceiveIp.setText("IP: " + fallbackIp);
        generateQr("DROPHS://" + fallbackIp + ":8888");

        AutoHotspotManager.startLocalHotspot(this, new AutoHotspotManager.HotspotCallback() {
            @Override
            public void onHotspotStarted(String ssid, String password, String ipAddress) {
                tvReceiveBand.setText("Direct Wi-Fi Ready: " + ssid);
                tvReceiveIp.setText("Pass: " + password + " • IP: " + ipAddress);
                generateQr("DROPHS://" + ipAddress + ":8888|" + ssid + "|" + password);
            }

            @Override
            public void onHotspotFailed(String reason) {
                String ip = AutoHotspotManager.detectHotspotIp();
                tvReceiveBand.setText("LAN Mode (" + band + ")");
                tvReceiveIp.setText("IP: " + ip + " (" + reason + ")");
                generateQr("DROPHS://" + ip + ":8888");
            }
        });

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
                    tvReceiveSpeed.setText("Saved in: " + savePath);
                    Toast.makeText(ReceiveActivity.this, "All files received!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> tvReceiveStatus.setText("⚠️ " + message));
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
