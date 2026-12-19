# Smart File Scanner & Reader (`com.cg.filescannerreader`)

A fast, offline-first Android document scanner, universal file reader/editor, and on-device AI document assistant built with **Java**, **Material 3 Indigo** (unified with Gallery), **CameraX**, and **ML Kit On-Device OCR**.

## ✨ Key Functionality

### 1. Document Scanning & Enhancement
- **CameraX Document & ID Card Scanner** (`CameraScanActivity`): Document mode, ID Card mode, Batch multi-page scanning, flash toggle, and grid overlay.
- **Perspective Crop & Filters** (`CropEnhanceActivity`, `PerspectiveCropView`, `ScanEnhancer`): Auto-detect document corners, manual 4-point perspective correction, rotation, and enhancement filters (Original, Magic Color, Grayscale, B&W).
- **Multi-Page Review & Export** (`DocumentReviewActivity`, `DocumentExporter`): Reorder, add, or delete pages, then export as **PDF**, **Word (`.docx`)**, or **Image** directly to `Downloads/FileScanner` or share via `FileProvider`.

### 2. Universal File Reader, Editor & Marking
- **Device File Explorer** (`ReaderFragment`, `DeviceFilesRepository`): Browse and filter device documents across PDF, Word, Excel/CSV, PowerPoint, Text, and Images.
- **PDF Viewer & Annotator** (`PdfViewerAnnotatorActivity`, `PdfAnnotatorView`): Read multi-page PDFs, mark/draw/highlight annotations directly on pages, save annotated PDFs, and export to Word/TXT.
- **Word & Text Editor** (`TextWordEditorActivity`, `DocxReaderWriter`): View, edit, and save `.docx` and `.txt` files.
- **Excel & CSV Editor** (`ExcelEditorActivity`, `XlsxWorkbook`): View and edit `.xlsx` / `.csv` spreadsheets.
- **PowerPoint Viewer** (`PptViewerActivity`, `PptxReader`): Read `.pptx` slide decks.

### 3. File Compression & Image DPI Fixing
- **Multi-Format Compressor** (`CompressFileActivity`, `FileCompressor`): Compress **PDF**, **Word (`.docx`)**, and **Images (JPG/PNG/WEBP)** with Light / Balanced / Extreme presets or custom quality & scale sliders.
- **Image DPI Fixing** (`FileCompressor.applyJpegDpi`): Patch JFIF `APP0` density metadata to exact **72 DPI (Web)**, **150 DPI (Standard)**, or **300 DPI (Print)** for official portals and print workflows.

### 4. 100% On-Device AI (Zero Third-Party APIs)
- **On-Device OCR** (`OcrEngine`, `OcrTextActivity`): Extract text offline from scanned pages with Select All, Copy Selected, Copy All, Share, and Export to Word (`.docx`).
- **On-Device Document AI** (`LocalDocumentAiEngine`): Classifies documents locally (`Invoice / Tax Bill`, `Receipt / Payment`, `Identity / KYC`, `Legal / Contract`, `Academic / Study Notes`), extracts **Dates**, **Amounts**, **Emails**, and **Phone Numbers**, and generates an extractive **AI Summary**—with zero network calls or external data disclosure.

## 🎨 Theme & Compatibility
- **Unified Material 3 Indigo Theme**: Day/Night support (`#3B50DF` light / `#8C9EFF` dark) matching the Rooys Soft Tech app suite.
- **Android Compatibility**: `minSdk 24` (Android 7.0) to `targetSdk 34` (Android 14), signed with both **v1** and **v2** APK schemes.

## 🛠️ Build & Test
```bash
./gradlew assembleDebug testDebugUnitTest
```
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
