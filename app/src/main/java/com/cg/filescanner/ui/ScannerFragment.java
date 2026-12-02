package com.cg.filescanner.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cg.filescanner.databinding.FragmentScannerBinding;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.ui.adapter.DocumentListAdapter;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ScannerFragment extends Fragment implements DocumentListAdapter.DocumentActionListener {

    private FragmentScannerBinding binding;
    private ScanStorageRepository repository;
    private DocumentListAdapter adapter;
    private final List<ScannedDocument> allDocuments = new ArrayList<>();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    importImageUri(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentScannerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repository = new ScanStorageRepository(requireContext());
        adapter = new DocumentListAdapter(this);

        binding.rvDocuments.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvDocuments.setAdapter(adapter);

        binding.btnScanDocument.setOnClickListener(v -> openCamera(CameraScanActivity.MODE_DOCUMENT));
        binding.btnScanIdCard.setOnClickListener(v -> openCamera(CameraScanActivity.MODE_ID_CARD));
        binding.btnImportImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        binding.btnCompressFile.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CompressFileActivity.class)));

        binding.etSearchDocuments.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterDocuments(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshDocuments();
    }

    private void openCamera(String mode) {
        Intent intent = new Intent(requireContext(), CameraScanActivity.class);
        intent.putExtra(CameraScanActivity.EXTRA_SCAN_MODE, mode);
        startActivity(intent);
    }

    private void importImageUri(Uri uri) {
        ioExecutor.execute(() -> {
            try {
                File cached = repository.copyUriToCacheImage(uri, "import_");
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    Intent cropIntent = new Intent(requireContext(), CropEnhanceActivity.class);
                    cropIntent.putExtra(CropEnhanceActivity.EXTRA_IMAGE_PATH, cached.getAbsolutePath());
                    startActivity(cropIntent);
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> Toast.makeText(
                        requireContext(), "Unable to import image: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void refreshDocuments() {
        if (binding == null) return;
        allDocuments.clear();
        allDocuments.addAll(repository.loadDocuments());
        String query = binding.etSearchDocuments.getText() != null
                ? binding.etSearchDocuments.getText().toString()
                : "";
        filterDocuments(query);
    }

    private void filterDocuments(String query) {
        if (binding == null) return;
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<ScannedDocument> filtered = new ArrayList<>();
        for (ScannedDocument doc : allDocuments) {
            if (q.isEmpty() || doc.getTitle().toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(doc);
            }
        }
        adapter.submitList(filtered);
        binding.tvEmptyDocuments.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onOpenDocument(ScannedDocument doc) {
        Intent intent = new Intent(requireContext(), DocumentReviewActivity.class);
        intent.putExtra(DocumentReviewActivity.EXTRA_DOC_ID, doc.getId());
        startActivity(intent);
    }

    @Override
    public void onOcrDocument(ScannedDocument doc) {
        Intent intent = new Intent(requireContext(), OcrTextActivity.class);
        intent.putExtra(OcrTextActivity.EXTRA_DOC_ID, doc.getId());
        startActivity(intent);
    }

    @Override
    public void onExportDocument(ScannedDocument doc) {
        onOpenDocument(doc);
    }

    @Override
    public void onDeleteDocument(ScannedDocument doc) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Document")
                .setMessage("Delete \"" + doc.getTitle() + "\" permanently?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    repository.deleteDocument(doc.getId());
                    refreshDocuments();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdown();
    }
}
