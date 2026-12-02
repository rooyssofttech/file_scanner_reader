package com.cg.filescanner.ui.adapter;

import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cg.filescanner.databinding.ItemScannedDocumentBinding;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.util.ScanStorageRepository;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DocumentListAdapter extends RecyclerView.Adapter<DocumentListAdapter.DocViewHolder> {

    public interface DocumentActionListener {
        void onOpenDocument(ScannedDocument doc);
        void onOcrDocument(ScannedDocument doc);
        void onExportDocument(ScannedDocument doc);
        void onDeleteDocument(ScannedDocument doc);
    }

    private final List<ScannedDocument> items = new ArrayList<>();
    private final DocumentActionListener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US);

    public DocumentListAdapter(DocumentActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<ScannedDocument> docs) {
        items.clear();
        if (docs != null) {
            items.addAll(docs);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public DocViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemScannedDocumentBinding binding = ItemScannedDocumentBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new DocViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull DocViewHolder holder, int position) {
        ScannedDocument doc = items.get(position);
        holder.binding.tvDocTitle.setText(doc.getTitle());
        int pageCount = doc.getPagePaths().size();
        String meta = pageCount + (pageCount == 1 ? " page" : " pages")
                + " • " + dateFormat.format(new Date(doc.getUpdatedAt()));
        holder.binding.tvDocMeta.setText(meta);

        if (!doc.getPagePaths().isEmpty()) {
            Bitmap thumb = ScanStorageRepository.decodeSampledBitmap(doc.getPagePaths().get(0), 220);
            holder.binding.ivDocThumbnail.setImageBitmap(thumb);
        } else {
            holder.binding.ivDocThumbnail.setImageDrawable(null);
        }

        holder.itemView.setOnClickListener(v -> listener.onOpenDocument(doc));
        holder.binding.btnQuickOcr.setOnClickListener(v -> listener.onOcrDocument(doc));
        holder.binding.btnQuickExport.setOnClickListener(v -> listener.onExportDocument(doc));
        holder.binding.btnQuickDelete.setOnClickListener(v -> listener.onDeleteDocument(doc));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class DocViewHolder extends RecyclerView.ViewHolder {
        final ItemScannedDocumentBinding binding;

        DocViewHolder(ItemScannedDocumentBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
