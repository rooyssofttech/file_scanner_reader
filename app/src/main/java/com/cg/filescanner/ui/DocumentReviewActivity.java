package com.cg.filescanner.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.ActivityDocumentReviewBinding;
import com.cg.filescanner.engine.DocumentExporter;
import com.cg.filescanner.model.ExportFormat;
import com.cg.filescanner.model.ImageOutputFormat;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.ui.adapter.PageThumbnailAdapter;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DocumentReviewActivity extends AppCompatActivity {

    public static final String EXTRA_DOC_ID = "doc_id";

    private ActivityDocumentReviewBinding binding;
    private ScanStorageRepository repository;
    private PageThumbnailAdapter thumbAdapter;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private ScannedDocument document;
    private int selectedIndex = 0;
    private ExportFormat exportFormat = ExportFormat.PDF;
    private int jpegQuality = 75;
    private float scaleFactor = 0.75f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityDocumentReviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarReview.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarReview.setNavigationOnClickListener(v -> finish());
        binding.toolbarReview.setOnClickListener(v -> showRenameDialog());

        repository = new ScanStorageRepository(this);
        thumbAdapter = new PageThumbnailAdapter(index -> {
            if (index >= 0 && document != null && index < document.getPagePaths().size()) {
                selectedIndex = index;
                renderSelectedPage();
            }
        });

        binding.rvPageThumbnails.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        binding.rvPageThumbnails.setAdapter(thumbAdapter);

        setupControls();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadDocument();
    }

    private void loadDocument() {
        String docId = getIntent().getStringExtra(EXTRA_DOC_ID);
        document = repository.getDocumentById(docId);
        if (document == null || document.getPagePaths().isEmpty()) {
            Toast.makeText(this, "Document not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (selectedIndex >= document.getPagePaths().size()) {
            selectedIndex = document.getPagePaths().size() - 1;
        }
        binding.toolbarReview.setTitle(document.getTitle() + " (Tap to rename)");
        renderSelectedPage();
    }

    private void renderSelectedPage() {
        List<String> pages = document.getPagePaths();
        if (pages.isEmpty()) {
            return;
        }
        String currentPath = pages.get(selectedIndex);
        Bitmap preview = ScanStorageRepository.decodeSampledBitmap(currentPath, 1600);
        binding.ivSelectedPage.setImageBitmap(preview);
        binding.tvPageIndicator.setText("Page " + (selectedIndex + 1) + " / " + pages.size());
        thumbAdapter.submitPages(pages, selectedIndex);
    }

    private void setupControls() {
        binding.btnAddPageCamera.setOnClickListener(v -> {
            if (document == null) return;
            Intent intent = new Intent(this, CameraScanActivity.class);
            intent.putExtra(CameraScanActivity.EXTRA_SCAN_MODE, CameraScanActivity.MODE_DOCUMENT);
            intent.putExtra(CameraScanActivity.EXTRA_TARGET_DOC_ID, document.getId());
            startActivity(intent);
        });

        binding.btnEnhancePage.setOnClickListener(v -> {
            if (document == null || document.getPagePaths().isEmpty()) return;
            Intent intent = new Intent(this, CropEnhanceActivity.class);
            intent.putExtra(CropEnhanceActivity.EXTRA_IMAGE_PATH, document.getPagePaths().get(selectedIndex));
            intent.putExtra(CropEnhanceActivity.EXTRA_TARGET_DOC_ID, document.getId());
            intent.putExtra(CropEnhanceActivity.EXTRA_REPLACE_INDEX, selectedIndex);
            startActivity(intent);
        });

        binding.btnMovePageLeft.setOnClickListener(v -> moveSelectedPage(-1));
        binding.btnMovePageRight.setOnClickListener(v -> moveSelectedPage(1));
        binding.btnDeletePage.setOnClickListener(v -> deleteSelectedPage());

        binding.btnExtractCopyText.setOnClickListener(v -> {
            if (document == null) return;
            Intent ocrIntent = new Intent(this, OcrTextActivity.class);
            ocrIntent.putExtra(OcrTextActivity.EXTRA_DOC_ID, document.getId());
            startActivity(ocrIntent);
        });

        binding.chipGroupExportFormat.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipFormatImage) exportFormat = ExportFormat.IMAGE;
            else if (id == R.id.chipFormatWord) exportFormat = ExportFormat.WORD;
            else exportFormat = ExportFormat.PDF;

            binding.cbIncludeOcrInWord.setVisibility(exportFormat == ExportFormat.WORD ? View.VISIBLE : View.GONE);
            binding.cbPdfPageNumbers.setVisibility(exportFormat == ExportFormat.PDF ? View.VISIBLE : View.GONE);
        });
        binding.cbIncludeOcrInWord.setVisibility(View.GONE);

        binding.chipGroupCompression.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipCompNone) {
                jpegQuality = 95;
                scaleFactor = 1.0f;
            } else if (id == R.id.chipCompStrong) {
                jpegQuality = 40;
                scaleFactor = 0.50f;
            } else {
                jpegQuality = 75;
                scaleFactor = 0.75f;
            }
            binding.seekExportQuality.setProgress(jpegQuality - 15);
            updateQualityLabel();
        });

        binding.seekExportQuality.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    jpegQuality = 15 + progress;
                    scaleFactor = 0.35f + (progress / 80f) * 0.65f;
                    updateQualityLabel();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        updateQualityLabel();

        binding.btnExportSave.setOnClickListener(v -> runExport(false));
        binding.btnExportShare.setOnClickListener(v -> runExport(true));
    }

    private void updateQualityLabel() {
        binding.tvQualityValue.setText(String.format(
                Locale.US, "Quality: %d%% | Resolution Scale: %d%%",
                jpegQuality, Math.round(scaleFactor * 100f)));
    }

    private void moveSelectedPage(int delta) {
        if (document == null) return;
        List<String> pages = document.getPagePaths();
        int target = selectedIndex + delta;
        if (target < 0 || target >= pages.size()) {
            return;
        }
        Collections.swap(pages, selectedIndex, target);
        selectedIndex = target;
        repository.updateDocument(document);
        renderSelectedPage();
    }

    private void deleteSelectedPage() {
        if (document == null) return;
        List<String> pages = document.getPagePaths();
        if (pages.size() <= 1) {
            Toast.makeText(this, "A document must have at least 1 page.", Toast.LENGTH_SHORT).show();
            return;
        }
        String removed = pages.remove(selectedIndex);
        //noinspection ResultOfMethodCallIgnored
        new File(removed).delete();
        if (selectedIndex >= pages.size()) {
            selectedIndex = pages.size() - 1;
        }
        repository.updateDocument(document);
        renderSelectedPage();
    }

    private void showRenameDialog() {
        if (document == null) return;
        final EditText input = new EditText(this);
        input.setText(document.getTitle());
        input.setSelection(document.getTitle().length());
        new AlertDialog.Builder(this)
                .setTitle("Rename Document")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String title = input.getText().toString().trim();
                    if (!title.isEmpty()) {
                        document.setTitle(title);
                        repository.updateDocument(document);
                        binding.toolbarReview.setTitle(title + " (Tap to rename)");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runExport(boolean shareAfterExport) {
        if (document == null) return;
        if (exportFormat == ExportFormat.IMAGE) {
            ImageOutputFormat[] formats = ImageOutputFormat.values();
            String[] labels = new String[formats.length];
            for (int i = 0; i < formats.length; i++) {
                labels[i] = formats[i].getDisplayLabel();
            }
            new AlertDialog.Builder(this)
                    .setTitle("Choose Image Format")
                    .setItems(labels, (dialog, which) -> executeExport(shareAfterExport, formats[which]))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        executeExport(shareAfterExport, ImageOutputFormat.JPEG);
    }

    private void executeExport(boolean shareAfterExport, ImageOutputFormat imageFormat) {
        binding.btnExportSave.setEnabled(false);
        binding.btnExportShare.setEnabled(false);
        binding.progressExport.setVisibility(View.VISIBLE);

        final List<File> pageFiles = new ArrayList<>();
        for (String path : document.getPagePaths()) {
            pageFiles.add(new File(path));
        }

        final String safeName = document.getTitle().replaceAll("[^a-zA-Z0-9._-]", "_");
        final ExportFormat fmt = exportFormat;
        final int quality = jpegQuality;
        final float scale = scaleFactor;
        final boolean includeOcr = binding.cbIncludeOcrInWord.isChecked();
        final boolean includePageNums = binding.cbPdfPageNumbers.isChecked();

        worker.execute(() -> {
            try {
                File exportsDir = repository.getExportsDir();
                DocumentExporter.ExportResult result;
                String outMime;
                if (fmt == ExportFormat.PDF) {
                    File outPdf = new File(exportsDir, safeName + "_" + System.currentTimeMillis() + ".pdf");
                    result = DocumentExporter.exportPdf(pageFiles, outPdf, quality, scale, includePageNums);
                    outMime = fmt.getMimeType();
                } else if (fmt == ExportFormat.WORD) {
                    File outDocx = new File(exportsDir, safeName + "_" + System.currentTimeMillis() + ".docx");
                    result = DocumentExporter.exportWord(
                            pageFiles, outDocx, document.getTitle(), quality, scale, includeOcr);
                    outMime = fmt.getMimeType();
                } else {
                    result = DocumentExporter.exportImages(
                            pageFiles, exportsDir, safeName + "_" + System.currentTimeMillis(),
                            quality, scale, imageFormat);
                    outMime = imageFormat.getMimeType();
                }

                if (!shareAfterExport) {
                    for (File f : result.files) {
                        repository.saveFileToDownloads(f, outMime);
                    }
                }

                long savedPct = result.sourceBytes > 0
                        ? Math.max(0, Math.round((1.0 - ((double) result.exportedBytes / result.sourceBytes)) * 100.0))
                        : 0;
                String formatLabel = fmt == ExportFormat.IMAGE ? imageFormat.name() : fmt.name();
                String summary = String.format(
                        Locale.US,
                        "Exported %s (%d file%s) • Source: %s -> Output: %s (%d%% smaller)",
                        formatLabel,
                        result.files.size(),
                        result.files.size() == 1 ? "" : "s",
                        ScanStorageRepository.formatBytes(result.sourceBytes),
                        ScanStorageRepository.formatBytes(result.exportedBytes),
                        savedPct);

                final String finalMime = outMime;
                runOnUiThread(() -> {
                    binding.btnExportSave.setEnabled(true);
                    binding.btnExportShare.setEnabled(true);
                    binding.progressExport.setVisibility(View.GONE);
                    binding.tvExportResult.setVisibility(View.VISIBLE);
                    binding.tvExportResult.setText(summary);

                    if (shareAfterExport) {
                        startActivity(repository.buildShareIntent(result.files, finalMime));
                    } else {
                        Toast.makeText(this, "Saved to Downloads/FileScannerReader", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.btnExportSave.setEnabled(true);
                    binding.btnExportShare.setEnabled(true);
                    binding.progressExport.setVisibility(View.GONE);
                    Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
