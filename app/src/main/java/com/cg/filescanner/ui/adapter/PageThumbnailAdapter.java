package com.cg.filescanner.ui.adapter;

import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.ItemPageThumbnailBinding;
import com.cg.filescanner.util.ScanStorageRepository;

import java.util.ArrayList;
import java.util.List;

public class PageThumbnailAdapter extends RecyclerView.Adapter<PageThumbnailAdapter.ThumbViewHolder> {

    public interface OnPageSelectedListener {
        void onPageSelected(int index);
    }

    private final List<String> pagePaths = new ArrayList<>();
    private final OnPageSelectedListener listener;
    private int selectedIndex = 0;

    public PageThumbnailAdapter(OnPageSelectedListener listener) {
        this.listener = listener;
    }

    public void submitPages(List<String> paths, int selectedIdx) {
        pagePaths.clear();
        if (paths != null) {
            pagePaths.addAll(paths);
        }
        this.selectedIndex = Math.max(0, Math.min(selectedIdx, Math.max(0, pagePaths.size() - 1)));
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ThumbViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemPageThumbnailBinding binding = ItemPageThumbnailBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ThumbViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ThumbViewHolder holder, int position) {
        String path = pagePaths.get(position);
        Bitmap thumb = ScanStorageRepository.decodeSampledBitmap(path, 200);
        holder.binding.ivPageThumb.setImageBitmap(thumb);
        holder.binding.tvPageNumber.setText(String.valueOf(position + 1));

        int strokeColor = ContextCompat.getColor(
                holder.itemView.getContext(),
                position == selectedIndex ? R.color.primary : R.color.divider);
        holder.binding.cardPageThumb.setStrokeColor(strokeColor);

        holder.itemView.setOnClickListener(v -> listener.onPageSelected(holder.getAdapterPosition()));
    }

    @Override
    public int getItemCount() {
        return pagePaths.size();
    }

    static class ThumbViewHolder extends RecyclerView.ViewHolder {
        final ItemPageThumbnailBinding binding;

        ThumbViewHolder(ItemPageThumbnailBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
