package com.ninjamaxyt.drophighspeed;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MediaAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<MediaItem> items;
    private final Runnable onSelectionChanged;
    private static final ExecutorService thumbPool = Executors.newFixedThreadPool(4);

    public MediaAdapter(List<MediaItem> items, Runnable onSelectionChanged) {
        this.items = items;
        this.onSelectionChanged = onSelectionChanged;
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

            h.itemView.setOnClickListener(v -> toggleItem(item, position));

        } else if (holder instanceof StorageVH) {
            StorageVH h = (StorageVH) holder;
            h.tvIcon.setText(item.subText);
            h.tvTitle.setText(item.title);
            h.tvSub.setText(item.id);
            h.progress.setProgress(item.progressPercent);

        } else if (holder instanceof ListVH) {
            ListVH h = (ListVH) holder;
            h.tvTitle.setText(item.title);
            h.tvSize.setText(item.subText != null ? item.subText + " • " + item.getFormattedSize() : item.getFormattedSize());
            h.ivThumb.setImageResource(R.mipmap.ic_launcher);

            h.tvCheck.setBackgroundResource(item.isSelected ? R.drawable.bg_circle_checked : R.drawable.bg_circle_unchecked);
            h.tvCheck.setText(item.isSelected ? "✓" : "");
            h.root.setBackgroundResource(item.isSelected ? R.drawable.bg_item_selected : R.drawable.bg_card);

            h.itemView.setOnClickListener(v -> toggleItem(item, position));
        }
    }

    private void toggleItem(MediaItem item, int position) {
        SelectionStore.toggle(item);
        notifyItemChanged(position);
        onSelectionChanged.run();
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
