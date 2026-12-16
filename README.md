# MadTools Android

100% offline Android PDF & document toolkit built with Kotlin, Jetpack Compose, and Material Design 3 — bringing all 38 tools from `tools.madko.id` directly on-device with zero internet permissions.

## Highlights

- **100% Offline & Private:** Explicitly strips `INTERNET` and `ACCESS_NETWORK_STATE` permissions in `AndroidManifest.xml`. All processing runs locally on your device.
- **Clean Native v3 UI:** Material 3 Light/Dark/System themes, Indonesian & English localization (`res/values` + `res/values-en`), and a floating pill dock (`FloatingDock`) with a spring-animated sliding indicator.
- **7 Reusable Workspace Templates:** Standardized `Empty`, `Ready`, `Processing`, `Success`, and `Error` states with SAF file picking (`OpenDocument` / `OpenMultipleDocuments`), camera scan, `Documents/MadTools/` storage, `FileProvider` Open/Share, and RAM Guard warnings for files > 50 MB.
- **Lazy PDF Preview:** `PdfRenderer` + mutex-guarded `LruCache` (~15% heap cap) to keep thumbnail scrolling smooth without OOM.

## 38 Offline Tools (6 Categories)

1. **Page Organization (8):** Merge PDF, Split PDF (1 PDF or ZIP), Delete Pages, Extract Pages, Reorder Pages, Rotate PDF, Page Numbers, Page Layout (N-up 2x1, A4, Crop Margins, Split Half)
2. **Edit & Forms (7):** Sign PDF (Canvas signature pad), Watermark, Redact PDF, Fill Form (AcroForm), Create Form, Edit Text (Find & Replace), Metadata
3. **Convert (7):** PDF ↔ Word (`.docx`), PDF ↔ Excel (`.xlsx`), PDF ↔ PowerPoint (`.pptx`), Web / HTML → PDF
4. **Images (4):** Images → PDF, PDF → Images (PNG / JPEG / WebP ZIP), Extract Images, Replace Image
5. **Security & Compression (5):** Compress PDF (Light / Balanced / Print HD), Protect PDF (AES-256), Unlock PDF, Repair PDF, Compare PDF
6. **Markdown (7):** PDF → Markdown, Word → Markdown, Excel → Markdown, PPT → Markdown, Image → Markdown (ML Kit On-Device OCR), HTML → Markdown, EPUB → Markdown

## Tech Stack

- **UI:** Kotlin, Jetpack Compose (BOM `2025.05.00`), Material 3, Navigation Compose
- **PDF & Document Engines:** `pdfbox-android` (`2.0.27.0`), `android.graphics.pdf.PdfRenderer`, pure-Kotlin OOXML (`ZipInputStream`/`ZipOutputStream` + `Jsoup`), Google ML Kit On-Device Text Recognition (`16.0.1`), `WebView` → `PdfDocument`
- **Storage & Background:** Scoped Storage (`MediaStore` / SAF), `FileProvider`, DataStore Preferences, WorkManager (`CoroutineWorker`)

## Build & Test

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```
