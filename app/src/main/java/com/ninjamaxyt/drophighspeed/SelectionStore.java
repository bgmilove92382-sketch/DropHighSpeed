package com.ninjamaxyt.drophighspeed;

import android.net.Uri;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SelectionStore {
    public static final Map<String, MediaItem> selectedMap = new LinkedHashMap<>();

    // Active connected receiver session (keeps connection alive for Send More Files)
    public static String activeTargetIp = null;
    public static String activeTargetName = null;

    public static void toggle(MediaItem item) {
        if (selectedMap.containsKey(item.id)) {
            selectedMap.remove(item.id);
            item.isSelected = false;
        } else {
            selectedMap.put(item.id, item);
            item.isSelected = true;
        }
    }

    public static int getFileCount() {
        int c = 0;
        for (MediaItem item : selectedMap.values()) {
            if (item.uri != null) c++;
        }
        return c;
    }

    public static List<Uri> getSelectedUris() {
        List<Uri> list = new ArrayList<>();
        for (MediaItem item : selectedMap.values()) {
            if (item.uri != null) list.add(item.uri);
        }
        return list;
    }

    public static void clear() {
        selectedMap.clear();
    }

    public static void clearSession() {
        activeTargetIp = null;
        activeTargetName = null;
    }
}
