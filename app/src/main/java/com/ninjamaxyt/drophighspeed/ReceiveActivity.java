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
        ivQrCode = findViewById(R.id.ivQrCode);
        tvReceiveStatus = findViewById(R.id.tvReceiveStatus);
        progressReceive = findViewById(R.id.progressReceive);
        tvReceiveSpeed = findViewById(R.id.tvReceiveSpeed);

        String ip = NetworkHelper.getLocalIpAddress();
        String band = NetworkHelper.getWifiBandInfo(this);

        tvReceiveBand.setText(band);
        tvReceiveIp.setText("IP: " + ip + " • Visible on Radar");

        generateQr("DROPHS://" + ip + ":" + TransferEngine.TCP_PORT);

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
                    Toast.makeText(ReceiveActivity.this, "All files saved!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> tvReceiveStatus.setText("❌ " + message));
            }
        });
    }

    private void generateQr(String content) {
        try {
            BarcodeEncoder encoder = new BarcodeEncoder();
            Bitmap bitmap = encoder.encodeBitmap(content, BarcodeFormat.QR_CODE, 500, 500);
            ivQrCode.setImageBitmap(bitmap);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        beaconRunning[0] = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
        } catch (Exception ignored) {}
    }
}
