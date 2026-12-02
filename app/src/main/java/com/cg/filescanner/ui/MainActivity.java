package com.cg.filescanner.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cg.filescanner.databinding.ActivityMainBinding;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.ui.adapter.DocumentListAdapter;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements DocumentListAdapter.DocumentActionListener {

    private ActivityMainBinding binding;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repository = new ScanStorageRepository(this);
        adapter = new DocumentListAdapter(this);

        binding.rvDocuments.setLayoutManager(new LinearLayoutManager(this));
        binding.rvDocuments.setAdapter(adapter);

        binding.btnScanDocument.setOnClickListener(v -> openCamera(CameraScanActivity.MODE_DOCUMENT));
        binding.btnScanIdCard.setOnClickListener(v -> openCamera(CameraScanActivity.MODE_ID_CARD));
        binding.btnImportImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        binding.btnCompressFile.setOnClickListener(v ->
                startActivity(new Intent(this, CompressFileActivity.class)));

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
    protected void onResume() {
        super.onResume();
        refreshDocuments();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdown();
    }

    private void openCamera(String mode) {
        Intent intent = new Intent(this, CameraScanActivity.class);
        intent.putExtra(CameraScanActivity.EXTRA_SCAN_MODE, mode);
        startActivity(intent);
    }

    private void importImageUri(Uri uri) {
        ioExecutor.execute(() -> {
            try {
                File cached = repository.copyUriToCacheImage(uri, "import_");
                runOnUiThread(() -> {
                    Intent cropIntent = new Intent(this, CropEnhanceActivity.class);
                    cropIntent.putExtra(CropEnhanceActivity.EXTRA_IMAGE_PATH, cached.getAbsolutePath());
                    startActivity(cropIntent);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(
                        this, "Unable to import image: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void refreshDocuments() {
        allDocuments.clear();
        allDocuments.addAll(repository.loadDocuments());
        String query = binding.etSearchDocuments.getText() != null
                ? binding.etSearchDocuments.getText().toString()
                : "";
        filterDocuments(query);
    }

    private void filterDocuments(String query) {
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
        Intent intent = new Intent(this, DocumentReviewActivity.class);
        intent.putExtra(DocumentReviewActivity.EXTRA_DOC_ID, doc.getId());
        startActivity(intent);
    }

    @Override
    public void onOcrDocument(ScannedDocument doc) {
        Intent intent = new Intent(this, OcrTextActivity.class);
        intent.putExtra(OcrTextActivity.EXTRA_DOC_ID, doc.getId());
        startActivity(intent);
    }

    @Override
    public void onExportDocument(ScannedDocument doc) {
        onOpenDocument(doc);
    }

    @Override
    public void onDeleteDocument(ScannedDocument doc) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Document")
                .setMessage("Delete \"" + doc.getTitle() + "\" permanently?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    repository.deleteDocument(doc.getId());
                    refreshDocuments();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
