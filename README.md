# Quick-Docs

Privacy-first, offline-first Android document and saved-link management application built with Kotlin, Jetpack Compose, Room + SQLite FTS5, ML Kit Text Recognition v2, PDFBox, CameraX, and `all-MiniLM-L6-v2` (ONNX Runtime).

## Key Features
- **In-Place Document Indexing (SAF):** Discovers PDF, JPG/PNG, DOCX, XLSX, and TXT files in user-selected folders or picked files without duplicating originals.
- **On-Device Extraction & OCR:** Extracts selectable text from digital PDFs and Office/TXT files, runs ML Kit OCR on images and scanned PDF pages, and caps stored extracted text at `1,000` representative characters per document.
- **Saved Links:** Saves website and YouTube links with deterministic metadata extraction (Open Graph / HTML / YouTube oEmbed), SSRF-hardened validation, duplicate detection, and Android Sharesheet capture.
- **Offline Hybrid Search:** Combines `all-MiniLM-L6-v2` semantic embeddings with SQLite FTS5 keyword search across both documents and saved links (`All`, `Documents`, `Links` filters).
- **Document Scanner:** Multi-page CameraX scanner with flash toggle, crop, 90° rotation, and tilt adjustment.

## Build
```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew assembleRelease
```
