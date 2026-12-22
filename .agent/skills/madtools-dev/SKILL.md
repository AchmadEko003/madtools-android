---
name: madtools-dev
description: >-
  Component architecture, Clean Native v3 styling, PDF preview/card patterns,
  navigation conventions, and offline build/deploy workflow for MadTools Android.
  Use when creating or modifying UI screens, workspace templates, components,
  or deploying MadTools to a device.
---

# MadTools Android — Component, Style & Workflow Guide

## 1. Clean Native v3 Design System
- **Light tokens** (`ui/theme/Color.kt`): Background `#F4F5F7`, Surface/Card `#FFFFFF`, Muted `#EDF0F2`, Primary `#1D9BF0`, Accent Container `#E3F3FE`.
- **Dark tokens**: Background `#0E1217`, Surface/Card `#161C24`, Muted `#1F2732`, Primary `#4EB3F7`, Accent Container `#12334D`.
- **Icons & Text**: Use Material `ImageVector` icons (`Icons.Outlined.*` / `Icons.Filled.*` / `Icons.AutoMirrored.*`). Never use emoji in UI strings or icons.
- **Localization**: Keep all user-facing strings in `res/values/strings.xml` (ID) and `res/values-en/strings.xml` (EN).

## 2. Navigation & Floating Dock (`MadToolsNavGraph.kt`, `FloatingDock.kt`)
- **Bottom Dock**: Use `FloatingDock` — a flat (`tonalElevation = 0.dp`, `shadowElevation = 0.dp`), centered `CircleShape` `Surface` with `outlineVariant` border, icon-only `48.dp × 44.dp` tabs, a solid `primary` sliding pill indicator (`onGloballyPositioned` + `Animatable` with `Spring.DampingRatioLowBouncy`), and a `44.dp` circular `+` quick-pick button.
- **Bottom Clearance**: Every scrollable tab (`HomeScreen`, `ToolsScreen`, `FilesScreen`) must include `bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp` in `contentPadding` so content scrolls cleanly above `FloatingDock`.
- **Main Tab Pager & Transitions**: The 3 main tabs (`Home`, `Tools`, `Files`) live inside a `HorizontalPager(beyondViewportPageCount = 1)` on `Screen.Main` so all 3 tabs stay warm in memory with zero-lag swiping and `animateScrollToPage` from `FloatingDock`; `ToolsScreen` uses a virtualized 3-column `LazyVerticalGrid` with `GridItemSpan(maxLineSpan)` category headers and `remember`-cached filtering. `NavHost` uses direction-aware horizontal slide transitions (`slideInHorizontally` / `slideOutHorizontally`, `280ms`, `FastOutSlowInEasing`) between `Screen.Main` and `Screen.Workspace`.

## 3. Workspace Scaffold & Templates (`WorkspaceScaffold.kt`, `WorkspaceFormSheet.kt`, `WorkspaceViewModel.kt`)
- **Nested TopAppBar**: Set `windowInsets = WindowInsets(0, 0, 0, 0)` on `WorkspaceScreen`'s `TopAppBar` (the outer `Scaffold` already applies status bar padding) and `maxLines = 1, overflow = TextOverflow.Ellipsis` on title/subtitle.
- **Header Actions**: In `WorkspaceState.Ready`, expose **Undo** (`canUndo`), **Reset** (`resetOptions()`), and **Close** (`clearFiles()`).
- **Floating Action Bar & Form Drawer**: Render **Proses Sekarang** as a floating `CircleShape` `Button` (`defaultElevation = 6.dp`) at `Alignment.BottomCenter` (`navigationBarsPadding()`, `16.dp` bottom margin). For tools with inputs (`toolHasFormSheet(toolId)`), pair it with a floating `FilledTonalButton` (`CircleShape`, `Icons.Outlined.Tune` + `"Form"` / `"TTD"`) that opens `WorkspaceFormSheet` (`ModalBottomSheet` with `skipPartiallyExpanded = true` and `imePadding()`). Main templates render pure previews without duplicate form-trigger buttons below the content and reserve `navBottom + 88.dp` bottom padding so content clears the floating buttons.
- **Interactive Overlay Box (`InteractiveCanvasTemplate.kt`)**: `SIGN_PDF` overlay uses a `60%` translucent `primaryContainer` background (`alpha = 0.60f`), supports both an inline drawing pad (`Canvas` inside `WorkspaceFormSheet` with adjustable `0%–100%` EMA stroke stabilization + quadratic Bezier smoothing, color swatches, and 4 line-weight presets, cropped tightly to stroke bounds) and picking a signature image (`OpenDocument("image/*")`), supports page-scope selection (`SignPageScope`: current page, multi-selected pages — hiding the overlay on unselected pages in preview — or all pages) when `pageCount > 1`, locks the overlay box to the signature's exact aspect ratio, and includes a top-center circular rotate handle (`signatureRotation` with `±6°` magnetic snap at `0°`/`90°`/`180°`/`270°`/`360°`). `WATERMARK_PDF` supports both text and image watermarks centered on every page, with a live `110.dp` preview box + text color swatches (`watermarkColorArgb`, default `#787878`), size (`Ukuran`), `0°–360°` rotation, and opacity sliders in `WorkspaceFormSheet`. All draggable overlay boxes (`SIGN_PDF`, `REDACT_PDF`, `CREATE_FORM`) include 4 rounded-square corner resize handles (`13.dp` white `RoundedCornerShape(3.dp)`). `CREATE_FORM` seeds a single-line input box (`height = 0.055f`), renders a crisp white field preview scaled to the box height (with `maxLines`/`ellipsis` and padding), registers `/Helv` in `acroForm.defaultResources` + `needAppearances = true`, and supports auto/manual font size (`0–36 pt`), default value, multiline, and required flags. `REDACT_PDF` shows a translucent `error`-tinted selection box and permanently strips only the overlapping glyphs (per-byte split for simple fonts), annotations, and image pixels (white-filled on partially overlapping `PDImageXObject`, full removal only when contained) with no black cover fill. `LayoutSettingsTemplate` (`PAGE_NUMBERS`, `PAGE_LAYOUT`) renders the same full-page pinch-to-zoom `PdfPageThumbnail` preview with live overlays (footer number alignment, 2-up side-by-side, `6%` crop dashed frame, 50% split-half line, A4 frame).
- **Standard States**: Every tool workspace supports `Empty`, `Ready` (with RAM Guard banner if `>= 50 MB`), `Processing`, `Success` (Open / Share / Copy Markdown), and `Error`. `EDIT_TEXT` (`FormTextTemplate`) auto-scans the active page offline via ML Kit (`OcrTextLineScanner`, `cropWhitespace = false`), auto-samples per-line background/foreground RGB and detects PDF font family (`detectFontsForLines` → `Source` when applicable & encodable, else `Sans`/`Serif`/`Mono` + bold/italic with fallback guard), overlays tappable text-line boxes (primary tint unselected/selected, amber edited), and replaces edited lines in place (`applyTextEdits`, reusing the original `PDFont` when `PdfFontFamily.SOURCE` encodes cleanly) with live preview + collapsible **Gaya Lanjutan** expander (font family, size scale `50%–200%`, weight/italic, text color, and background color/transparent) in `WorkspaceFormSheet`. and `EDIT_METADATA` preloads all 6 Info fields (`readMetadata`), allows clearing individual fields, and strips dates, custom keys, and XMP streams on anonymize/update. `REPLACE_IMAGE` (`CompareImagesTemplate` + `PdfPageBar`) lists embedded `PDImageXObject` thumbnails in a 2-column grid (`128.dp` height) on the active page (`listPageImages`) with per-page, per-image replacements (`imageReplacements: Map<ImageReplacementKey, String>`), swapping the card thumbnail immediately with a `"Diganti"` indicator badge and revert button; tapping a thumbnail opens a `ModalBottomSheet` before/after comparison drawer with on-demand image decode and pick/reset actions.

## 4. PDF Preview Cards & Drag-and-Drop (`PdfPreviewRepository.kt`, `PdfPageThumbnail.kt`, `PageGridTemplate.kt`)
- **Auto-Crop Margins**: `PdfPreviewRepository.renderPage(..., cropWhitespace = true)` trims outer white PDF margins for card/grid thumbnails. Pass `cropWhitespace = false` in `InteractiveCanvasTemplate` so overlay coordinates stay 1:1 with the real PDF page.
- **Dynamic Rotated Height**: `PdfPageThumbnail` rotates the `Bitmap` via `android.graphics.Matrix` and computes `aspectRatio` from the rotated bitmap so `90°`/`270°` pages resize the card height dynamically.
- **Edge-to-Edge Cards & Page Switcher (`PdfPageBar.kt`)**: Keep `0.dp` wrapper padding around `PdfPageThumbnail` inside cards; float `Hal. X` / filename pills, rotation angle pills (`90°`/`180°`/`270°`), and `24.dp` pastel-red (`MaterialTheme.colorScheme.errorContainer` + `error` `14.dp` `Icons.Outlined.Delete`) `Box` + `.clickable` badges on top of the preview. Multi-page full-screen preview templates (`InteractiveCanvasTemplate`, `LayoutSettingsTemplate`, `FormTextTemplate`, `CompareImagesTemplate`) render `PdfPageBar` (`36.dp` `CircleShape` pill) floating in `WorkspaceScaffold` directly above the `Form` / `Proses Sekarang` action bar, and size their PDF preview cards with `BoxWithConstraints` + `aspectRatio` so the page never overflows the screen height.
- **Merge PDF & Reorder**: `MERGE_PDF` shows 1 card per PDF (Page 1 thumbnail). Both `MERGE_PDF` and `REORDER_PAGES` use `gridDragReorder` long-press drag-and-drop with stable item keys and `Modifier.animateItem()`.

## 5. Offline & Storage Invariants
- **100% Offline**: `AndroidManifest.xml` must strip `INTERNET` and `ACCESS_NETWORK_STATE` (`tools:node="remove"`).
- **Scoped Storage + SAF**: Pick files with `OpenDocument` / `OpenMultipleDocuments`; save outputs to `Documents/MadTools/` via `MediaStore.Files` (API 29+) and `FileProvider` for Open/Share.

## 6. Build, Test & Deploy
- Build & unit tests: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
- Verify offline manifest: confirm `INTERNET` is absent in `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`.
- Deploy to connected device:
  ```bash
  adb -s <serial> shell am force-stop id.madko.madtools && \
  android install --apks=app/build/outputs/apk/debug/app-debug.apk --device=<serial> && \
  adb -s <serial> shell am start -n id.madko.madtools/.MainActivity
  ```
