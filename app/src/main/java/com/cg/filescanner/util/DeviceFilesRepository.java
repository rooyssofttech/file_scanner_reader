package com.cg.filescanner.util;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.cg.filescanner.model.DeviceFileItem;
import com.cg.filescanner.model.DeviceFileType;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Discovers PDF, TXT, Word, Excel, and PPT files on the device and provides
 * unified read/write helpers for both File paths and SAF content Uris.
 */
public final class DeviceFilesRepository {

    private final Context appContext;

    public DeviceFilesRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED
                && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                || ContextCompat.checkSelfPermission(appContext, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED);
    }

    public Intent buildManageAllFilesIntent() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + appContext.getPackageName()));
            return intent;
        }
        return null;
    }

    public List<DeviceFileItem> loadAllDeviceFiles() {
        List<DeviceFileItem> results = new ArrayList<>();
        Set<String> seenPathsOrNames = new HashSet<>();

        // 1. Direct filesystem scan when external storage permission is granted
        File root = Environment.getExternalStorageDirectory();
        if (root != null && root.exists() && root.canRead()) {
            scanDirectory(root, results, seenPathsOrNames, 0);
        }

        // 2. MediaStore fallback/complement (covers Downloads & Documents even without full manager access)
        queryMediaStore(results, seenPathsOrNames);

        // 3. Also include files generated/saved inside app's own exports directory
        File exportsDir = new ScanStorageRepository(appContext).getExportsDir();
        if (exportsDir.exists()) {
            scanDirectory(exportsDir, results, seenPathsOrNames, 0);
        }

        results.sort((a, b) -> Long.compare(b.getLastModified(), a.getLastModified()));
        return results;
    }

    private void scanDirectory(File dir, List<DeviceFileItem> out, Set<String> seen, int depth) {
        if (depth > 8 || dir == null || !dir.isDirectory()) {
            return;
        }
        String dirName = dir.getName();
        if (dirName.startsWith(".") || "Android".equals(dirName)) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                scanDirectory(child, out, seen, depth + 1);
            } else if (child.isFile()) {
                DeviceFileType type = DeviceFileType.fromFileName(child.getName());
                if (type != null && child.length() > 0) {
                    String abs = child.getAbsolutePath();
                    if (seen.add(abs.toLowerCase(Locale.ROOT))) {
                        out.add(new DeviceFileItem(
                                child.getName(),
                                abs,
                                null,
                                child.length(),
                                child.lastModified(),
                                type,
                                guessMimeType(child.getName())
                        ));
                    }
                }
            }
        }
    }

    private void queryMediaStore(List<DeviceFileItem> out, Set<String> seen) {
        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Files.getContentUri("external");

        String[] projection = new String[]{
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE
        };

        try (Cursor cursor = appContext.getContentResolver().query(
                collection,
                projection,
                null,
                null,
                MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC")) {
            if (cursor == null) {
                return;
            }
            int idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID);
            int nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
            int dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA);
            int sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
            int dateCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
            int mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);

            while (cursor.moveToNext()) {
                String name = nameCol >= 0 ? cursor.getString(nameCol) : null;
                String dataPath = dataCol >= 0 ? cursor.getString(dataCol) : null;
                if (name == null && dataPath != null) {
                    name = new File(dataPath).getName();
                }
                DeviceFileType type = DeviceFileType.fromFileName(name);
                if (type == null) {
                    continue;
                }
                long size = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L;
                if (size <= 0 && (dataPath == null || !new File(dataPath).exists())) {
                    continue;
                }
                if (dataPath != null && seen.contains(dataPath.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                long id = idCol >= 0 ? cursor.getLong(idCol) : -1L;
                Uri itemUri = id >= 0 ? ContentUris.withAppendedId(collection, id) : null;
                String key = dataPath != null ? dataPath.toLowerCase(Locale.ROOT) : String.valueOf(itemUri);
                if (seen.add(key)) {
                    long modSec = dateCol >= 0 ? cursor.getLong(dateCol) : 0L;
                    String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : guessMimeType(name);
                    out.add(new DeviceFileItem(
                            name,
                            dataPath,
                            itemUri != null ? itemUri.toString() : null,
                            size,
                            modSec * 1000L,
                            type,
                            mime != null ? mime : guessMimeType(name)
                    ));
                }
            }
        } catch (Exception ignored) {
        }
    }

    public InputStream openInput(String filePath, String uriString) throws IOException {
        if (filePath != null && !filePath.isEmpty()) {
            File f = new File(filePath);
            if (f.exists() && f.canRead()) {
                return new FileInputStream(f);
            }
        }
        if (uriString != null && !uriString.isEmpty()) {
            InputStream in = appContext.getContentResolver().openInputStream(Uri.parse(uriString));
            if (in != null) {
                return in;
            }
        }
        throw new IOException("Cannot read selected file");
    }

    public boolean canOverwriteOriginal(String filePath, String uriString) {
        if (filePath != null && !filePath.isEmpty()) {
            File f = new File(filePath);
            if (f.exists() && f.canWrite()) {
                return true;
            }
        }
        return uriString != null && !uriString.isEmpty();
    }

    public OutputStream openOutputForOverwrite(String filePath, String uriString) throws IOException {
        if (filePath != null && !filePath.isEmpty()) {
            File f = new File(filePath);
            if (f.exists() && f.canWrite()) {
                return new FileOutputStream(f, false);
            }
        }
        if (uriString != null && !uriString.isEmpty()) {
            OutputStream out = appContext.getContentResolver().openOutputStream(Uri.parse(uriString), "wt");
            if (out != null) {
                return out;
            }
        }
        throw new IOException("Permission denied to overwrite original file. Try Save as Copy instead.");
    }

    /**
     * Writes a copy next to the original file if writable, or into Downloads/FileScannerReader.
     */
    public File createCopyTarget(String originalPath, String baseNameWithExt) {
        if (originalPath != null && !originalPath.isEmpty()) {
            File orig = new File(originalPath);
            File parent = orig.getParentFile();
            if (parent != null && parent.canWrite()) {
                return new File(parent, baseNameWithExt);
            }
        }
        return new File(new ScanStorageRepository(appContext).getExportsDir(), baseNameWithExt);
    }

    public Intent buildOpenExternalIntent(String filePath, String uriString, String mimeType) {
        Uri uri;
        if (filePath != null && !filePath.isEmpty() && new File(filePath).exists()) {
            uri = FileProvider.getUriForFile(
                    appContext, appContext.getPackageName() + ".fileprovider", new File(filePath));
        } else if (uriString != null) {
            uri = Uri.parse(uriString);
        } else {
            return null;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mimeType != null ? mimeType : "*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return Intent.createChooser(intent, "Open With");
    }

    public static String guessMimeType(String fileName) {
        if (fileName == null) return "*/*";
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".md")) return "text/plain";
        if (lower.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (lower.endsWith(".doc")) return "application/msword";
        if (lower.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (lower.endsWith(".xls")) return "application/vnd.ms-excel";
        if (lower.endsWith(".csv")) return "text/csv";
        if (lower.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if (lower.endsWith(".ppt")) return "application/vnd.ms-powerpoint";
        return ContentResolver.SCHEME_FILE;
    }

    public static String insertCopySuffix(String fileName, String suffix) {
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            return fileName.substring(0, dot) + suffix + fileName.substring(dot);
        }
        return fileName + suffix;
    }

    public static String replaceExtension(String fileName, String newExtWithoutDot) {
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base + "." + newExtWithoutDot;
    }
}
