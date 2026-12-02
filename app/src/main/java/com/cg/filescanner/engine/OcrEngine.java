package com.cg.filescanner.engine;

import android.graphics.Bitmap;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.util.List;

/**
 * On-device OCR engine backed by ML Kit Text Recognition for extracting editable,
 * selectable copy-paste content from scanned images and multi-page documents.
 */
public final class OcrEngine {

    private OcrEngine() {
    }

    public static String extractTextBlocking(Bitmap bitmap) throws Exception {
        if (bitmap == null) {
            return "";
        }
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            InputImage image = InputImage.fromBitmap(bitmap, 0);
            Text result = Tasks.await(recognizer.process(image));
            return result != null && result.getText() != null ? result.getText().trim() : "";
        } finally {
            recognizer.close();
        }
    }

    public static String extractTextFromPagesBlocking(List<File> pageFiles, int maxDecodeDim) throws Exception {
        StringBuilder sb = new StringBuilder();
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            for (int i = 0; i < pageFiles.size(); i++) {
                File pageFile = pageFiles.get(i);
                Bitmap bmp = com.cg.filescanner.util.ScanStorageRepository.decodeSampledBitmap(
                        pageFile.getAbsolutePath(), maxDecodeDim);
                if (bmp == null) {
                    continue;
                }
                try {
                    InputImage image = InputImage.fromBitmap(bmp, 0);
                    Text result = Tasks.await(recognizer.process(image));
                    String pageText = result != null && result.getText() != null ? result.getText().trim() : "";
                    if (!pageText.isEmpty()) {
                        if (pageFiles.size() > 1) {
                            if (sb.length() > 0) {
                                sb.append("\n\n");
                            }
                            sb.append("--- Page ").append(i + 1).append(" ---\n");
                        }
                        sb.append(pageText);
                    }
                } finally {
                    bmp.recycle();
                }
            }
        } finally {
            recognizer.close();
        }
        return sb.toString();
    }
}
