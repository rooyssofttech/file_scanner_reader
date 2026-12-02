package com.cg.filescanner.ui.adapter;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cg.filescanner.databinding.ItemDeviceFileBinding;
import com.cg.filescanner.model.DeviceFileItem;
import com.cg.filescanner.model.DeviceFileType;
import com.cg.filescanner.util.ScanStorageRepository;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DeviceFileListAdapter extends RecyclerView.Adapter<DeviceFileListAdapter.FileViewHolder> {

    public interface OnFileClickListener {
        void onFileClicked(DeviceFileItem item);
    }

    private final List<DeviceFileItem> items = new ArrayList<>();
    private final OnFileClickListener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy", Locale.US);

    public DeviceFileListAdapter(OnFileClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<DeviceFileItem> files) {
        items.clear();
        if (files != null) {
            items.addAll(files);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public FileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemDeviceFileBinding binding = ItemDeviceFileBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new FileViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull FileViewHolder holder, int position) {
        DeviceFileItem item = items.get(position);
        holder.binding.tvFileName.setText(item.getName());
        holder.binding.tvFileBadge.setText(item.getType().getLabel().toUpperCase(Locale.ROOT));

        applyBadgeColor(holder, item.getType());

        String dateStr = item.getLastModified() > 0
                ? dateFormat.format(new Date(item.getLastModified()))
                : "";
        String meta = ScanStorageRepository.formatBytes(item.getSizeBytes())
                + (dateStr.isEmpty() ? "" : " • " + dateStr);
        holder.binding.tvFileMeta.setText(meta);

        holder.itemView.setOnClickListener(v -> listener.onFileClicked(item));
    }

    private void applyBadgeColor(FileViewHolder holder, DeviceFileType type) {
        int bg;
        int fg;
        switch (type) {
            case PDF:
                bg = Color.rgb(255, 235, 238);
                fg = Color.rgb(198, 40, 40);
                break;
            case WORD:
                bg = Color.rgb(227, 242, 253);
                fg = Color.rgb(21, 101, 192);
                break;
            case EXCEL:
                bg = Color.rgb(232, 245, 233);
                fg = Color.rgb(46, 125, 50);
                break;
            case PPT:
                bg = Color.rgb(255, 243, 224);
                fg = Color.rgb(230, 81, 0);
                break;
            case TXT:
            default:
                bg = Color.rgb(236, 239, 241);
                fg = Color.rgb(55, 71, 79);
                break;
        }
        holder.binding.tvFileBadge.setBackgroundColor(bg);
        holder.binding.tvFileBadge.setTextColor(fg);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class FileViewHolder extends RecyclerView.ViewHolder {
        final ItemDeviceFileBinding binding;

        FileViewHolder(ItemDeviceFileBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
