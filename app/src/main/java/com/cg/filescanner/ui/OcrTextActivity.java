package com.cg.filescanner.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.databinding.ActivityOcrTextBinding;
import com.cg.filescanner.engine.DocxWriter;
import com.cg.filescanner.engine.LocalDocumentAiEngine;
import com.cg.filescanner.engine.OcrEngine;
import com.cg.filescanner.model.ExportFormat;
import com.cg.filescanner.model.ScannedDocument;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OcrTextActivity extends AppCompatActivity {

    public static final String EXTRA_DOC_ID = "doc_id";

    private ActivityOcrTextBinding binding;
    private ScanStorageRepository repository;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ScannedDocument document;
    private LocalDocumentAiEngine.DocumentAnalysis lastAiAnalysis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOcrTextBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarOcr.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarOcr.setNavigationOnClickListener(v -> finish());

        repository = new ScanStorageRepository(this);
        String docId = getIntent().getStringExtra(EXTRA_DOC_ID);
        document = repository.getDocumentById(docId);

        if (document == null || document.getPagePaths().isEmpty()) {
            Toast.makeText(this, "No scanned pages to extract text from", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupActions();
        runOcr();
    }

    private void runOcr() {
        binding.progressOcr.setVisibility(View.VISIBLE);
        binding.tvOcrStatus.setText("Recognizing text from " + document.getPagePaths().size() + " page(s)...");

        worker.execute(() -> {
            try {
                List<File> pageFiles = new ArrayList<>();
                for (String path : document.getPagePaths()) {
                    pageFiles.add(new File(path));
                }
                String text = OcrEngine.extractTextFromPagesBlocking(pageFiles, 2000);
                LocalDocumentAiEngine.DocumentAnalysis analysis = text.isEmpty()
                        ? null
                        : LocalDocumentAiEngine.analyze(text);
                runOnUiThread(() -> {
                    binding.progressOcr.setVisibility(View.GONE);
                    lastAiAnalysis = analysis;
                    if (text.isEmpty()) {
                        binding.tvOcrStatus.setText("No readable text detected. Try improving contrast/sharpness first.");
                    } else {
                        String aiTag = analysis != null
                                ? "AI Detected: " + analysis.category + " (" + analysis.wordCount + " words) — Tap here for AI Summary & Entities"
                                : "Text ready! Long-press to select part of text, then Copy Selected or Copy All.";
                        binding.tvOcrStatus.setText(aiTag);
                        binding.tvOcrStatus.setOnClickListener(v -> showAiInsightsDialog());
                        binding.etExtractedText.setText(text);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressOcr.setVisibility(View.GONE);
                    binding.tvOcrStatus.setText("OCR error: " + e.getMessage());
                });
            }
        });
    }

    private void setupActions() {
        binding.btnOcrSelectAll.setOnClickListener(v -> {
            String full = binding.etExtractedText.getText() != null
                    ? binding.etExtractedText.getText().toString()
                    : "";
            if (full.isEmpty()) {
                return;
            }
            binding.etExtractedText.requestFocus();
            binding.etExtractedText.selectAll();
        });

        binding.btnOcrCopySelected.setOnClickListener(v -> {
            String full = binding.etExtractedText.getText() != null
                    ? binding.etExtractedText.getText().toString()
                    : "";
            int start = Math.max(0, binding.etExtractedText.getSelectionStart());
            int end = Math.max(0, binding.etExtractedText.getSelectionEnd());
            if (start > end) {
                int tmp = start;
                start = end;
                end = tmp;
            }
            if (start == end) {
                Toast.makeText(this, "Long-press & drag over text to select, or tap Copy All.",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            String selected = full.substring(start, end);
            copyToClipboard(selected);
        });

        binding.btnOcrCopyAll.setOnClickListener(v -> {
            String full = binding.etExtractedText.getText() != null
                    ? binding.etExtractedText.getText().toString()
                    : "";
            if (full.trim().isEmpty()) {
                Toast.makeText(this, "No text to copy", Toast.LENGTH_SHORT).show();
                return;
            }
            copyToClipboard(full);
        });

        binding.btnOcrExportWord.setOnClickListener(v -> exportTextAsWord());

        binding.btnOcrShare.setOnClickListener(v -> {
            String full = binding.etExtractedText.getText() != null
                    ? binding.etExtractedText.getText().toString()
                    : "";
            if (full.trim().isEmpty()) {
                Toast.makeText(this, "No text to share", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, document.getTitle());
            share.putExtra(Intent.EXTRA_TEXT, full);
            startActivity(Intent.createChooser(share, "Share Extracted Text"));
        });
    }

    private void copyToClipboard(String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Scanned Text", text));
            Toast.makeText(this,
                    "Copied " + text.length() + " characters! Paste anywhere.",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void exportTextAsWord() {
        String full = binding.etExtractedText.getText() != null
                ? binding.etExtractedText.getText().toString()
                : "";
        if (full.trim().isEmpty()) {
            Toast.makeText(this, "No text to save", Toast.LENGTH_SHORT).show();
            return;
        }
        binding.btnOcrExportWord.setEnabled(false);
        worker.execute(() -> {
            try {
                byte[] docxBytes = DocxWriter.writeTextOnlyDocxBytes(document.getTitle(), full);
                String safeName = document.getTitle().replaceAll("[^a-zA-Z0-9._-]", "_");
                File out = new File(repository.getExportsDir(),
                        safeName + "_text_" + System.currentTimeMillis() + ".docx");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(docxBytes);
                }
                repository.saveFileToDownloads(out, ExportFormat.WORD.getMimeType());
                runOnUiThread(() -> {
                    binding.btnOcrExportWord.setEnabled(true);
                    Toast.makeText(this, "Word document saved to Downloads/FileScanner", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.btnOcrExportWord.setEnabled(true);
                    Toast.makeText(this, "Failed to save Word file: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showAiInsightsDialog() {
        String currentText = binding.etExtractedText.getText() != null
                ? binding.etExtractedText.getText().toString()
                : "";
        LocalDocumentAiEngine.DocumentAnalysis analysis = currentText.trim().isEmpty()
                ? lastAiAnalysis
                : LocalDocumentAiEngine.analyze(currentText);
        if (analysis == null) return;
        String report = analysis.formatReport();
        new AlertDialog.Builder(this)
                .setTitle("On-Device AI Document Insights")
                .setMessage(report)
                .setPositiveButton("Copy Report", (d, w) -> copyToClipboard(report))
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
