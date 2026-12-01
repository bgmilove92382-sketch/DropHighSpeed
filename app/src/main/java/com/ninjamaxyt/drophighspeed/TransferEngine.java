package com.ninjamaxyt.drophighspeed;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.OpenableColumns;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class TransferEngine {

    public static final int TCP_PORT = 8888;
    public static final int UDP_PORT = 9999;
    private static final int BUFFER_SIZE = 131072; // 128 KB High-Speed Chunk

    public interface TransferCallback {
        void onProgress(String fileName, int fileIndex, int totalFiles, int percent, double speedMBps);
        void onComplete(int totalFiles, String savePath);
        void onError(String message);
    }

    public interface DiscoveryCallback {
        void onDeviceFound(String deviceName, String ipAddress, String bandInfo);
    }

    public static void sendFiles(Context context, String targetIp, List<Uri> fileUris, TransferCallback callback) {
        new Thread(() -> {
            Socket socket = null;
            try {
                socket = new Socket();
                socket.setTcpNoDelay(true);
                socket.setSendBufferSize(BUFFER_SIZE * 2);
                socket.connect(new InetSocketAddress(targetIp, TCP_PORT), 6000);

                DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE));
                ContentResolver resolver = context.getContentResolver();

                int totalFiles = fileUris.size();
                dos.writeInt(totalFiles);

                byte[] buffer = new byte[BUFFER_SIZE];

                for (int i = 0; i < totalFiles; i++) {
                    Uri uri = fileUris.get(i);
                    String fileName = getFileName(resolver, uri);
                    long fileSize = getFileSize(resolver, uri);

                    dos.writeUTF(fileName);
                    dos.writeLong(fileSize);

                    InputStream is = resolver.openInputStream(uri);
                    if (is == null) continue;

                    long sentBytes = 0;
                    long startTime = System.currentTimeMillis();
                    long lastUiUpdate = startTime;
                    int read;

                    while ((read = is.read(buffer)) != -1) {
                        dos.write(buffer, 0, read);
                        sentBytes += read;

                        long now = System.currentTimeMillis();
                        if (now - lastUiUpdate >= 150 || sentBytes == fileSize) {
                            double elapsedSec = Math.max((now - startTime) / 1000.0, 0.05);
                            double speedMBps = (sentBytes / (1024.0 * 1024.0)) / elapsedSec;
                            int percent = fileSize > 0 ? (int) ((sentBytes * 100) / fileSize) : 100;
                            callback.onProgress(fileName, i + 1, totalFiles, percent, speedMBps);
                            lastUiUpdate = now;
                        }
                    }
                    is.close();
                    dos.flush();
                }

                dos.close();
                socket.close();
                callback.onComplete(totalFiles, targetIp);

            } catch (Exception e) {
                callback.onError("Send Failed: " + e.getMessage());
            } finally {
                try { if (socket != null) socket.close(); } catch (Exception ignored) {}
            }
        }).start();
    }

    public static ServerSocket startReceiverServer(TransferCallback callback) {
        final ServerSocket[] serverHolder = new ServerSocket[1];
        new Thread(() -> {
            try {
                ServerSocket serverSocket = new ServerSocket(TCP_PORT);
                serverHolder[0] = serverSocket;

                File saveDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DropHighSpeed");
                if (!saveDir.exists()) saveDir.mkdirs();

                while (!serverSocket.isClosed()) {
                    Socket client = serverSocket.accept();
                    client.setTcpNoDelay(true);
                    client.setReceiveBufferSize(BUFFER_SIZE * 2);

                    DataInputStream dis = new DataInputStream(new BufferedInputStream(client.getInputStream(), BUFFER_SIZE));
                    int totalFiles = dis.readInt();
                    byte[] buffer = new byte[BUFFER_SIZE];

                    for (int i = 0; i < totalFiles; i++) {
                        String fileName = dis.readUTF();
                        long fileSize = dis.readLong();

                        File outFile = getUniqueFile(saveDir, fileName);
                        FileOutputStream fos = new FileOutputStream(outFile);
                        BufferedOutputStream bos = new BufferedOutputStream(fos, BUFFER_SIZE);

                        long receivedBytes = 0;
                        long startTime = System.currentTimeMillis();
                        long lastUiUpdate = startTime;

                        while (receivedBytes < fileSize) {
                            int toRead = (int) Math.min(buffer.length, fileSize - receivedBytes);
                            int read = dis.read(buffer, 0, toRead);
                            if (read == -1) break;
                            bos.write(buffer, 0, read);
                            receivedBytes += read;

                            long now = System.currentTimeMillis();
                            if (now - lastUiUpdate >= 150 || receivedBytes == fileSize) {
                                double elapsedSec = Math.max((now - startTime) / 1000.0, 0.05);
                                double speedMBps = (receivedBytes / (1024.0 * 1024.0)) / elapsedSec;
                                int percent = fileSize > 0 ? (int) ((receivedBytes * 100) / fileSize) : 100;
                                callback.onProgress(fileName, i + 1, totalFiles, percent, speedMBps);
                                lastUiUpdate = now;
                            }
                        }
                        bos.flush();
                        bos.close();
                    }

                    dis.close();
                    client.close();
                    callback.onComplete(totalFiles, saveDir.getAbsolutePath());
                }
            } catch (Exception e) {
                if (serverHolder[0] != null && !serverHolder[0].isClosed()) {
                    callback.onError("Receive Error: " + e.getMessage());
                }
            }
        }).start();
        return serverHolder[0];
    }

    public static Thread startUdpBeacon(Context context, boolean[] runningFlag) {
        Thread t = new Thread(() -> {
            DatagramSocket socket = null;
            try {
                socket = new DatagramSocket();
                socket.setBroadcast(true);
                String deviceName = NetworkHelper.getDeviceName();

                while (runningFlag[0]) {
                    String ip = NetworkHelper.getLocalIpAddress();
                    String band = NetworkHelper.getWifiBandInfo(context);
                    if (!ip.equals("0.0.0.0")) {
                        String msg = "DROPHS|" + deviceName + "|" + ip + "|" + band;
                        byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                        DatagramPacket packet = new DatagramPacket(data, data.length, InetAddress.getByName("255.255.255.255"), UDP_PORT);
                        socket.send(packet);
                    }
                    Thread.sleep(1000);
                }
            } catch (Exception ignored) {
            } finally {
                if (socket != null) socket.close();
            }
        });
        t.start();
        return t;
    }

    public static Thread startUdpListener(boolean[] runningFlag, DiscoveryCallback callback) {
        Thread t = new Thread(() -> {
            DatagramSocket socket = null;
            try {
                socket = new DatagramSocket(UDP_PORT);
                socket.setBroadcast(true);
                socket.setSoTimeout(1500);
                byte[] buf = new byte[512];

                while (runningFlag[0]) {
                    try {
                        DatagramPacket packet = new DatagramPacket(buf, buf.length);
                        socket.receive(packet);
                        String msg = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                        if (msg.startsWith("DROPHS|")) {
                            String[] parts = msg.split("\\|");
                            if (parts.length >= 4) {
                                callback.onDeviceFound(parts[1], parts[2], parts[3]);
                            }
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {
            } finally {
                if (socket != null) socket.close();
            }
        });
        t.start();
        return t;
    }

    private static String getFileName(ContentResolver resolver, Uri uri) {
        String name = "file_" + System.currentTimeMillis();
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx != -1) name = cursor.getString(idx);
            }
        } catch (Exception ignored) {}
        return name;
    }

    private static long getFileSize(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx != -1) return cursor.getLong(idx);
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private static File getUniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        int count = 1;
        while (f.exists()) {
            f = new File(dir, base + "_" + count + ext);
            count++;
        }
        return f;
    }
}
