package com.cg.filescanner.engine;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfDocument;

import com.cg.filescanner.model.ImageOutputFormat;
import com.cg.filescanner.util.ScanStorageRepository;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;

/**
 * Converts scanned pages into PDF, Image (JPG), or Word (.docx) with configurable
 * compression (JPEG quality + downscale factor).
 */
public final class DocumentExporter {

    public static class ExportResult {
        public final List<File> files;
        public final long sourceBytes;
        public final long exportedBytes;

        public ExportResult(List<File> files, long sourceBytes, long exportedBytes) {
            this.files = files;
            this.sourceBytes = sourceBytes;
            this.exportedBytes = exportedBytes;
        }
    }

    private DocumentExporter() {
    }

    public static ExportResult exportPdf(
            List<File> pageFiles,
            File outputFile,
            int jpegQuality,
            float scaleFactor,
            boolean includePageNumbers) throws IOException {

        long srcBytes = sumFileSizes(pageFiles);
        PdfDocument pdfDocument = new PdfDocument();
        Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint footerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        footerPaint.setColor(Color.DKGRAY);
        footerPaint.setTextSize(16f);

        try {
            int maxDim = Math.max(550, Math.round(2000f * clampScale(scaleFactor)));
            for (int i = 0; i < pageFiles.size(); i++) {
                Bitmap raw = ScanStorageRepository.decodeSampledBitmap(pageFiles.get(i).getAbsolutePath(), maxDim);
                if (raw == null) {
                    continue;
                }
                Bitmap compressed = recompressBitmapForPdf(raw, scaleFactor, jpegQuality);
                if (compressed != raw) {
                    raw.recycle();
                }

                // Scale canvas page proportionally to A4 width at target scale (595..1480 px)
                int pageWidth = Math.max(595, Math.round(1190f * clampScale(scaleFactor)));
                int contentMargin = Math.round(pageWidth * 0.03f);
                int availW = pageWidth - contentMargin * 2;
                int availH = Math.round(availW * ((float) compressed.getHeight() / compressed.getWidth()));
                int footerSpace = includePageNumbers ? 36 : 0;
                int pageHeight = availH + contentMargin * 2 + footerSpace;

                PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, i + 1).create();
                PdfDocument.Page page = pdfDocument.startPage(pageInfo);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);

                Rect dst = new Rect(contentMargin, contentMargin, contentMargin + availW, contentMargin + availH);
                canvas.drawBitmap(compressed, null, dst, imagePaint);

                if (includePageNumbers) {
                    String footer = "Page " + (i + 1) + " of " + pageFiles.size();
                    float textW = footerPaint.measureText(footer);
                    canvas.drawText(footer, (pageWidth - textW) / 2f, pageHeight - 14f, footerPaint);
                }

                pdfDocument.finishPage(page);
                compressed.recycle();
            }

            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                pdfDocument.writeTo(fos);
            }
        } finally {
            pdfDocument.close();
        }

        return new ExportResult(List.of(outputFile), srcBytes, outputFile.length());
    }

    public static ExportResult exportImages(
            List<File> pageFiles,
            File outputDir,
            String baseName,
            int jpegQuality,
            float scaleFactor) throws IOException {
        return exportImages(pageFiles, outputDir, baseName, jpegQuality, scaleFactor, ImageOutputFormat.JPEG);
    }

    public static ExportResult exportImages(
            List<File> pageFiles,
            File outputDir,
            String baseName,
            int quality,
            float scaleFactor,
            ImageOutputFormat format) throws IOException {

        ImageOutputFormat outFmt = format != null ? format : ImageOutputFormat.JPEG;
        long srcBytes = sumFileSizes(pageFiles);
        List<File> exported = new ArrayList<>();
        long exportedBytes = 0;
        int maxDim = Math.max(550, Math.round(2200f * clampScale(scaleFactor)));

        for (int i = 0; i < pageFiles.size(); i++) {
            Bitmap bmp = ScanStorageRepository.decodeSampledBitmap(pageFiles.get(i).getAbsolutePath(), maxDim);
            if (bmp == null) {
                continue;
            }
            Bitmap scaled = scaleBitmap(bmp, scaleFactor);
            if (scaled != bmp) {
                bmp.recycle();
            }

            String suffix = pageFiles.size() == 1 ? "" : "_page_" + (i + 1);
            File out = new File(outputDir, baseName + suffix + "." + outFmt.getExtension());
            try (FileOutputStream fos = new FileOutputStream(out)) {
                scaled.compress(outFmt.getCompressFormat(), clampQuality(quality), fos);
            } finally {
                scaled.recycle();
            }
            exported.add(out);
            exportedBytes += out.length();
        }
        return new ExportResult(exported, srcBytes, exportedBytes);
    }

    public static ExportResult exportWord(
            List<File> pageFiles,
            File outputFile,
            String documentTitle,
            int jpegQuality,
            float scaleFactor,
            boolean includeOcrText) throws IOException {

        long srcBytes = sumFileSizes(pageFiles);
        List<DocxWriter.PageContent> docxPages = new ArrayList<>();
        int maxDim = Math.max(500, Math.round(1800f * clampScale(scaleFactor)));

        for (int i = 0; i < pageFiles.size(); i++) {
            File pageFile = pageFiles.get(i);
            Bitmap bmp = ScanStorageRepository.decodeSampledBitmap(pageFile.getAbsolutePath(), maxDim);
            if (bmp == null) {
                continue;
            }
            Bitmap scaled = scaleBitmap(bmp, scaleFactor);
            if (scaled != bmp) {
                bmp.recycle();
            }

            String ocrText = "";
            if (includeOcrText) {
                try {
                    ocrText = OcrEngine.extractTextBlocking(scaled);
                } catch (Exception ignored) {
                    ocrText = "";
                }
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, clampQuality(jpegQuality), baos);
            int w = scaled.getWidth();
            int h = scaled.getHeight();
            scaled.recycle();

            docxPages.add(new DocxWriter.PageContent(baos.toByteArray(), w, h, ocrText));
        }

        int zipLevel = jpegQuality < 85 ? Deflater.BEST_COMPRESSION : Deflater.DEFAULT_COMPRESSION;
        DocxWriter.writeDocx(outputFile, documentTitle, docxPages, zipLevel);
        return new ExportResult(List.of(outputFile), srcBytes, outputFile.length());
    }

    private static Bitmap recompressBitmapForPdf(Bitmap source, float scaleFactor, int jpegQuality) {
        Bitmap scaled = scaleBitmap(source, scaleFactor);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, clampQuality(jpegQuality), baos);
        byte[] bytes = baos.toByteArray();
        Bitmap decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (decoded != null) {
            if (scaled != source) {
                scaled.recycle();
            }
            return decoded;
        }
        return scaled;
    }

    public static Bitmap scaleBitmap(Bitmap source, float scaleFactor) {
        float clamped = clampScale(scaleFactor);
        if (clamped >= 0.98f) {
            return source;
        }
        int newW = Math.max(100, Math.round(source.getWidth() * clamped));
        int newH = Math.max(100, Math.round(source.getHeight() * clamped));
        return Bitmap.createScaledBitmap(source, newW, newH, true);
    }

    private static long sumFileSizes(List<File> files) {
        long sum = 0;
        for (File f : files) {
            if (f != null && f.exists()) {
                sum += f.length();
            }
        }
        return sum;
    }

    private static int clampQuality(int quality) {
        return Math.max(15, Math.min(95, quality));
    }

    private static float clampScale(float scale) {
        return Math.max(0.30f, Math.min(1.0f, scale));
    }
}
