package com.cg.filescanner.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.databinding.ActivityTextWordEditorBinding;
import com.cg.filescanner.engine.DocxReaderWriter;
import com.cg.filescanner.util.DeviceFilesRepository;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TextWordEditorActivity extends AppCompatActivity {

    private ActivityTextWordEditorBinding binding;
    private DeviceFilesRepository filesRepo;
    private ScanStorageRepository scanRepo;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private String fileName;
    private String filePath;
    private String fileUri;
    private String fileMime;
    private boolean isDocx;
    private boolean isLegacyDoc;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTextWordEditorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarTextEditor.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarTextEditor.setNavigationOnClickListener(v -> finish());

        filesRepo = new DeviceFilesRepository(this);
        scanRepo = new ScanStorageRepository(this);

        fileName = getIntent().getStringExtra("file_name");
        filePath = getIntent().getStringExtra("file_path");
        fileUri = getIntent().getStringExtra("file_uri");
        fileMime = getIntent().getStringExtra("file_mime");
        if (fileName == null) fileName = "document.txt";

        String lower = fileName.toLowerCase(Locale.ROOT);
        isDocx = lower.endsWith(".docx");
        isLegacyDoc = lower.endsWith(".doc");

        binding.toolbarTextEditor.setTitle(fileName);
        setupButtons();
        loadContent();
    }

    private void setupButtons() {
        binding.btnSaveExisting.setOnClickListener(v -> saveChanges(true));
        binding.btnSaveCopy.setOnClickListener(v -> saveChanges(false));
        binding.btnShareEdited.setOnClickListener(v -> {
            Intent openIntent = filesRepo.buildOpenExternalIntent(filePath, fileUri, fileMime);
            if (openIntent != null) {
                startActivity(openIntent);
            }
        });
    }

    private void loadContent() {
        binding.progressTextEditor.setVisibility(View.VISIBLE);
        if (isLegacyDoc) {
            binding.progressTextEditor.setVisibility(View.GONE);
            binding.tvEditorInfo.setText("Legacy binary .doc format detected. Tap Open to view externally or Save Copy as .docx.");
            binding.etFileContent.setHint("Type content here to save as .docx copy...");
            return;
        }

        worker.execute(() -> {
            try {
                String content;
                try (InputStream in = filesRepo.openInput(filePath, fileUri)) {
                    if (isDocx) {
                        content = DocxReaderWriter.readText(in);
                    } else {
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            baos.write(buf, 0, n);
                        }
                        content = baos.toString(StandardCharsets.UTF_8);
                    }
                }
                runOnUiThread(() -> {
                    binding.progressTextEditor.setVisibility(View.GONE);
                    binding.etFileContent.setText(content);
                    binding.tvEditorInfo.setText((isDocx ? "Word (.docx)" : "Text File")
                            + " • Edit and tap Save Original or Save Copy.");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressTextEditor.setVisibility(View.GONE);
                    binding.tvEditorInfo.setText("Error reading file: " + e.getMessage());
                });
            }
        });
    }

    private void saveChanges(boolean overwriteOriginal) {
        String updatedText = binding.etFileContent.getText() != null
                ? binding.etFileContent.getText().toString()
                : "";

        binding.btnSaveExisting.setEnabled(false);
        binding.btnSaveCopy.setEnabled(false);
        binding.progressTextEditor.setVisibility(View.VISIBLE);

        worker.execute(() -> {
            try {
                if (overwriteOriginal && !isLegacyDoc) {
                    if (isDocx) {
                        byte[] existingZipBytes = readAllSafely();
                        try (OutputStream out = filesRepo.openOutputForOverwrite(filePath, fileUri)) {
                            DocxReaderWriter.writeEditedDocx(
                                    existingZipBytes != null ? new java.io.ByteArrayInputStream(existingZipBytes) : null,
                                    out,
                                    updatedText);
                        }
                    } else {
                        try (OutputStream out = filesRepo.openOutputForOverwrite(filePath, fileUri)) {
                            out.write(updatedText.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                    runOnUiThread(() -> {
                        enableButtons();
                        Toast.makeText(this, "Saved changes to original file!", Toast.LENGTH_LONG).show();
                    });
                } else {
                    String copyName = isLegacyDoc
                            ? DeviceFilesRepository.replaceExtension(
                                    DeviceFilesRepository.insertCopySuffix(fileName, "_copy"), "docx")
                            : DeviceFilesRepository.insertCopySuffix(fileName, "_copy");
                    File copyFile = filesRepo.createCopyTarget(filePath, copyName);
                    if (isDocx || isLegacyDoc) {
                        byte[] existingZipBytes = isDocx ? readAllSafely() : null;
                        try (FileOutputStream fos = new FileOutputStream(copyFile)) {
                            DocxReaderWriter.writeEditedDocx(
                                    existingZipBytes != null ? new java.io.ByteArrayInputStream(existingZipBytes) : null,
                                    fos,
                                    updatedText);
                        }
                        scanRepo.saveFileToDownloads(copyFile,
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
                    } else {
                        try (FileOutputStream fos = new FileOutputStream(copyFile)) {
                            fos.write(updatedText.getBytes(StandardCharsets.UTF_8));
                        }
                        scanRepo.saveFileToDownloads(copyFile, "text/plain");
                    }
                    runOnUiThread(() -> {
                        enableButtons();
                        Toast.makeText(this,
                                "Copy saved: " + copyFile.getName() + " (also in Downloads/FileScannerReader)",
                                Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    enableButtons();
                    Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private byte[] readAllSafely() {
        try (InputStream in = filesRepo.openInput(filePath, fileUri)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private void enableButtons() {
        binding.btnSaveExisting.setEnabled(true);
        binding.btnSaveCopy.setEnabled(true);
        binding.progressTextEditor.setVisibility(View.GONE);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
