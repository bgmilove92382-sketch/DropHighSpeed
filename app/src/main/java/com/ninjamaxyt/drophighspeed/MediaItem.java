package com.ninjamaxyt.drophighspeed;

import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.io.File;
import java.util.Locale;

public class MediaItem {
    public static final int TYPE_APP = 0;
    public static final int TYPE_PHOTO = 1;
    public static final int TYPE_VIDEO = 2;
    public static final int TYPE_MUSIC = 3;
    public static final int TYPE_FILE = 4;
    public static final int TYPE_STORAGE_HEADER = 5;
    public static final int TYPE_FOLDER = 6;

    public int viewType;
    public String id;
    public String title;
    public String subText;
    public long size;
    public int progressPercent;
    public Uri uri;
    public File folderFile;
    public String actionType;
    public Drawable appIcon;
    public boolean isSelected = false;

    public MediaItem(int viewType, String id, String title, String subText, long size, Uri uri, Drawable appIcon) {
        this.viewType = viewType;
        this.id = id;
        this.title = title;
        this.subText = subText;
        this.size = size;
        this.uri = uri;
        this.appIcon = appIcon;
    }

    public String getFormattedSize() {
        if (size < 1024) return size + " B";
        double kb = size / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    public static String formatDuration(long ms) {
        long totalSec = ms / 1000;
        long min = totalSec / 60;
        long sec = totalSec % 60;
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }
}
