package com.ninjamaxyt.drophighspeed;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MediaAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface ItemActionListener {
        void onSelectionChanged();
        void onFolderOrActionClicked(MediaItem item);
        void onPlayMusic(MediaItem item);
    }

    private final List<MediaItem> items;
    private final ItemActionListener listener;
    private static final ExecutorService thumbPool = Executors.newFixedThreadPool(4);

    public MediaAdapter(List<MediaItem> items, ItemActionListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).viewType;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == MediaItem.TYPE_APP) {
            return new AppVH(inf.inflate(R.layout.item_grid_app, parent, false));
        } else if (viewType == MediaItem.TYPE_PHOTO || viewType == MediaItem.TYPE_VIDEO) {
            return new GridMediaVH(inf.inflate(R.layout.item_grid_media, parent, false));
        } else if (viewType == MediaItem.TYPE_STORAGE_HEADER) {
            return new StorageVH(inf.inflate(R.layout.item_storage_card, parent, false));
        } else if (viewType == MediaItem.TYPE_FOLDER) {
            return new FolderVH(inf.inflate(R.layout.item_folder, parent, false));
        } else {
            return new ListVH(inf.inflate(R.layout.item_media, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        MediaItem item = items.get(position);
        item.isSelected = SelectionStore.selectedMap.containsKey(item.id);

        if (holder instanceof AppVH) {
            AppVH h = (AppVH) holder;
            h.tvName.setText(item.title.replace(".apk", ""));
            h.tvSize.setText(item.getFormattedSize());
            if (item.appIcon != null) h.ivIcon.setImageDrawable(item.appIcon);

            h.tvCheck.setBackgroundResource(item.isSelected ? R.drawable.bg_circle_checked : R.drawable.bg_circle_unchecked);
            h.tvCheck.setText(item.isSelected ? "✓" : "");
            h.root.setBackgroundResource(item.isSelected ? R.drawable.bg_item_selected : R.drawable.bg_card);

            h.itemView.setOnClickListener(v -> toggleItem(item, position));

        } else if (holder instanceof GridMediaVH) {
            GridMediaVH h = (GridMediaVH) holder;
            h.ivThumb.setImageResource(R.mipmap.ic_launcher);
            h.ivThumb.setTag(item.id);

            if (item.viewType == MediaItem.TYPE_VIDEO && item.subText != null) {
                h.tvTag.setVisibility(View.VISIBLE);
                h.tvTag.setText(item.subText);
            } else {
                h.tvTag.setVisibility(View.GONE);
            }

            h.tvCheck.setBackgroundResource(item.isSelected ? R.drawable.bg_circle_checked : R.drawable.bg_circle_unchecked);
            h.tvCheck.setText(item.isSelected ? "✓" : "");

            Context ctx = h.ivThumb.getContext();
            thumbPool.execute(() -> {
                try {
                    Bitmap bmp = null;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        bmp = ctx.getContentResolver().loadThumbnail(item.uri, new Size(240, 240), null);
                    }
                    if (bmp != null && item.id.equals(h.ivThumb.getTag())) {
                        Bitmap finalBmp = bmp;
                        h.ivThumb.post(() -> h.ivThumb.setImageBitmap(finalBmp));
                    }
                } catch (Exception ignored) {}
            });

            h.tvCheck.setOnClickListener(v -> toggleItem(item, position));
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(ctx, ViewerActivity.class);
                i.putExtra("URI", item.uri.toString());
                i.putExtra("TITLE", item.title);
                i.putExtra("IS_VIDEO", item.viewType == MediaItem.TYPE_VIDEO);
                ctx.startActivity(i);
            });
            h.itemView.setOnLongClickListener(v -> {
                toggleItem(item, position);
                return true;
            });

        } else if (holder instanceof StorageVH) {
            StorageVH h = (StorageVH) holder;
            h.tvIcon.setText(item.subText);
            h.tvTitle.setText(item.title);
            h.tvSub.setText(item.id);
            h.progress.setProgress(item.progressPercent);
            h.itemView.setOnClickListener(v -> listener.onFolderOrActionClicked(item));

        } else if (holder instanceof FolderVH) {
            FolderVH h = (FolderVH) holder;
            h.tvIcon.setText(item.subText != null ? item.subText : "📁");
            h.tvName.setText(item.title);
            h.tvSub.setText(item.id);

            if ("OPEN_DIR".equals(item.actionType) && item.folderFile != null) {
                h.tvCheck.setVisibility(View.VISIBLE);
                h.tvCheck.setBackgroundResource(item.isSelected ? R.drawable.bg_circle_checked : R.drawable.bg_circle_unchecked);
                h.tvCheck.setText(item.isSelected ? "✓" : "");
                h.root.setBackgroundResource(item.isSelected ? R.drawable.bg_item_selected : R.drawable.bg_card);

                h.tvCheck.setOnClickListener(v -> {
                    toggleFolderRecursive(item, position);
                });
            } else {
                h.tvCheck.setVisibility(View.GONE);
                h.root.setBackgroundResource(R.drawable.bg_card);
            }

            h.itemView.setOnClickListener(v -> listener.onFolderOrActionClicked(item));

        } else if (holder instanceof ListVH) {
            ListVH h = (ListVH) holder;
            h.tvTitle.setText(item.title);
            h.tvSize.setText(item.subText != null ? item.subText + " • " + item.getFormattedSize() : item.getFormattedSize());
            h.ivThumb.setImageResource(R.mipmap.ic_launcher);

            h.tvCheck.setBackgroundResource(item.isSelected ? R.drawable.bg_circle_checked : R.drawable.bg_circle_unchecked);
            h.tvCheck.setText(item.isSelected ? "✓" : "");
            h.root.setBackgroundResource(item.isSelected ? R.drawable.bg_item_selected : R.drawable.bg_card);

            Context ctx = h.itemView.getContext();
            h.tvCheck.setOnClickListener(v -> toggleItem(item, position));
            h.itemView.setOnClickListener(v -> {
                if (item.viewType == MediaItem.TYPE_MUSIC) {
                    listener.onPlayMusic(item);
                } else {
                    openPreview(ctx, item);
                }
            });
            h.itemView.setOnLongClickListener(v -> {
                toggleItem(item, position);
                return true;
            });
        }
    }

    private void toggleFolderRecursive(MediaItem folderItem, int position) {
        boolean selectNow = !SelectionStore.selectedMap.containsKey(folderItem.id);
        if (selectNow) {
            SelectionStore.selectedMap.put(folderItem.id, folderItem);
            addAllFilesInDir(folderItem.folderFile);
        } else {
            SelectionStore.selectedMap.remove(folderItem.id);
            removeAllFilesInDir(folderItem.folderFile);
        }
        notifyItemChanged(position);
        listener.onSelectionChanged();
    }

    private void addAllFilesInDir(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                addAllFilesInDir(f);
            } else if (f.isFile()) {
                String key = "FILE_" + f.getAbsolutePath();
                SelectionStore.selectedMap.put(key, new MediaItem(MediaItem.TYPE_FILE, key, f.getName(), dir.getName(), f.length(), Uri.fromFile(f), null));
            }
        }
    }

    private void removeAllFilesInDir(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                removeAllFilesInDir(f);
            } else if (f.isFile()) {
                SelectionStore.selectedMap.remove("FILE_" + f.getAbsolutePath());
            }
        }
    }

    private void openPreview(Context ctx, MediaItem item) {
        if (item.uri == null) return;
        String lower = item.title.toLowerCase();
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
            Intent i = new Intent(ctx, ViewerActivity.class);
            i.putExtra("URI", item.uri.toString());
            i.putExtra("TITLE", item.title);
            i.putExtra("IS_VIDEO", false);
            ctx.startActivity(i);
            return;
        }
        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".3gp")) {
            Intent i = new Intent(ctx, ViewerActivity.class);
            i.putExtra("URI", item.uri.toString());
            i.putExtra("TITLE", item.title);
            i.putExtra("IS_VIDEO", true);
            ctx.startActivity(i);
            return;
        }
        if (lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".m4a") || lower.endsWith(".ogg")) {
            listener.onPlayMusic(item);
            return;
        }

        try {
            Uri openUri = item.uri;
            String mime = "*/*";
            if ("file".equals(item.uri.getScheme()) && item.uri.getPath() != null) {
                File f = new File(item.uri.getPath());
                openUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".provider", f);
                String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(f).toString());
                if (ext != null && !ext.isEmpty()) {
                    String detected = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
                    if (detected != null) mime = detected;
                }
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(openUri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(ctx, "No app found to open this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleItem(MediaItem item, int position) {
        SelectionStore.toggle(item);
        notifyItemChanged(position);
        listener.onSelectionChanged();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class AppVH extends RecyclerView.ViewHolder {
        LinearLayout root;
        ImageView ivIcon;
        TextView tvName, tvSize, tvCheck;
        AppVH(@NonNull View v) {
            super(v);
            root = v.findViewById(R.id.appRoot);
            ivIcon = v.findViewById(R.id.ivAppIcon);
            tvName = v.findViewById(R.id.tvAppName);
            tvSize = v.findViewById(R.id.tvAppSize);
            tvCheck = v.findViewById(R.id.tvAppCheck);
        }
    }

    static class GridMediaVH extends RecyclerView.ViewHolder {
        ImageView ivThumb;
        TextView tvCheck, tvTag;
        GridMediaVH(@NonNull View v) {
            super(v);
            ivThumb = v.findViewById(R.id.ivMediaThumb);
            tvCheck = v.findViewById(R.id.tvMediaCheck);
            tvTag = v.findViewById(R.id.tvMediaTag);
        }
    }

    static class StorageVH extends RecyclerView.ViewHolder {
        TextView tvIcon, tvTitle, tvSub;
        ProgressBar progress;
        StorageVH(@NonNull View v) {
            super(v);
            tvIcon = v.findViewById(R.id.tvStorageIcon);
            tvTitle = v.findViewById(R.id.tvStorageTitle);
            tvSub = v.findViewById(R.id.tvStorageSub);
            progress = v.findViewById(R.id.progressStorage);
        }
    }

    static class FolderVH extends RecyclerView.ViewHolder {
        LinearLayout root;
        TextView tvIcon, tvName, tvSub, tvCheck;
        FolderVH(@NonNull View v) {
            super(v);
            root = v.findViewById(R.id.folderRoot);
            tvIcon = v.findViewById(R.id.tvFolderIcon);
            tvName = v.findViewById(R.id.tvFolderName);
            tvSub = v.findViewById(R.id.tvFolderSub);
            tvCheck = v.findViewById(R.id.tvFolderCheck);
        }
    }

    static class ListVH extends RecyclerView.ViewHolder {
        LinearLayout root;
        ImageView ivThumb;
        TextView tvTitle, tvSize, tvCheck;
        ListVH(@NonNull View v) {
            super(v);
            root = v.findViewById(R.id.itemRoot);
            ivThumb = v.findViewById(R.id.ivThumb);
            tvTitle = v.findViewById(R.id.tvTitle);
            tvSize = v.findViewById(R.id.tvSize);
            tvCheck = v.findViewById(R.id.tvCheck);
        }
    }
}
