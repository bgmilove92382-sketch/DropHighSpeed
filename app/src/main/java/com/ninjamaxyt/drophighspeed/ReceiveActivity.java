package com.ninjamaxyt.drophighspeed;

import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.wifi.p2p.WifiP2pDevice;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.google.zxing.BarcodeFormat;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ReceiveActivity extends AppCompatActivity {

    private WifiDirectHelper p2pHelper;
    private ServerSocket serverSocket;
    private volatile boolean keepRunning = true;
    private String connectedPeerIp = null;
    private String connectedPeerName = "Sender Phone";

    private TextView tvRecvStatus, tvRecvDeviceInfo, tvRecvFile, tvRecvSpeed;
    private ImageView ivQrCode;
    private ProgressBar progressRecv;
    private Button btnSendBackFromReceiver;

    private final ActivityResultLauncher<String[]> pickFilesToSendBack =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris != null && !uris.isEmpty()) {
                    SelectionStore.clear();
                    for (Uri u : uris) {
                        SelectionStore.toggle(u);
                    }
                    showSelectedQueueDialogAndSend();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_receive);

        tvRecvStatus = findViewById(R.id.tvReceiveStatus);
        tvRecvDeviceInfo = findViewById(R.id.tvReceiveBand);
        tvRecvFile = findViewById(R.id.tvReceiveBand);
        tvRecvSpeed = findViewById(R.id.tvReceiveSpeed);
        ivQrCode = findViewById(R.id.ivQrCode);
        progressRecv = findViewById(R.id.receiveProgressBox);

        btnSendBackFromReceiver = new Button(this);
        btnSendBackFromReceiver.setText("➤ SEND FILES TO CONNECTED PHONE");
        btnSendBackFromReceiver.setBackgroundResource(R.drawable.bg_btn_blue);
        btnSendBackFromReceiver.setTextColor(0xFFFFFFFF);
        btnSendBackFromReceiver.setAllCaps(false);
        btnSendBackFromReceiver.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (int) (50 * getResources().getDisplayMetrics().density));
        lp.topMargin = (int) (14 * getResources().getDisplayMetrics().density);
        btnSendBackFromReceiver.setLayoutParams(lp);
        if (ivQrCode != null && ivQrCode.getParent() instanceof ViewGroup) {
            ((ViewGroup) ivQrCode.getParent()).addView(btnSendBackFromReceiver);
        }

        btnSendBackFromReceiver.setOnClickListener(v -> {
            if (connectedPeerIp == null) {
                Toast.makeText(this, "Wait for Sender phone to connect first!", Toast.LENGTH_SHORT).show();
                return;
            }
            pickFilesToSendBack.launch(new String[]{"*/*"});
        });

        startReceiverServerWithHandshake();

        p2pHelper = new WifiDirectHelper(this, new WifiDirectHelper.P2pEvents() {
            @Override
            public void onPeersUpdated(List<WifiP2pDevice> peers) {}

            @Override
            public void onGroupCredentialsReady(String ssid, String passphrase, String ownerIp) {
                runOnUiThread(() -> {
                    String qrPayload = "DROPHS_P2P://" + ownerIp + "|" + ssid + "|" + passphrase;
                    if (tvRecvDeviceInfo != null) {
                        tvRecvDeviceInfo.setText("📡 Wi-Fi Direct Ready: " + NetworkHelper.getDeviceName() + "\nVisible on Sender Radar OR Scan QR below");
                    }
                    generateQr(qrPayload);
                });
            }

            @Override
            public void onConnected(boolean isGroupOwner, String groupOwnerIp) {
                runOnUiThread(() -> {
                    if (tvRecvStatus != null) tvRecvStatus.setText("🔗 Wi-Fi Direct Connected!");
                    btnSendBackFromReceiver.setVisibility(View.VISIBLE);
                });
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    connectedPeerIp = null;
                    if (tvRecvStatus != null) tvRecvStatus.setText("Waiting for Sender...");
                    btnSendBackFromReceiver.setVisibility(View.GONE);
                });
            }
        });

        p2pHelper.register();
        p2pHelper.createReceiverGroup();

        Handler handler = new Handler(Looper.getMainLooper());
        Runnable discoverLoop = new Runnable() {
            @Override
            public void run() {
                if (!keepRunning) return;
                p2pHelper.startDiscovery();
                handler.postDelayed(this, 6000);
            }
        };
        handler.post(discoverLoop);

        generateQr("DROPHS_P2P://192.168.49.1||");
    }

    private void generateQr(String content) {
        if (ivQrCode == null) return;
        try {
            BarcodeEncoder encoder = new BarcodeEncoder();
            Bitmap bitmap = encoder.encodeBitmap(content, BarcodeFormat.QR_CODE, 480, 480);
            ivQrCode.setImageBitmap(bitmap);
        } catch (Exception ignored) {}
    }

    private void startReceiverServerWithHandshake() {
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket();
                serverSocket.setReuseAddress(true);
                serverSocket.bind(new InetSocketAddress(TransferEngine.TCP_PORT));
                while (keepRunning) {
                    Socket client = serverSocket.accept();
                    String clientIp = client.getInetAddress().getHostAddress();
                    connectedPeerIp = clientIp;
                    runOnUiThread(() -> {
                        if (tvRecvStatus != null) tvRecvStatus.setText("🔗 Two-Way Connected!");
                        btnSendBackFromReceiver.setVisibility(View.VISIBLE);
                    });

                    DataInputStream dis = new DataInputStream(client.getInputStream());
                    DataOutputStream dos = new DataOutputStream(client.getOutputStream());
                    int count = dis.readInt();
                    if (count == 0) {
                        connectedPeerName = dis.readUTF();
                        dos.writeBoolean(true);
                        dos.flush();
                        client.close();
                        runOnUiThread(() -> {
                            if (tvRecvStatus != null) tvRecvStatus.setText("🔗 Connected with: " + connectedPeerName);
                        });
                    } else {
                        client.close();
                    }
                }
            } catch (Exception ignored) {}
        }).start();

        TransferEngine.startReceiverServer(new TransferEngine.TransferCallback() {
            @Override
            public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                runOnUiThread(() -> {
                    if (tvRecvFile != null) tvRecvFile.setText("⬇ Receiving [" + fileIndex + "/" + totalFiles + "]: " + fileName);
                    if (progressRecv != null) progressRecv.setProgress(percent);
                    if (tvRecvSpeed != null) tvRecvSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                });
            }

            @Override
            public void onComplete(int totalFiles, String savePath) {
                runOnUiThread(() -> {
                    if (totalFiles <= 0) return;
                    if (progressRecv != null) progressRecv.setProgress(100);
                    if (tvRecvFile != null) tvRecvFile.setText("✅ Received " + totalFiles + " file(s)!");
                    if (tvRecvSpeed != null) tvRecvSpeed.setText("Saved in: Download/DropHighSpeed");
                    Toast.makeText(ReceiveActivity.this, "Received " + totalFiles + " file(s)!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {}
        });
    }

    private void showSelectedQueueDialogAndSend() {
        List<Uri> list = new ArrayList<>(SelectionStore.getSelectedUris());
        if (list.isEmpty() || connectedPeerIp == null) return;

        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Uri u = list.get(i);
            names[i] = (i + 1) + ". " + queryName(this, u) + " (" + readableSize(querySize(this, u)) + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle("Selected Files (" + list.size() + ") — Tap item to remove")
                .setItems(names, (dialog, which) -> {
                    SelectionStore.remove(list.get(which));
                    showSelectedQueueDialogAndSend();
                })
                .setPositiveButton("➤ SEND NOW (" + list.size() + ")", (d, w) -> {
                    TransferEngine.sendFiles(this, connectedPeerIp, SelectionStore.getSelectedUris(), new TransferEngine.TransferCallback() {
                        @Override
                        public void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps) {
                            runOnUiThread(() -> {
                                if (tvRecvFile != null) tvRecvFile.setText("⬆ Sending [" + fileIndex + "/" + totalFiles + "]: " + fileName);
                                if (progressRecv != null) progressRecv.setProgress(percent);
                                if (tvRecvSpeed != null) tvRecvSpeed.setText(String.format(Locale.US, "%.2f MB/s • %d%%", speedMBps, percent));
                            });
                        }

                        @Override
                        public void onComplete(int totalFiles, String savePath) {
                            runOnUiThread(() -> {
                                if (progressRecv != null) progressRecv.setProgress(100);
                                if (tvRecvFile != null) tvRecvFile.setText("✅ Sent " + totalFiles + " file(s) back!");
                                SelectionStore.clear();
                            });
                        }

                        @Override
                        public void onError(String message) {
                            runOnUiThread(() -> Toast.makeText(ReceiveActivity.this, message, Toast.LENGTH_LONG).show());
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        keepRunning = false;
        if (p2pHelper != null) p2pHelper.cleanup(true);
        try {
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
        } catch (Exception ignored) {}
    }
}
