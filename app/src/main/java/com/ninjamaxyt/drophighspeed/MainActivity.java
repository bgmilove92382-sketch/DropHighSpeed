package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private TextView tvBandBadge, tvEmpty, tvCountInfo, tvClearSel, tvFolderBack;
    private TextView tvMiniTrack, btnMiniPlayPause, btnMiniClose;
    private LinearLayout miniPlayerBox;
    private Button btnSend, btnReceive;
    private RecyclerView recyclerFiles;
    private int currentTab = 0;
    private File currentFolder = null;
    private File currentRoot = null;
    private MediaPlayer mediaPlayer;

    private final ActivityResultLauncher<Intent> systemPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    int added = 0;
                    if (data.getClipData() != null) {
                        ClipData clip = data.getClipData();
                        for (int i = 0; i < clip.getItemCount(); i++) {
                            addPickedUri(clip.getItemAt(i).getUri());
                            added++;
                        }
                    } else if (data.getData() != null) {
                        addPickedUri(data.getData());
                        added++;
                    }
                    updateSelectionUi();
                    Toast.makeText(this, added + " file(s) added from File Manager!", Toast.LENGTH_SHORT).show();
                }
            });

    private void addPickedUri(Uri uri) {
        String name = "Picked_File";
        long size = 0;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sIdx = c.getColumnIndex(OpenableColumns.SIZE);
                if (nIdx != -1) name = c.getString(nIdx);
                if (sIdx != -1) size = c.getLong(sIdx);
            }
        } catch (Exception ignored) {}
        MediaItem item = new MediaItem(MediaItem.TYPE_FILE, "SYS_" + uri.toString(), name, "File Manager", size, uri, null);
        item.isSelected = true;
        SelectionStore.selectedMap.put(item.id, item);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable bandUpdater = new Runnable() {
        @Override
        public void run() {
            tvBandBadge.setText(SelectionStore.activeTargetName != null ? "🔗 " + SelectionStore.activeTargetName : NetworkHelper.getWifiBandInfo(MainActivity.this));
            handler.postDelayed(this, 2500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setBackgroundColor(0xFF05080F);
        setContentView(R.layout.activity_main);

        tvBandBadge = findViewById(R.id.tvBandBadge);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvCountInfo = findViewById(R.id.tvCountInfo);
        tvClearSel = findViewById(R.id.tvClearSel);
        tvFolderBack = findViewById(R.id.tvFolderBack);
        miniPlayerBox = findViewById(R.id.miniPlayerBox);
        tvMiniTrack = findViewById(R.id.tvMiniTrack);
        btnMiniPlayPause = findViewById(R.id.btnMiniPlayPause);
        btnMiniClose = findViewById(R.id.btnMiniClose);
        btnSend = findViewById(R.id.btnSend);
        btnReceive = findViewById(R.id.btnReceive);
        recyclerFiles = findViewById(R.id.recyclerFiles);
        TabLayout tabLayout = findViewById(R.id.tabLayout);

        String[] tabs = {"Apps", "Photos", "Videos", "Music", "Files"};
        for (String t : tabs) {
            tabLayout.addTab(tabLayout.newTab().setText(t));
        }

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                currentFolder = null;
                currentRoot = null;
                loadTabContent(currentTab);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {
                currentFolder = null;
                currentRoot = null;
                loadTabContent(currentTab);
            }
        });

        tvFolderBack.setOnClickListener(v -> {
            if (currentFolder != null && currentRoot != null) {
                File parent = currentFolder.getParentFile();
                if (parent != null && currentFolder.getAbsolutePath().length() > currentRoot.getAbsolutePath().length()) {
                    currentFolder = parent;
                    openDirectory(currentFolder);
                } else {
                    currentFolder = null;
                    currentRoot = null;
                    loadTabContent(4);
                }
            } else {
                currentFolder = null;
                loadTabContent(4);
            }
        });

        tvClearSel.setOnClickListener(v -> {
            SelectionStore.clear();
            updateSelectionUi();
            if (currentFolder != null) openDirectory(currentFolder);
            else loadTabContent(currentTab);
        });

        btnMiniPlayPause.setOnClickListener(v -> {
            if (mediaPlayer != null) {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    btnMiniPlayPause.setText("▶");
                } else {
                    mediaPlayer.start();
                    btnMiniPlayPause.setText("⏸");
                }
            }
        });

        btnMiniClose.setOnClickListener(v -> {
            stopMusic();
            miniPlayerBox.setVisibility(View.GONE);
        });

        requestAppPermissions();
        loadTabContent(0);

        btnSend.setOnClickListener(v -> {
            if (SelectionStore.getFileCount() == 0) {
                Toast.makeText(this, "Tap circle ○ to select items first!", Toast.LENGTH_SHORT).show();
                return;
            }
            if (SelectionStore.activeTargetIp != null) { startActivity(new Intent(this, SendActivity.class)); return; }
            Intent i = new Intent(this, PrepActivity.class);
            i.putExtra("MODE", "SEND");
            startActivity(i);
        });

        btnReceive.setOnClickListener(v -> {
            if (SelectionStore.activeTargetIp != null) { startActivity(new Intent(this, SendActivity.class)); return; }
            Intent i = new Intent(this, PrepActivity.class);
            i.putExtra("MODE", "RECEIVE");
            startActivity(i);
        });
    }

    private void playAudioInApp(MediaItem item) {
        stopMusic();
        try {
            mediaPlayer = MediaPlayer.create(this, item.uri);
            if (mediaPlayer != null) {
                mediaPlayer.start();
                miniPlayerBox.setVisibility(View.VISIBLE);
                tvMiniTrack.setText(item.title);
                btnMiniPlayPause.setText("⏸");
                mediaPlayer.setOnCompletionListener(mp -> btnMiniPlayPause.setText("▶"));
            }
        } catch (Exception e) {
            Toast.makeText(this, "Cannot play this audio", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopMusic() {
        try {
            if (mediaPlayer != null) {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.release();
                mediaPlayer = null;
            }
        } catch (Exception ignored) {}
    }

    private void updateSelectionUi() {
        int count = SelectionStore.getFileCount();
        btnSend.setText("➤  SEND (" + count + ")");
        tvClearSel.setText("Clear (" + count + ")");
    }

    private void loadTabContent(int tabIndex) {
        tvFolderBack.setVisibility(View.GONE);
        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("Loading...");
        recyclerFiles.setAdapter(null);

        if (tabIndex == 0) {
            recyclerFiles.setLayoutManager(new GridLayoutManager(this, 4));
        } else if (tabIndex == 1 || tabIndex == 2) {
            recyclerFiles.setLayoutManager(new GridLayoutManager(this, 3));
        } else {
            recyclerFiles.setLayoutManager(new LinearLayoutManager(this));
        }

        new Thread(() -> {
            List<MediaItem> list = new ArrayList<>();
            if (tabIndex == 0) {
                list = loadInstalledApps();
            } else if (tabIndex == 1) {
                list = loadPhotos();
            } else if (tabIndex == 2) {
                list = loadVideos();
            } else if (tabIndex == 3) {
                list = loadMusic();
            } else {
                list = loadFilesHome();
            }

            List<MediaItem> finalList = list;
            runOnUiThread(() -> {
                if (tabIndex == 1 || tabIndex == 2 || tabIndex == 3) {
                    tvCountInfo.setText(finalList.size() + " items • Tap to open • ○ to select");
                } else {
                    tvCountInfo.setText(finalList.size() + " items");
                }
                if (finalList.isEmpty()) {
                    tvEmpty.setText("No items found");
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    tvEmpty.setVisibility(View.GONE);
                }
                bindAdapter(finalList);
            });
        }).start();
    }

    private void bindAdapter(List<MediaItem> list) {
        recyclerFiles.setAdapter(new MediaAdapter(list, new MediaAdapter.ItemActionListener() {
            @Override
            public void onSelectionChanged() {
                updateSelectionUi();
            }

            @Override
            public void onPlayMusic(MediaItem item) {
                playAudioInApp(item);
            }

            @Override
            public void onFolderOrActionClicked(MediaItem item) {
                if ("SYSTEM_PICKER".equals(item.actionType)) {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    systemPickerLauncher.launch(intent);
                } else if ("OPEN_DIR".equals(item.actionType) && item.folderFile != null) {
                    if (currentRoot == null) currentRoot = item.folderFile;
                    currentFolder = item.folderFile;
                    openDirectory(currentFolder);
                } else if ("CAT_APK".equals(item.actionType)) {
                    openExtensionFilter("APKs (.apk)", new String[]{".apk"});
                } else if ("CAT_ZIP".equals(item.actionType)) {
                    openExtensionFilter("Archives (.zip / .rar / .7z)", new String[]{".zip", ".rar", ".7z"});
                } else if ("CAT_DOC".equals(item.actionType)) {
                    openExtensionFilter("Documents (.pdf / .doc / .txt)", new String[]{".pdf", ".doc", ".docx", ".txt", ".xlsx", ".pptx"});
                }
            }
        }));
    }

    private void openExtensionFilter(String label, String[] exts) {
        tvFolderBack.setVisibility(View.VISIBLE);
        tvCountInfo.setText("HOME > " + label);
        recyclerFiles.setLayoutManager(new LinearLayoutManager(this));
        new Thread(() -> {
            List<MediaItem> found = new ArrayList<>();
            scanByExt(Environment.getExternalStorageDirectory(), exts, found, 0);
            runOnUiThread(() -> {
                tvEmpty.setVisibility(found.isEmpty() ? View.VISIBLE : View.GONE);
                if (found.isEmpty()) tvEmpty.setText("No matching files found");
                bindAdapter(found);
            });
        }).start();
    }

    private void scanByExt(File dir, String[] exts, List<MediaItem> out, int depth) {
        if (dir == null || !dir.exists() || depth > 4 || out.size() > 150) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory() && !f.getName().equals("Android")) {
                scanByExt(f, exts, out, depth + 1);
            } else if (f.isFile()) {
                String low = f.getName().toLowerCase();
                for (String ext : exts) {
                    if (low.endsWith(ext)) {
                        out.add(new MediaItem(MediaItem.TYPE_FILE, "FILE_" + f.getAbsolutePath(), f.getName(), dir.getName(), f.length(), Uri.fromFile(f), null));
                        break;
                    }
                }
            }
        }
    }

    private void openDirectory(File dir) {
        tvFolderBack.setVisibility(View.VISIBLE);
        String breadcrumb = "HOME > " + dir.getName().toUpperCase();
        if (currentRoot != null && !dir.equals(currentRoot)) {
            breadcrumb = "HOME > " + currentRoot.getName().toUpperCase() + " > " + dir.getName().toUpperCase();
        }
        tvCountInfo.setText(breadcrumb);
        recyclerFiles.setLayoutManager(new LinearLayoutManager(this));

        new Thread(() -> {
            List<MediaItem> list = new ArrayList<>();
            File[] children = dir.listFiles();
            if (children != null) {
                Arrays.sort(children, (a, b) -> {
                    if (a.isDirectory() && !b.isDirectory()) return -1;
                    if (!a.isDirectory() && b.isDirectory()) return 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                });
                for (File f : children) {
                    if (f.isDirectory()) {
                        File[] sub = f.listFiles();
                        int count = sub != null ? sub.length : 0;
                        MediaItem folderItem = new MediaItem(MediaItem.TYPE_FOLDER, count + " items", f.getName(), "📁", 0, null, null);
                        folderItem.id = "DIR_" + f.getAbsolutePath();
                        folderItem.actionType = "OPEN_DIR";
                        folderItem.folderFile = f;
                        list.add(folderItem);
                    } else if (f.isFile()) {
                        list.add(new MediaItem(MediaItem.TYPE_FILE, "FILE_" + f.getAbsolutePath(), f.getName(), dir.getName(), f.length(), Uri.fromFile(f), null));
                    }
                }
            }
            runOnUiThread(() -> {
                if (list.isEmpty()) {
                    tvEmpty.setText("Empty or restricted folder (Use System File Manager)");
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    tvEmpty.setVisibility(View.GONE);
                }
                bindAdapter(list);
            });
        }).start();
    }

    private List<MediaItem> loadFilesHome() {
        List<MediaItem> items = new ArrayList<>();

        try {
            File ext = Environment.getExternalStorageDirectory();
            StatFs stat = new StatFs(ext.getPath());
            long totalBytes = stat.getTotalBytes();
            long availBytes = stat.getAvailableBytes();
            double totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0);
            double availGb = availBytes / (1024.0 * 1024.0 * 1024.0);
            int usedPct = totalBytes > 0 ? (int) (((totalBytes - availBytes) * 100) / totalBytes) : 50;

            MediaItem phoneCard = new MediaItem(MediaItem.TYPE_STORAGE_HEADER,
                    String.format(Locale.US, "%.2f GB free / %.2f GB • Tap to browse", availGb, totalGb),
                    "Phone Storage", "📱", 0, null, null);
            phoneCard.progressPercent = usedPct;
            phoneCard.actionType = "OPEN_DIR";
            phoneCard.folderFile = ext;
            items.add(phoneCard);
        } catch (Exception ignored) {}

        try {
            File[] extDirs = getExternalFilesDirs(null);
            if (extDirs.length > 1 && extDirs[1] != null) {
                String path = extDirs[1].getAbsolutePath();
                int idx = path.indexOf("/Android/");
                if (idx > 0) {
                    File sdRoot = new File(path.substring(0, idx));
                    if (sdRoot.exists()) {
                        StatFs sdStat = new StatFs(sdRoot.getPath());
                        long tB = sdStat.getTotalBytes();
                        long aB = sdStat.getAvailableBytes();
                        double tGb = tB / (1024.0 * 1024.0 * 1024.0);
                        double aGb = aB / (1024.0 * 1024.0 * 1024.0);
                        int pct = tB > 0 ? (int) (((tB - aB) * 100) / tB) : 50;

                        MediaItem sdCard = new MediaItem(MediaItem.TYPE_STORAGE_HEADER,
                                String.format(Locale.US, "%.2f GB free / %.2f GB • Tap to browse", aGb, tGb),
                                "SD Card", "💾", 0, null, null);
                        sdCard.progressPercent = pct;
                        sdCard.actionType = "OPEN_DIR";
                        sdCard.folderFile = sdRoot;
                        items.add(sdCard);
                    }
                }
            }
        } catch (Exception ignored) {}

        MediaItem sysPicker = new MediaItem(MediaItem.TYPE_FOLDER,
                "Pick from Android/data or System File Manager",
                "Open System File Manager", "📂", 0, null, null);
        sysPicker.actionType = "SYSTEM_PICKER";
        items.add(sysPicker);

        MediaItem docCat = new MediaItem(MediaItem.TYPE_FOLDER, "PDF, Word, Excel, TXT", "Documents", "📄", 0, null, null);
        docCat.actionType = "CAT_DOC";
        items.add(docCat);

        MediaItem apkCat = new MediaItem(MediaItem.TYPE_FOLDER, "Saved .apk installer files", "APKs", "🤖", 0, null, null);
        apkCat.actionType = "CAT_APK";
        items.add(apkCat);

        MediaItem zipCat = new MediaItem(MediaItem.TYPE_FOLDER, "ZIP, RAR, 7Z archives", "Archives", "📦", 0, null, null);
        zipCat.actionType = "CAT_ZIP";
        items.add(zipCat);

        return items;
    }

    private List<MediaItem> loadInstalledApps() {
        List<MediaItem> apps = new ArrayList<>();
        PackageManager pm = getPackageManager();
        for (ApplicationInfo info : pm.getInstalledApplications(0)) {
            if ((info.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                File apk = new File(info.sourceDir);
                String name = pm.getApplicationLabel(info) + ".apk";
                Drawable icon = pm.getApplicationIcon(info);
                apps.add(new MediaItem(MediaItem.TYPE_APP, "APP_" + info.packageName, name, null, apk.length(), Uri.fromFile(apk), icon));
            }
        }
        Collections.sort(apps, (a, b) -> a.title.compareToIgnoreCase(b.title));
        return apps;
    }

    private List<MediaItem> loadPhotos() {
        List<MediaItem> items = new ArrayList<>();
        Uri col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE};
        try (Cursor c = getContentResolver().query(col, proj, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                int count = 0;
                while (c.moveToNext() && count < 240) {
                    long id = c.getLong(idCol);
                    Uri uri = ContentUris.withAppendedId(col, id);
                    items.add(new MediaItem(MediaItem.TYPE_PHOTO, "IMG_" + id, c.getString(nameCol), null, c.getLong(sizeCol), uri, null));
                    count++;
                }
            }
        } catch (Exception ignored) {}
        return items;
    }

    private List<MediaItem> loadVideos() {
        List<MediaItem> items = new ArrayList<>();
        Uri col = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.Video.VideoColumns.DURATION};
        try (Cursor c = getContentResolver().query(col, proj, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                int durCol = c.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION);
                int count = 0;
                while (c.moveToNext() && count < 180) {
                    long id = c.getLong(idCol);
                    Uri uri = ContentUris.withAppendedId(col, id);
                    String dur = MediaItem.formatDuration(c.getLong(durCol));
                    items.add(new MediaItem(MediaItem.TYPE_VIDEO, "VID_" + id, c.getString(nameCol), dur, c.getLong(sizeCol), uri, null));
                    count++;
                }
            }
        } catch (Exception ignored) {}
        return items;
    }

    private List<MediaItem> loadMusic() {
        List<MediaItem> items = new ArrayList<>();
        Uri col = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.Audio.AudioColumns.DURATION};
        try (Cursor c = getContentResolver().query(col, proj, null, null, MediaStore.MediaColumns.TITLE + " ASC")) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                int durCol = c.getColumnIndexOrThrow(MediaStore.Audio.AudioColumns.DURATION);
                int count = 0;
                while (c.moveToNext() && count < 250) {
                    long id = c.getLong(idCol);
                    Uri uri = ContentUris.withAppendedId(col, id);
                    String dur = MediaItem.formatDuration(c.getLong(durCol));
                    items.add(new MediaItem(MediaItem.TYPE_MUSIC, "AUD_" + id, c.getString(nameCol), dur, c.getLong(sizeCol), uri, null));
                    count++;
                }
            }
        } catch (Exception ignored) {}
        return items;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSelectionUi();
        handler.post(bandUpdater);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(bandUpdater);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopMusic();
    }

    private void requestAppPermissions() {
        List<String> perms = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_MEDIA_VIDEO);
                perms.add(Manifest.permission.READ_MEDIA_IMAGES);
                perms.add(Manifest.permission.READ_MEDIA_AUDIO);
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (!perms.isEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 101);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception ignored) {}
        }
    }
}
