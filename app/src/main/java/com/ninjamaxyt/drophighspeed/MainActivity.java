package com.ninjamaxyt.drophighspeed;

import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private TextView tvBandBadge, tvEmpty, tvCountInfo, tvClearSel;
    private Button btnSend, btnReceive;
    private RecyclerView recyclerFiles;
    private int currentTab = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable bandUpdater = new Runnable() {
        @Override
        public void run() {
            tvBandBadge.setText(NetworkHelper.getWifiBandInfo(MainActivity.this));
            handler.postDelayed(this, 2500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvBandBadge = findViewById(R.id.tvBandBadge);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvCountInfo = findViewById(R.id.tvCountInfo);
        tvClearSel = findViewById(R.id.tvClearSel);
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
                loadTabContent(currentTab);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) { loadTabContent(currentTab); }
        });

        tvClearSel.setOnClickListener(v -> {
            SelectionStore.clear();
            updateSelectionUi();
            loadTabContent(currentTab);
        });

        requestAppPermissions();
        loadTabContent(0);

        btnSend.setOnClickListener(v -> {
            if (SelectionStore.selectedMap.isEmpty()) {
                Toast.makeText(this, "Tap items to select first!", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent i = new Intent(this, PrepActivity.class);
            i.putExtra("MODE", "SEND");
            startActivity(i);
        });

        btnReceive.setOnClickListener(v -> {
            Intent i = new Intent(this, PrepActivity.class);
            i.putExtra("MODE", "RECEIVE");
            startActivity(i);
        });
    }

    private void updateSelectionUi() {
        int count = SelectionStore.selectedMap.size();
        btnSend.setText("➤  SEND (" + count + ")");
        tvClearSel.setText("Clear (" + count + ")");
    }

    private void loadTabContent(int tabIndex) {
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
                list = loadFilesWithStorage();
            }

            List<MediaItem> finalList = list;
            runOnUiThread(() -> {
                tvCountInfo.setText(finalList.size() + " items");
                if (finalList.isEmpty()) {
                    tvEmpty.setText("No items found");
                    tvEmpty.setVisibility(View.VISIBLE);
                } else {
                    tvEmpty.setVisibility(View.GONE);
                }
                recyclerFiles.setAdapter(new MediaAdapter(finalList, this::updateSelectionUi));
            });
        }).start();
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

    private List<MediaItem> loadFilesWithStorage() {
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
                    String.format(Locale.US, "%.2f GB free / %.2f GB", availGb, totalGb),
                    "Phone Storage", "📱", 0, null, null);
            phoneCard.progressPercent = usedPct;
            items.add(phoneCard);
        } catch (Exception ignored) {}

        File[] dirs = {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        };
        for (File dir : dirs) {
            if (dir != null && dir.exists() && dir.listFiles() != null) {
                for (File f : dir.listFiles()) {
                    if (f.isFile()) {
                        items.add(new MediaItem(MediaItem.TYPE_FILE, "FILE_" + f.getAbsolutePath(), f.getName(), dir.getName(), f.length(), Uri.fromFile(f), null));
                    }
                }
            }
        }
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
