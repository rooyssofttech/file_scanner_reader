package com.cg.filescanner.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.ActivityCropEnhanceBinding;
import com.cg.filescanner.engine.ScanEnhancer;
import com.cg.filescanner.model.ScanFilterMode;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.util.ScanStorageRepository;

import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CropEnhanceActivity extends AppCompatActivity {

    public static final String EXTRA_IMAGE_PATH = "image_path";
    public static final String EXTRA_TARGET_DOC_ID = "target_doc_id";
    public static final String EXTRA_REPLACE_INDEX = "replace_index";

    private ActivityCropEnhanceBinding binding;
    private ScanStorageRepository repository;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Bitmap workingBitmap;
    private Bitmap previewBitmap;
    private boolean showingEnhancedPreview = false;

    private ScanFilterMode filterMode = ScanFilterMode.MAGIC_COLOR;
    private String targetDocId;
    private int replaceIndex = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCropEnhanceBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarCrop.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarCrop.setNavigationOnClickListener(v -> finish());

        repository = new ScanStorageRepository(this);
        String imagePath = getIntent().getStringExtra(EXTRA_IMAGE_PATH);
        targetDocId = getIntent().getStringExtra(EXTRA_TARGET_DOC_ID);
        replaceIndex = getIntent().getIntExtra(EXTRA_REPLACE_INDEX, -1);

        if (imagePath == null) {
            Toast.makeText(this, "Missing scan image", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupListeners();
        loadImage(imagePath);
    }

    private void loadImage(String imagePath) {
        binding.progressEnhance.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            Bitmap bmp = ScanStorageRepository.decodeSampledBitmap(imagePath, 2200);
            if (bmp == null) {
                runOnUiThread(() -> {
                    Toast.makeText(this, "Unable to decode scanned image", Toast.LENGTH_SHORT).show();
                    finish();
                });
                return;
            }
            float[] quad = ScanEnhancer.detectDocumentCorners(bmp);
            runOnUiThread(() -> {
                workingBitmap = bmp;
                binding.perspectiveCropView.setImageBitmap(workingBitmap);
                binding.perspectiveCropView.setNormalizedCorners(quad);
                binding.progressEnhance.setVisibility(View.GONE);
            });
        });
    }

    private void setupListeners() {
        binding.btnRotateLeft.setOnClickListener(v -> rotateWorking(-90f));
        binding.btnRotateRight.setOnClickListener(v -> rotateWorking(90f));

        binding.btnAutoDetectCorners.setOnClickListener(v -> {
            if (workingBitmap == null) return;
            showingEnhancedPreview = false;
            updatePreviewVisibility();
            worker.execute(() -> {
                float[] quad = ScanEnhancer.detectDocumentCorners(workingBitmap);
                runOnUiThread(() -> binding.perspectiveCropView.setNormalizedCorners(quad));
            });
        });

        binding.chipGroupFilters.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipBwCrisp) filterMode = ScanFilterMode.BW_CRISP;
            else if (id == R.id.chipGrayscale) filterMode = ScanFilterMode.GRAYSCALE;
            else if (id == R.id.chipOriginal) filterMode = ScanFilterMode.ORIGINAL;
            else filterMode = ScanFilterMode.MAGIC_COLOR;

            if (showingEnhancedPreview) {
                renderEnhancedPreview();
            }
        });

        SeekBar.OnSeekBarChangeListener sliderListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (showingEnhancedPreview) {
                    renderEnhancedPreview();
                }
            }
        };

        binding.seekBrightness.setOnSeekBarChangeListener(sliderListener);
        binding.seekContrast.setOnSeekBarChangeListener(sliderListener);
        binding.seekSharpness.setOnSeekBarChangeListener(sliderListener);

        binding.btnPreviewToggle.setOnClickListener(v -> {
            showingEnhancedPreview = !showingEnhancedPreview;
            updatePreviewVisibility();
            if (showingEnhancedPreview) {
                renderEnhancedPreview();
            }
        });

        binding.btnSaveEnhancedPage.setOnClickListener(v -> applyAndSave());
    }

    private void updatePreviewVisibility() {
        binding.perspectiveCropView.setVisibility(showingEnhancedPreview ? View.GONE : View.VISIBLE);
        binding.ivEnhancedPreview.setVisibility(showingEnhancedPreview ? View.VISIBLE : View.GONE);
        binding.btnPreviewToggle.setText(showingEnhancedPreview ? "Adjust Crop" : "Preview Enhanced");
    }

    private void rotateWorking(float degrees) {
        if (workingBitmap == null) return;
        binding.progressEnhance.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            Bitmap rotated = ScanEnhancer.rotateBitmap(workingBitmap, degrees);
            if (rotated != workingBitmap) {
                workingBitmap.recycle();
                workingBitmap = rotated;
            }
            float[] quad = ScanEnhancer.detectDocumentCorners(workingBitmap);
            runOnUiThread(() -> {
                binding.perspectiveCropView.setImageBitmap(workingBitmap);
                binding.perspectiveCropView.setNormalizedCorners(quad);
                binding.progressEnhance.setVisibility(View.GONE);
                if (showingEnhancedPreview) {
                    renderEnhancedPreview();
                }
            });
        });
    }

    private void renderEnhancedPreview() {
        if (workingBitmap == null) return;
        final float[] quad = binding.perspectiveCropView.getNormalizedCorners();
        final int brightness = binding.seekBrightness.getProgress();
        final int contrast = binding.seekContrast.getProgress();
        final int sharpness = binding.seekSharpness.getProgress();
        final ScanFilterMode mode = filterMode;

        binding.progressEnhance.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            Bitmap warped = ScanEnhancer.warpPerspective(workingBitmap, quad);
            // Downsample preview for instant interactive feedback
            Bitmap scaledPreviewInput = warped.getWidth() > 1100
                    ? Bitmap.createScaledBitmap(warped, 1100,
                    Math.max(100, Math.round(warped.getHeight() * (1100f / warped.getWidth()))), true)
                    : warped;
            if (scaledPreviewInput != warped) {
                warped.recycle();
            }
            Bitmap enhanced = ScanEnhancer.enhance(scaledPreviewInput, mode, brightness, contrast, sharpness);
            scaledPreviewInput.recycle();

            runOnUiThread(() -> {
                if (previewBitmap != null && !previewBitmap.isRecycled()) {
                    previewBitmap.recycle();
                }
                previewBitmap = enhanced;
                binding.ivEnhancedPreview.setImageBitmap(previewBitmap);
                binding.progressEnhance.setVisibility(View.GONE);
            });
        });
    }

    private void applyAndSave() {
        if (workingBitmap == null) return;
        binding.btnSaveEnhancedPage.setEnabled(false);
        binding.progressEnhance.setVisibility(View.VISIBLE);

        final float[] quad = binding.perspectiveCropView.getNormalizedCorners();
        final int brightness = binding.seekBrightness.getProgress();
        final int contrast = binding.seekContrast.getProgress();
        final int sharpness = binding.seekSharpness.getProgress();
        final ScanFilterMode mode = filterMode;

        worker.execute(() -> {
            try {
                Bitmap warped = ScanEnhancer.warpPerspective(workingBitmap, quad);
                Bitmap finalPage = ScanEnhancer.enhance(warped, mode, brightness, contrast, sharpness);
                warped.recycle();

                String resultDocId = targetDocId;
                if (resultDocId == null) {
                    ScannedDocument created = repository.createDocumentWithPages(
                            null, Collections.singletonList(finalPage));
                    resultDocId = created.getId();
                } else {
                    repository.savePageForDocument(resultDocId, finalPage, replaceIndex);
                }
                finalPage.recycle();

                final String openDocId = resultDocId;
                runOnUiThread(() -> {
                    Intent review = new Intent(this, DocumentReviewActivity.class);
                    review.putExtra(DocumentReviewActivity.EXTRA_DOC_ID, openDocId);
                    review.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(review);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.btnSaveEnhancedPage.setEnabled(true);
                    binding.progressEnhance.setVisibility(View.GONE);
                    Toast.makeText(this, "Failed to save scan: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
        if (workingBitmap != null && !workingBitmap.isRecycled()) {
            workingBitmap.recycle();
        }
        if (previewBitmap != null && !previewBitmap.isRecycled()) {
            previewBitmap.recycle();
        }
    }
}
