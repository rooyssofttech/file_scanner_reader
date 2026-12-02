package com.cg.filescanner.util;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import androidx.core.content.FileProvider;
import androidx.exifinterface.media.ExifInterface;

import com.cg.filescanner.model.ScannedDocument;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Local file storage manager for scanned documents, page bitmaps, Downloads export,
 * and FileProvider sharing.
 */
public final class ScanStorageRepository {

    private static final String INDEX_FILE = "documents.json";
    private final Context appContext;

    public ScanStorageRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public File getScansRootDir() {
        File dir = new File(appContext.getFilesDir(), "scans");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public File getExportsDir() {
        File dir = new File(appContext.getFilesDir(), "exports");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public synchronized List<ScannedDocument> loadDocuments() {
        List<ScannedDocument> docs = new ArrayList<>();
        File index = new File(getScansRootDir(), INDEX_FILE);
        if (!index.exists()) {
            return docs;
        }
        try (FileInputStream fis = new FileInputStream(index)) {
            byte[] data = readAllBytes(fis);
            JSONArray array = new JSONArray(new String(data, StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                List<String> pages = new ArrayList<>();
                JSONArray pageArr = obj.optJSONArray("pages");
                if (pageArr != null) {
                    for (int j = 0; j < pageArr.length(); j++) {
                        String path = pageArr.optString(j);
                        if (!path.isEmpty() && new File(path).exists()) {
                            pages.add(path);
                        }
                    }
                }
                if (!pages.isEmpty()) {
                    docs.add(new ScannedDocument(
                            obj.getString("id"),
                            obj.getString("title"),
                            obj.optLong("createdAt", System.currentTimeMillis()),
                            obj.optLong("updatedAt", System.currentTimeMillis()),
                            pages
                    ));
                }
            }
        } catch (Exception ignored) {
        }
        docs.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
        return docs;
    }

    public synchronized ScannedDocument getDocumentById(String docId) {
        if (docId == null) {
            return null;
        }
        for (ScannedDocument doc : loadDocuments()) {
            if (docId.equals(doc.getId())) {
                return doc;
            }
        }
        return null;
    }

    public synchronized ScannedDocument createDocumentWithPages(String title, List<Bitmap> bitmaps) throws IOException {
        String id = UUID.randomUUID().toString();
        File docDir = new File(getScansRootDir(), id);
        if (!docDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            docDir.mkdirs();
        }

        List<String> pagePaths = new ArrayList<>();
        for (int i = 0; i < bitmaps.size(); i++) {
            File pageFile = new File(docDir, "page_" + System.currentTimeMillis() + "_" + i + ".jpg");
            saveBitmapJpeg(bitmaps.get(i), pageFile, 92);
            pagePaths.add(pageFile.getAbsolutePath());
        }

        long now = System.currentTimeMillis();
        String finalTitle = (title == null || title.trim().isEmpty())
                ? "Scan_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date(now))
                : title.trim();

        ScannedDocument doc = new ScannedDocument(id, finalTitle, now, now, pagePaths);
        List<ScannedDocument> all = loadDocuments();
        all.add(0, doc);
        saveDocumentsIndex(all);
        return doc;
    }

    public synchronized File savePageForDocument(String docId, Bitmap bitmap, int replaceIndex) throws IOException {
        File docDir = new File(getScansRootDir(), docId);
        if (!docDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            docDir.mkdirs();
        }
        File newPage = new File(docDir, "page_" + System.currentTimeMillis() + ".jpg");
        saveBitmapJpeg(bitmap, newPage, 92);

        List<ScannedDocument> all = loadDocuments();
        for (ScannedDocument doc : all) {
            if (docId.equals(doc.getId())) {
                List<String> pages = doc.getPagePaths();
                if (replaceIndex >= 0 && replaceIndex < pages.size()) {
                    File old = new File(pages.get(replaceIndex));
                    pages.set(replaceIndex, newPage.getAbsolutePath());
                    //noinspection ResultOfMethodCallIgnored
                    old.delete();
                } else {
                    pages.add(newPage.getAbsolutePath());
                }
                doc.setUpdatedAt(System.currentTimeMillis());
                break;
            }
        }
        saveDocumentsIndex(all);
        return newPage;
    }

    public synchronized void updateDocument(ScannedDocument updated) {
        List<ScannedDocument> all = loadDocuments();
        for (int i = 0; i < all.size(); i++) {
            if (updated.getId().equals(all.get(i).getId())) {
                updated.setUpdatedAt(System.currentTimeMillis());
                all.set(i, updated);
                break;
            }
        }
        saveDocumentsIndex(all);
    }

    public synchronized void deleteDocument(String docId) {
        List<ScannedDocument> all = loadDocuments();
        List<ScannedDocument> remaining = new ArrayList<>();
        for (ScannedDocument doc : all) {
            if (docId.equals(doc.getId())) {
                deleteRecursive(new File(getScansRootDir(), docId));
            } else {
                remaining.add(doc);
            }
        }
        saveDocumentsIndex(remaining);
    }

    private void saveDocumentsIndex(List<ScannedDocument> docs) {
        JSONArray array = new JSONArray();
        try {
            for (ScannedDocument doc : docs) {
                JSONObject obj = new JSONObject();
                obj.put("id", doc.getId());
                obj.put("title", doc.getTitle());
                obj.put("createdAt", doc.getCreatedAt());
                obj.put("updatedAt", doc.getUpdatedAt());
                JSONArray pages = new JSONArray();
                for (String p : doc.getPagePaths()) {
                    pages.put(p);
                }
                obj.put("pages", pages);
                array.put(obj);
            }
            File index = new File(getScansRootDir(), INDEX_FILE);
            try (FileOutputStream fos = new FileOutputStream(index)) {
                fos.write(array.toString(2).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    public static void saveBitmapJpeg(Bitmap bitmap, File target, int quality) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(target)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos);
        }
    }

    public static Bitmap decodeSampledBitmap(String filePath, int maxDim) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(filePath, bounds);

        int sample = 1;
        while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
            sample *= 2;
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded = BitmapFactory.decodeFile(filePath, opts);
        if (decoded == null) {
            return null;
        }
        return applyExifOrientation(filePath, decoded);
    }

    public File copyUriToCacheImage(Uri uri, String prefix) throws IOException {
        File out = File.createTempFile(prefix, ".jpg", appContext.getCacheDir());
        try (InputStream in = appContext.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Unable to open image");
            }
            byte[] bytes = readAllBytes(in);
            Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (decoded == null) {
                throw new IOException("Unsupported image format");
            }
            saveBitmapJpeg(decoded, out, 94);
            decoded.recycle();
        }
        return out;
    }

    public Uri saveFileToDownloads(File sourceFile, String mimeType) throws IOException {
        String name = sourceFile.getName();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FileScannerReader");

            Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri destUri = appContext.getContentResolver().insert(collection, values);
            if (destUri == null) {
                throw new IOException("Failed to create Downloads entry");
            }
            try (InputStream in = new FileInputStream(sourceFile);
                 OutputStream out = appContext.getContentResolver().openOutputStream(destUri)) {
                if (out == null) {
                    throw new IOException("Failed to open Downloads output stream");
                }
                copyStream(in, out);
            }
            return destUri;
        } else {
            File downloads = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "FileScannerReader");
            if (!downloads.exists()) {
                //noinspection ResultOfMethodCallIgnored
                downloads.mkdirs();
            }
            File dest = new File(downloads, name);
            try (InputStream in = new FileInputStream(sourceFile);
                 OutputStream out = new FileOutputStream(dest)) {
                copyStream(in, out);
            }
            return FileProvider.getUriForFile(appContext, appContext.getPackageName() + ".fileprovider", dest);
        }
    }

    public Intent buildShareIntent(List<File> files, String mimeType) {
        if (files.size() == 1) {
            Uri uri = FileProvider.getUriForFile(
                    appContext, appContext.getPackageName() + ".fileprovider", files.get(0));
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(mimeType);
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return Intent.createChooser(intent, "Share Document");
        } else {
            ArrayList<Uri> uris = new ArrayList<>();
            for (File f : files) {
                uris.add(FileProvider.getUriForFile(
                        appContext, appContext.getPackageName() + ".fileprovider", f));
            }
            Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            intent.setType(mimeType);
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return Intent.createChooser(intent, "Share Documents");
        }
    }

    public String getDisplayName(Uri uri) {
        String result = "file";
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = appContext.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) {
                        result = cursor.getString(idx);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if ("file".equals(result) && uri.getLastPathSegment() != null) {
            result = uri.getLastPathSegment();
        }
        return result;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.US, "%.1f KB", kb);
        }
        return String.format(Locale.US, "%.2f MB", kb / 1024.0);
    }

    private static Bitmap applyExifOrientation(String filePath, Bitmap bitmap) {
        try {
            ExifInterface exif = new ExifInterface(filePath);
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees = 0;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) degrees = 90;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) degrees = 180;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) degrees = 270;
            if (degrees == 0) {
                return bitmap;
            }
            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            Bitmap rotated = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) {
                bitmap.recycle();
            }
            return rotated;
        } catch (Exception ignored) {
            return bitmap;
        }
    }

    private static void deleteRecursive(File fileOrDir) {
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        fileOrDir.delete();
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
    }
}
