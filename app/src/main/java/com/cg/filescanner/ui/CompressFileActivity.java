package com.cg.filescanner.ui;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.ActivityCompressFileBinding;
import com.cg.filescanner.engine.FileCompressor;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.File;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CompressFileActivity extends AppCompatActivity {

    private ActivityCompressFileBinding binding;
    private ScanStorageRepository repository;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Uri selectedUri;
    private String selectedName;
    private File compressedOutputFile;
    private String compressedMimeType = "*/*";

    private int jpegQuality = 65;
    private float scaleFactor = 0.70f;
    private int targetDpi = 150;

    private final ActivityResultLauncher<String[]> openFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    onFilePicked(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCompressFileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarCompress.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarCompress.setNavigationOnClickListener(v -> finish());

        repository = new ScanStorageRepository(this);
        setupControls();
    }

    private void setupControls() {
        binding.btnPickFileToCompress.setOnClickListener(v -> openFileLauncher.launch(new String[]{
                "application/pdf",
                "image/*",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        }));

        binding.chipGroupFileCompressPreset.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipFileLow) {
                jpegQuality = 85;
                scaleFactor = 0.90f;
            } else if (id == R.id.chipFileHigh) {
                jpegQuality = 40;
                scaleFactor = 0.45f;
            } else {
                jpegQuality = 65;
                scaleFactor = 0.70f;
            }
            binding.seekCompressQuality.setProgress(jpegQuality - 15);
            updateQualityLabel();
        });

        binding.chipGroupDpi.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipDpi72) {
                targetDpi = 72;
            } else if (id == R.id.chipDpi300) {
                targetDpi = 300;
            } else {
                targetDpi = 150;
            }
            updateQualityLabel();
        });

        binding.seekCompressQuality.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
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

        binding.btnRunCompress.setOnClickListener(v -> runCompression());

        binding.btnCompressSaveDownloads.setOnClickListener(v -> {
            if (compressedOutputFile == null) return;
            worker.execute(() -> {
                try {
                    repository.saveFileToDownloads(compressedOutputFile, compressedMimeType);
                    runOnUiThread(() -> Toast.makeText(
                            this, "Saved to Downloads/FileScanner", Toast.LENGTH_LONG).show());
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(
                            this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            });
        });

        binding.btnCompressShare.setOnClickListener(v -> {
            if (compressedOutputFile == null) return;
            startActivity(repository.buildShareIntent(
                    Collections.singletonList(compressedOutputFile), compressedMimeType));
        });
    }

    private void onFilePicked(Uri uri) {
        selectedUri = uri;
        selectedName = repository.getDisplayName(uri);
        compressedOutputFile = null;
        binding.layoutCompressOutputActions.setVisibility(View.GONE);
        binding.tvCompressResult.setVisibility(View.GONE);

        String lower = selectedName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            compressedMimeType = "application/pdf";
        } else if (lower.endsWith(".docx")) {
            compressedMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        } else {
            compressedMimeType = "image/jpeg";
        }

        binding.tvSelectedFileInfo.setText("Selected: " + selectedName);
        binding.btnRunCompress.setEnabled(true);
    }

    private void updateQualityLabel() {
        binding.tvCompressQualityLabel.setText(String.format(
                Locale.US, "Quality: %d%% | Image Scale: %d%% | Output: %d DPI",
                jpegQuality, Math.round(scaleFactor * 100f), targetDpi));
    }

    private void runCompression() {
        if (selectedUri == null || selectedName == null) return;
        binding.btnRunCompress.setEnabled(false);
        binding.progressCompress.setVisibility(View.VISIBLE);
        binding.layoutCompressOutputActions.setVisibility(View.GONE);

        final int quality = jpegQuality;
        final float scale = scaleFactor;
        final int dpi = targetDpi;

        worker.execute(() -> {
            try {
                FileCompressor.CompressResult result = FileCompressor.compressUri(
                        this, selectedUri, selectedName, repository.getExportsDir(), quality, scale, dpi);
                compressedOutputFile = result.outputFile;

                long savedPct = result.originalBytes > 0
                        ? Math.max(0, Math.round((1.0 - ((double) result.compressedBytes / result.originalBytes)) * 100.0))
                        : 0;
                String msg = String.format(
                        Locale.US,
                        "Done: %s\nOriginal: %s -> Compressed: %s (%d%% smaller)",
                        result.outputFile.getName(),
                        ScanStorageRepository.formatBytes(result.originalBytes),
                        ScanStorageRepository.formatBytes(result.compressedBytes),
                        savedPct);

                runOnUiThread(() -> {
                    binding.btnRunCompress.setEnabled(true);
                    binding.progressCompress.setVisibility(View.GONE);
                    binding.tvCompressResult.setVisibility(View.VISIBLE);
                    binding.tvCompressResult.setText(msg);
                    binding.layoutCompressOutputActions.setVisibility(View.VISIBLE);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.btnRunCompress.setEnabled(true);
                    binding.progressCompress.setVisibility(View.GONE);
                    Toast.makeText(this, "Compression failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
