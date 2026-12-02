package com.cg.filescanner.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.databinding.ActivityPdfViewerBinding;
import com.cg.filescanner.engine.DocxWriter;
import com.cg.filescanner.engine.OcrEngine;
import com.cg.filescanner.model.ExportFormat;
import com.cg.filescanner.ui.view.PdfAnnotatorView;
import com.cg.filescanner.util.DeviceFilesRepository;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.Deflater;

public class PdfViewerAnnotatorActivity extends AppCompatActivity {

    private ActivityPdfViewerBinding binding;
    private DeviceFilesRepository filesRepo;
    private ScanStorageRepository scanRepo;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private String fileName;
    private String filePath;
    private String fileUri;
    private File tempPdfCopy;

    private ParcelFileDescriptor pfd;
    private PdfRenderer pdfRenderer;
    private int currentPageIndex = 0;
    private int totalPages = 0;
    private Bitmap currentBitmap;

    private final Map<Integer, List<PdfAnnotatorView.Stroke>> annotationsByPage = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPdfViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarPdf.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarPdf.setNavigationOnClickListener(v -> finish());

        filesRepo = new DeviceFilesRepository(this);
        scanRepo = new ScanStorageRepository(this);

        fileName = getIntent().getStringExtra("file_name");
        filePath = getIntent().getStringExtra("file_path");
        fileUri = getIntent().getStringExtra("file_uri");
        if (fileName == null) fileName = "document.pdf";
        binding.toolbarPdf.setTitle(fileName);

        setupToolbarActions();
        openPdfDocument();
    }

    private void setupToolbarActions() {
        binding.btnPdfMarkToggle.setOnClickListener(v -> {
            boolean next = !binding.pdfAnnotatorView.isMarkingEnabled();
            binding.pdfAnnotatorView.setMarkingEnabled(next);
            binding.btnPdfMarkToggle.setText(next ? "Mark: On" : "Mark: Off");
        });

        binding.btnPdfHighlight.setOnClickListener(v -> {
            binding.pdfAnnotatorView.setHighlighterStyle();
            binding.pdfAnnotatorView.setMarkingEnabled(true);
            binding.btnPdfMarkToggle.setText("Mark: On");
        });

        binding.btnPdfRedPen.setOnClickListener(v -> {
            binding.pdfAnnotatorView.setRedPenStyle();
            binding.pdfAnnotatorView.setMarkingEnabled(true);
            binding.btnPdfMarkToggle.setText("Mark: On");
        });

        binding.btnPdfUndo.setOnClickListener(v -> binding.pdfAnnotatorView.undoLastStroke());
        binding.btnPdfPrevPage.setOnClickListener(v -> showPage(currentPageIndex - 1));
        binding.btnPdfNextPage.setOnClickListener(v -> showPage(currentPageIndex + 1));

        binding.btnPdfSaveMarked.setOnClickListener(v -> promptSaveMarkedChoice());
        binding.btnPdfToWord.setOnClickListener(v -> convertPdfToWord());
        binding.btnPdfToTxt.setOnClickListener(v -> extractPdfToTxt());
    }

    private void openPdfDocument() {
        binding.progressPdf.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                tempPdfCopy = File.createTempFile("pdf_view_", ".pdf", getCacheDir());
                try (InputStream in = filesRepo.openInput(filePath, fileUri);
                     FileOutputStream out = new FileOutputStream(tempPdfCopy)) {
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = in.read(buf)) != -1) {
                        out.write(buf, 0, len);
                    }
                }
                pfd = ParcelFileDescriptor.open(tempPdfCopy, ParcelFileDescriptor.MODE_READ_ONLY);
                pdfRenderer = new PdfRenderer(pfd);
                totalPages = pdfRenderer.getPageCount();
                runOnUiThread(() -> showPage(0));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    Toast.makeText(this, "Unable to open PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });
    }

    private void showPage(int index) {
        if (pdfRenderer == null || totalPages == 0 || index < 0 || index >= totalPages) {
            return;
        }
        currentPageIndex = index;
        binding.progressPdf.setVisibility(View.VISIBLE);
        binding.btnPdfPrevPage.setEnabled(index > 0);
        binding.btnPdfNextPage.setEnabled(index < totalPages - 1);
        binding.tvPdfPageStatus.setText("Page " + (index + 1) + " / " + totalPages);

        worker.execute(() -> {
            Bitmap rendered = renderPageBitmap(index, 1400);
            List<PdfAnnotatorView.Stroke> strokes = annotationsByPage.computeIfAbsent(index, k -> new ArrayList<>());
            runOnUiThread(() -> {
                if (currentBitmap != null && !currentBitmap.isRecycled()) {
                    currentBitmap.recycle();
                }
                currentBitmap = rendered;
                binding.pdfAnnotatorView.setPageContent(currentBitmap, strokes);
                binding.progressPdf.setVisibility(View.GONE);
            });
        });
    }

    private synchronized Bitmap renderPageBitmap(int pageIdx, int maxWidth) {
        PdfRenderer.Page page = pdfRenderer.openPage(pageIdx);
        try {
            float aspect = (float) page.getHeight() / Math.max(1, page.getWidth());
            int w = Math.max(600, Math.min(maxWidth, page.getWidth() * 2));
            int h = Math.max(600, Math.round(w * aspect));
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(Color.WHITE);
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bmp;
        } finally {
            page.close();
        }
    }

    private void promptSaveMarkedChoice() {
        if (pdfRenderer == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Save Marked PDF")
                .setMessage("Do you want to overwrite the original PDF or save as a new copy?")
                .setPositiveButton("Save Original", (d, w) -> saveMarkedPdf(true))
                .setNegativeButton("Save as New File", (d, w) -> saveMarkedPdf(false))
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void saveMarkedPdf(boolean overwriteOriginal) {
        binding.progressPdf.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            PdfDocument outDoc = new PdfDocument();
            try {
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                for (int i = 0; i < totalPages; i++) {
                    Bitmap pageBmp = renderPageBitmap(i, 1600);
                    List<PdfAnnotatorView.Stroke> strokes = annotationsByPage.get(i);
                    if (strokes != null && !strokes.isEmpty()) {
                        Canvas annotCanvas = new Canvas(pageBmp);
                        PdfAnnotatorView.drawStrokesOnRect(
                                annotCanvas, strokes, new RectF(0, 0, pageBmp.getWidth(), pageBmp.getHeight()));
                    }
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                            pageBmp.getWidth(), pageBmp.getHeight(), i + 1).create();
                    PdfDocument.Page page = outDoc.startPage(info);
                    page.getCanvas().drawBitmap(pageBmp, 0f, 0f, paint);
                    outDoc.finishPage(page);
                    pageBmp.recycle();
                }

                if (overwriteOriginal) {
                    try (OutputStream out = filesRepo.openOutputForOverwrite(filePath, fileUri)) {
                        outDoc.writeTo(out);
                    }
                    runOnUiThread(() -> {
                        binding.progressPdf.setVisibility(View.GONE);
                        Toast.makeText(this, "Saved markings to original PDF!", Toast.LENGTH_LONG).show();
                    });
                } else {
                    String copyName = DeviceFilesRepository.insertCopySuffix(fileName, "_marked");
                    File outFile = filesRepo.createCopyTarget(filePath, copyName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        outDoc.writeTo(fos);
                    }
                    scanRepo.saveFileToDownloads(outFile, "application/pdf");
                    runOnUiThread(() -> {
                        binding.progressPdf.setVisibility(View.GONE);
                        showPostExportDialog("Marked PDF Saved", outFile, "application/pdf");
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            } finally {
                outDoc.close();
            }
        });
    }

    private void convertPdfToWord() {
        if (pdfRenderer == null) return;
        binding.progressPdf.setVisibility(View.VISIBLE);
        Toast.makeText(this, "Converting PDF pages & OCR text to Word (.docx)...", Toast.LENGTH_SHORT).show();

        worker.execute(() -> {
            try {
                List<DocxWriter.PageContent> pages = new ArrayList<>();
                for (int i = 0; i < totalPages; i++) {
                    Bitmap pageBmp = renderPageBitmap(i, 1500);
                    String text = "";
                    try {
                        text = OcrEngine.extractTextBlocking(pageBmp);
                    } catch (Exception ignored) {
                    }
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    pageBmp.compress(Bitmap.CompressFormat.JPEG, 85, baos);
                    pages.add(new DocxWriter.PageContent(
                            baos.toByteArray(), pageBmp.getWidth(), pageBmp.getHeight(), text));
                    pageBmp.recycle();
                }

                String docxName = DeviceFilesRepository.replaceExtension(fileName, "docx");
                File outDocx = new File(scanRepo.getExportsDir(), docxName);
                DocxWriter.writeDocx(outDocx, fileName, pages, Deflater.BEST_COMPRESSION);
                scanRepo.saveFileToDownloads(outDocx, ExportFormat.WORD.getMimeType());

                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    showPostExportDialog("Converted to Word (.docx)", outDocx, ExportFormat.WORD.getMimeType());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    Toast.makeText(this, "PDF to Word failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void extractPdfToTxt() {
        if (pdfRenderer == null) return;
        binding.progressPdf.setVisibility(View.VISIBLE);
        Toast.makeText(this, "Extracting text from PDF to .txt...", Toast.LENGTH_SHORT).show();

        worker.execute(() -> {
            try {
                StringBuilder allText = new StringBuilder();
                for (int i = 0; i < totalPages; i++) {
                    Bitmap pageBmp = renderPageBitmap(i, 1600);
                    String pageText = OcrEngine.extractTextBlocking(pageBmp);
                    pageBmp.recycle();
                    if (totalPages > 1) {
                        if (allText.length() > 0) allText.append("\n\n");
                        allText.append("--- Page ").append(i + 1).append(" ---\n");
                    }
                    allText.append(pageText);
                }

                String txtName = DeviceFilesRepository.replaceExtension(fileName, "txt");
                File outTxt = new File(scanRepo.getExportsDir(), txtName);
                try (FileOutputStream fos = new FileOutputStream(outTxt)) {
                    fos.write(allText.toString().getBytes(StandardCharsets.UTF_8));
                }
                scanRepo.saveFileToDownloads(outTxt, "text/plain");

                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    new AlertDialog.Builder(this)
                            .setTitle("Extracted to TXT")
                            .setMessage("Saved " + outTxt.getName() + " to Downloads/FileScannerReader.")
                            .setPositiveButton("Open TXT Editor", (d, w) -> {
                                Intent i = new Intent(this, TextWordEditorActivity.class);
                                i.putExtra("file_name", outTxt.getName());
                                i.putExtra("file_path", outTxt.getAbsolutePath());
                                i.putExtra("file_mime", "text/plain");
                                startActivity(i);
                            })
                            .setNegativeButton("Share", (d, w) ->
                                    startActivity(scanRepo.buildShareIntent(Collections.singletonList(outTxt), "text/plain")))
                            .setNeutralButton("Close", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressPdf.setVisibility(View.GONE);
                    Toast.makeText(this, "PDF to TXT failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showPostExportDialog(String title, File outFile, String mime) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("Saved " + outFile.getName() + " to Downloads/FileScannerReader.")
                .setPositiveButton("Share", (d, w) ->
                        startActivity(scanRepo.buildShareIntent(Collections.singletonList(outFile), mime)))
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
        try {
            if (pdfRenderer != null) pdfRenderer.close();
            if (pfd != null) pfd.close();
        } catch (Exception ignored) {
        }
        if (tempPdfCopy != null) {
            //noinspection ResultOfMethodCallIgnored
            tempPdfCopy.delete();
        }
        if (currentBitmap != null && !currentBitmap.isRecycled()) {
            currentBitmap.recycle();
        }
    }
}
