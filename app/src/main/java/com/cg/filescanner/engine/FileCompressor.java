package com.cg.filescanner.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Compresses existing PDF, Image (JPG/PNG/WEBP), and Word (.docx) files picked
 * from device storage.
 */
public final class FileCompressor {

    public static class CompressResult {
        public final File outputFile;
        public final long originalBytes;
        public final long compressedBytes;

        public CompressResult(File outputFile, long originalBytes, long compressedBytes) {
            this.outputFile = outputFile;
            this.originalBytes = originalBytes;
            this.compressedBytes = compressedBytes;
        }
    }

    private FileCompressor() {
    }

    public static CompressResult compressUri(
            Context context,
            Uri inputUri,
            String displayName,
            File outputDir,
            int jpegQuality,
            float scaleFactor) throws IOException {
        return compressUri(context, inputUri, displayName, outputDir, jpegQuality, scaleFactor, 150);
    }

    public static CompressResult compressUri(
            Context context,
            Uri inputUri,
            String displayName,
            File outputDir,
            int jpegQuality,
            float scaleFactor,
            int targetDpi) throws IOException {

        File tempInput = copyUriToTempFile(context, inputUri, displayName);
        long originalBytes = tempInput.length();

        String lower = displayName.toLowerCase(Locale.ROOT);
        String baseName = stripExtension(displayName) + "_compressed";

        try {
            if (lower.endsWith(".pdf")) {
                File outPdf = new File(outputDir, baseName + ".pdf");
                compressPdf(tempInput, outPdf, jpegQuality, scaleFactor);
                return new CompressResult(outPdf, originalBytes, outPdf.length());
            } else if (lower.endsWith(".docx")) {
                File outDocx = new File(outputDir, baseName + ".docx");
                compressDocx(tempInput, outDocx, jpegQuality, scaleFactor);
                return new CompressResult(outDocx, originalBytes, outDocx.length());
            } else {
                File outImg = new File(outputDir, baseName + ".jpg");
                compressImage(tempInput, outImg, jpegQuality, scaleFactor, targetDpi);
                return new CompressResult(outImg, originalBytes, outImg.length());
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tempInput.delete();
        }
    }

    public static void compressImage(File inputFile, File outputFile, int jpegQuality, float scaleFactor)
            throws IOException {
        compressImage(inputFile, outputFile, jpegQuality, scaleFactor, 150);
    }

    public static void compressImage(File inputFile, File outputFile, int jpegQuality, float scaleFactor, int targetDpi)
            throws IOException {
        int maxDim = Math.max(480, Math.round(2400f * Math.max(0.30f, Math.min(1.0f, scaleFactor))));
        Bitmap bmp = com.cg.filescanner.util.ScanStorageRepository.decodeSampledBitmap(
                inputFile.getAbsolutePath(), maxDim);
        if (bmp == null) {
            throw new IOException("Unable to decode image file");
        }
        try {
            Bitmap scaled = DocumentExporter.scaleBitmap(bmp, scaleFactor);
            if (scaled != bmp) {
                bmp.recycle();
            }
            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                scaled.compress(Bitmap.CompressFormat.JPEG, Math.max(15, Math.min(95, jpegQuality)), fos);
            } finally {
                scaled.recycle();
            }
            applyJpegDpi(outputFile, targetDpi);
        } catch (Exception e) {
            throw new IOException("Image compression failed: " + e.getMessage(), e);
        }
    }

    /**
     * Patches the JFIF APP0 density fields in a JPEG file so viewers and portals
     * read the exact requested DPI (e.g., 72, 150, 300 DPI).
     */
    public static void applyJpegDpi(File jpegFile, int targetDpi) throws IOException {
        if (jpegFile == null || !jpegFile.exists() || targetDpi <= 0) return;
        byte[] data;
        try (FileInputStream fis = new FileInputStream(jpegFile)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream((int) jpegFile.length());
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            data = baos.toByteArray();
        }
        if (data.length < 20 || data[0] != (byte) 0xFF || data[1] != (byte) 0xD8) {
            return;
        }
        // Standard JFIF APP0 header starts at byte 2: FF E0 lenH lenL 'J' 'F' 'I' 'F' 00
        if (data[2] == (byte) 0xFF && data[3] == (byte) 0xE0
                && data[6] == 'J' && data[7] == 'F' && data[8] == 'I' && data[9] == 'F') {
            data[13] = 1; // units = dots per inch
            data[14] = (byte) ((targetDpi >> 8) & 0xFF);
            data[15] = (byte) (targetDpi & 0xFF);
            data[16] = (byte) ((targetDpi >> 8) & 0xFF);
            data[17] = (byte) (targetDpi & 0xFF);
            try (FileOutputStream fos = new FileOutputStream(jpegFile)) {
                fos.write(data);
            }
        }
    }

    public static void compressPdf(File inputPdf, File outputPdf, int jpegQuality, float scaleFactor)
            throws IOException {
        ParcelFileDescriptor pfd = ParcelFileDescriptor.open(inputPdf, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(pfd);
        PdfDocument outPdf = new PdfDocument();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        try {
            float clampedScale = Math.max(0.30f, Math.min(1.0f, scaleFactor));
            int clampedQuality = Math.max(15, Math.min(95, jpegQuality));

            for (int i = 0; i < renderer.getPageCount(); i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                int renderW = Math.max(300, Math.round(page.getWidth() * 1.5f * clampedScale));
                int renderH = Math.max(300, Math.round(page.getHeight() * 1.5f * clampedScale));

                Bitmap bitmap = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888);
                Canvas bg = new Canvas(bitmap);
                bg.drawColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                page.close();

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, clampedQuality, baos);
                bitmap.recycle();

                byte[] compressedBytes = baos.toByteArray();
                Bitmap reencoded = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.length);

                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(renderW, renderH, i + 1).create();
                PdfDocument.Page outPage = outPdf.startPage(info);
                if (reencoded != null) {
                    outPage.getCanvas().drawBitmap(reencoded, 0f, 0f, paint);
                    reencoded.recycle();
                }
                outPdf.finishPage(outPage);
            }

            try (FileOutputStream fos = new FileOutputStream(outputPdf)) {
                outPdf.writeTo(fos);
            }
        } finally {
            outPdf.close();
            renderer.close();
            pfd.close();
        }
    }

    public static void compressDocx(File inputDocx, File outputDocx, int jpegQuality, float scaleFactor)
            throws IOException {
        int clampedQuality = Math.max(15, Math.min(95, jpegQuality));
        float clampedScale = Math.max(0.30f, Math.min(1.0f, scaleFactor));

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(inputDocx));
             ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outputDocx))) {
            zos.setLevel(Deflater.BEST_COMPRESSION);

            byte[] buffer = new byte[8192];
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    zos.putNextEntry(new ZipEntry(entry.getName()));
                    zos.closeEntry();
                    continue;
                }

                ByteArrayOutputStream entryBytes = new ByteArrayOutputStream();
                int read;
                while ((read = zis.read(buffer)) != -1) {
                    entryBytes.write(buffer, 0, read);
                }
                byte[] raw = entryBytes.toByteArray();

                String nameLower = entry.getName().toLowerCase(Locale.ROOT);
                boolean isMediaImage = nameLower.startsWith("word/media/")
                        && (nameLower.endsWith(".jpg") || nameLower.endsWith(".jpeg") || nameLower.endsWith(".png"));

                if (isMediaImage) {
                    byte[] recompressed = recompressImageBytes(raw, nameLower.endsWith(".png"), clampedQuality, clampedScale);
                    zos.putNextEntry(new ZipEntry(entry.getName()));
                    zos.write(recompressed.length < raw.length ? recompressed : raw);
                    zos.closeEntry();
                } else {
                    zos.putNextEntry(new ZipEntry(entry.getName()));
                    zos.write(raw);
                    zos.closeEntry();
                }
            }
        }
    }

    private static byte[] recompressImageBytes(byte[] raw, boolean isPng, int quality, float scaleFactor) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inMutable = false;
        Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, opts);
        if (bmp == null) {
            return raw;
        }
        try {
            Bitmap scaled = DocumentExporter.scaleBitmap(bmp, scaleFactor);
            if (scaled != bmp) {
                bmp.recycle();
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            if (isPng) {
                // Keep PNG container extension valid while shrinking dimensions
                scaled.compress(Bitmap.CompressFormat.PNG, 100, baos);
            } else {
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            }
            scaled.recycle();
            return baos.toByteArray();
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static File copyUriToTempFile(Context context, Uri uri, String name) throws IOException {
        File temp = File.createTempFile("compress_src_", "_" + name.replaceAll("[^a-zA-Z0-9._-]", "_"), context.getCacheDir());
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(temp)) {
            if (in == null) {
                throw new IOException("Cannot read selected file");
            }
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
        }
        return temp;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
