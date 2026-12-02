package com.cg.filescanner.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.ActivityCameraScanBinding;
import com.cg.filescanner.engine.ScanEnhancer;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.util.ScanStorageRepository;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CameraScanActivity extends AppCompatActivity {

    public static final String EXTRA_SCAN_MODE = "scan_mode";
    public static final String EXTRA_TARGET_DOC_ID = "target_doc_id";
    public static final String MODE_DOCUMENT = "DOCUMENT";
    public static final String MODE_ID_CARD = "ID_CARD";
    public static final String MODE_BATCH = "BATCH";

    private ActivityCameraScanBinding binding;
    private ScanStorageRepository repository;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();

    private ImageCapture imageCapture;
    private Camera camera;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;
    private boolean gridEnabled = true;

    private String scanMode = MODE_DOCUMENT;
    private String targetDocId;
    private String idFrontPath;
    private final List<String> batchPaths = new ArrayList<>();

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    Toast.makeText(this, R.string.camera_permission_needed, Toast.LENGTH_LONG).show();
                    finish();
                }
            });

    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::handleGalleryImport);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCameraScanBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repository = new ScanStorageRepository(this);
        String passedMode = getIntent().getStringExtra(EXTRA_SCAN_MODE);
        if (passedMode != null) {
            scanMode = passedMode;
        }
        targetDocId = getIntent().getStringExtra(EXTRA_TARGET_DOC_ID);

        setupUiControls();
        applyModeUi();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupUiControls() {
        binding.btnCloseCamera.setOnClickListener(v -> finish());

        binding.btnToggleFlash.setOnClickListener(v -> {
            if (flashMode == ImageCapture.FLASH_MODE_OFF) {
                flashMode = ImageCapture.FLASH_MODE_ON;
                binding.btnToggleFlash.setText("Flash: On");
            } else if (flashMode == ImageCapture.FLASH_MODE_ON) {
                flashMode = ImageCapture.FLASH_MODE_AUTO;
                binding.btnToggleFlash.setText("Flash: Auto");
            } else {
                flashMode = ImageCapture.FLASH_MODE_OFF;
                binding.btnToggleFlash.setText("Flash: Off");
            }
            if (imageCapture != null) {
                imageCapture.setFlashMode(flashMode);
            }
        });

        binding.btnToggleGrid.setOnClickListener(v -> {
            gridEnabled = !gridEnabled;
            binding.gridOverlay.setShowGrid(gridEnabled);
            binding.btnToggleGrid.setText(gridEnabled ? "Grid: On" : "Grid: Off");
        });

        if (MODE_ID_CARD.equals(scanMode)) {
            binding.toggleScanMode.check(R.id.btnModeIdCard);
        } else if (MODE_BATCH.equals(scanMode)) {
            binding.toggleScanMode.check(R.id.btnModeBatch);
        } else {
            binding.toggleScanMode.check(R.id.btnModeDocument);
        }

        binding.toggleScanMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            idFrontPath = null;
            if (checkedId == R.id.btnModeIdCard) {
                scanMode = MODE_ID_CARD;
            } else if (checkedId == R.id.btnModeBatch) {
                scanMode = MODE_BATCH;
            } else {
                scanMode = MODE_DOCUMENT;
            }
            applyModeUi();
        });

        binding.btnCapture.setOnClickListener(v -> captureFrame());
        binding.btnCameraGallery.setOnClickListener(v -> galleryLauncher.launch("image/*"));
        binding.btnBatchDone.setOnClickListener(v -> finishBatchScan());

        binding.previewView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && camera != null) {
                MeteringPoint point = binding.previewView.getMeteringPointFactory()
                        .createPoint(event.getX(), event.getY());
                camera.getCameraControl().startFocusAndMetering(
                        new FocusMeteringAction.Builder(point).build());
            }
            return true;
        });
    }

    private void applyModeUi() {
        binding.gridOverlay.setIdCardMode(MODE_ID_CARD.equals(scanMode));
        if (MODE_ID_CARD.equals(scanMode)) {
            binding.tvScanModeHint.setText(idFrontPath == null ? "ID Card: Scan FRONT" : "ID Card: Scan BACK");
        } else if (MODE_BATCH.equals(scanMode)) {
            binding.tvScanModeHint.setText("Batch Multi-Page Scan");
        } else {
            binding.tvScanModeHint.setText("Document Scan");
        }
        updateBatchDoneButton();
    }

    private void updateBatchDoneButton() {
        int count = batchPaths.size();
        binding.btnBatchDone.setText("Done (" + count + ")");
        binding.btnBatchDone.setEnabled(count > 0);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = providerFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setFlashMode(flashMode)
                        .build();

                cameraProvider.unbindAll();
                camera = cameraProvider.bindToLifecycle(
                        this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture);
            } catch (Exception e) {
                Toast.makeText(this, "Camera failed to start: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void captureFrame() {
        if (imageCapture == null) {
            return;
        }
        binding.btnCapture.setEnabled(false);
        File outputFile;
        try {
            outputFile = File.createTempFile("cam_scan_", ".jpg", getCacheDir());
        } catch (Exception e) {
            binding.btnCapture.setEnabled(true);
            return;
        }

        ImageCapture.OutputFileOptions opts = new ImageCapture.OutputFileOptions.Builder(outputFile).build();
        imageCapture.takePicture(opts, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                runOnUiThread(() -> {
                    binding.btnCapture.setEnabled(true);
                    handleCapturedImage(outputFile.getAbsolutePath());
                });
            }

            @Override
            public void onError(@NonNull ImageCaptureException exception) {
                runOnUiThread(() -> {
                    binding.btnCapture.setEnabled(true);
                    Toast.makeText(CameraScanActivity.this,
                            "Capture error: " + exception.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void handleGalleryImport(Uri uri) {
        if (uri == null) {
            return;
        }
        cameraExecutor.execute(() -> {
            try {
                File cached = repository.copyUriToCacheImage(uri, "gal_");
                runOnUiThread(() -> handleCapturedImage(cached.getAbsolutePath()));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(
                        this, "Failed to load image: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void handleCapturedImage(String filePath) {
        if (MODE_ID_CARD.equals(scanMode)) {
            if (idFrontPath == null) {
                idFrontPath = filePath;
                applyModeUi();
                Toast.makeText(this, "Front captured! Now scan the BACK side.", Toast.LENGTH_SHORT).show();
            } else {
                mergeIdSidesAndOpenCrop(idFrontPath, filePath);
            }
            return;
        }

        if (MODE_BATCH.equals(scanMode)) {
            batchPaths.add(filePath);
            updateBatchDoneButton();
            Toast.makeText(this, "Page " + batchPaths.size() + " added", Toast.LENGTH_SHORT).show();
            return;
        }

        openCropEnhance(filePath);
    }

    private void mergeIdSidesAndOpenCrop(String frontPath, String backPath) {
        cameraExecutor.execute(() -> {
            Bitmap front = ScanStorageRepository.decodeSampledBitmap(frontPath, 1600);
            Bitmap back = ScanStorageRepository.decodeSampledBitmap(backPath, 1600);
            if (front == null || back == null) {
                runOnUiThread(() -> Toast.makeText(this, "Failed to merge ID images", Toast.LENGTH_SHORT).show());
                return;
            }
            Bitmap merged = ScanEnhancer.mergeIdCardFrontBack(front, back);
            front.recycle();
            back.recycle();

            try {
                File mergedFile = File.createTempFile("id_merged_", ".jpg", getCacheDir());
                try (FileOutputStream fos = new FileOutputStream(mergedFile)) {
                    merged.compress(Bitmap.CompressFormat.JPEG, 94, fos);
                }
                merged.recycle();
                idFrontPath = null;
                runOnUiThread(() -> openCropEnhance(mergedFile.getAbsolutePath()));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void openCropEnhance(String imagePath) {
        Intent intent = new Intent(this, CropEnhanceActivity.class);
        intent.putExtra(CropEnhanceActivity.EXTRA_IMAGE_PATH, imagePath);
        if (targetDocId != null) {
            intent.putExtra(CropEnhanceActivity.EXTRA_TARGET_DOC_ID, targetDocId);
        }
        startActivity(intent);
        finish();
    }

    private void finishBatchScan() {
        if (batchPaths.isEmpty()) {
            return;
        }
        binding.btnBatchDone.setEnabled(false);
        cameraExecutor.execute(() -> {
            try {
                List<Bitmap> pages = new ArrayList<>();
                for (String path : batchPaths) {
                    Bitmap raw = ScanStorageRepository.decodeSampledBitmap(path, 2000);
                    if (raw != null) {
                        Bitmap enhanced = ScanEnhancer.enhance(
                                raw, com.cg.filescanner.model.ScanFilterMode.MAGIC_COLOR, 50, 55, 35);
                        raw.recycle();
                        pages.add(enhanced);
                    }
                }
                ScannedDocument doc = repository.createDocumentWithPages(null, pages);
                for (Bitmap b : pages) {
                    b.recycle();
                }
                runOnUiThread(() -> {
                    Intent review = new Intent(this, DocumentReviewActivity.class);
                    review.putExtra(DocumentReviewActivity.EXTRA_DOC_ID, doc.getId());
                    startActivity(review);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.btnBatchDone.setEnabled(true);
                    Toast.makeText(this, "Batch save failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
    }
}
