# Architecture Specification

## 1. Product Scope and Design Principles

FileWise is a lightweight, 100% offline file viewer and editor for Android. It handles common developer, data, and text files without requiring internet permissions, user accounts, or heavy desktop suites.

### Design Principles

1. **Physical Zero Network**: No network permissions in `AndroidManifest.xml`. File contents never leave the device.
2. **Instant Open**: Minimal initialization overhead. `Application.onCreate` performs zero I/O; viewers launch directly from system intents.
3. **Bounded Memory**: File processing scales with device heap limits. Parsing large files uses streaming sparse indexes and window caching to prevent out-of-memory crashes.
4. **Resilient Failure Handling**: Unreadable or corrupted files degrade gracefully (e.g., falling back to plain text or Hex inspection) with actionable options rather than crashing.

### Feature Matrix

| Feature | Scope | Implementation |
|---|---|---|
| **Intent Routing** | Intercept `ACTION_VIEW` and `ACTION_SEND`; multi-level format resolution | Completed |
| **Security Scanning** | Pre-parse binary signature check (ELF, DEX, APK, PE) and shell threat detection | Completed |
| **JSON Viewing** | Non-recursive SoA engine, tree view, syntax highlighting, format/minify, syntax error locator | Completed |
| **Text & Log Streaming** | Sparse line indexing (512-line step), multi-encoding detection/switching, full-text search | Completed |
| **Code & Script Viewing** | Common languages (`.kt`, `.java`, `.py`, `.go`, `.rs`, `.c`, `.js`, `.ts`, `.sh`, `.xml`, etc.) | Completed |
| **Markdown Preview** | Instant rendered preview alongside raw text editor | Completed |
| **CSV / TSV Table** | Dedicated Table View with sticky headers and horizontal scrolling | Completed |
| **Image Viewing** | Two-phase bounds check, downsampling, pinch-zoom, and pan | Completed |
| **Hex Inspection** | 4KB paged hexadecimal inspector for unknown binaries and blocked files | Completed |
| **Editing & Persistence** | In-place overwrite for writable URIs; SAF "Save As" (`ACTION_CREATE_DOCUMENT`) | Completed |
| **Recent Files** | Persistent history via Preferences DataStore, unified across SAF and external intents | Completed |
| **Settings & Formatting** | Material 3 themes, line numbers, word wrapping, i18n, and deep file formatting suite (EOL, indents, braces, SQL/JSON/XML rules, auto-format on save) | Completed |

---

## 2. Multi-Module Architecture

The project adheres to modern Android modularization standards:

```mermaid
graph TD
    App[":app"] --> FeatureRecent[":feature:recent"]
    App --> FeatureViewer[":feature:viewer"]
    App --> FeatureSettings[":feature:settings"]
    App --> CoreData[":core:data"]
    App --> CoreDomain[":core:domain"]
    App --> CoreDesignSystem[":core:designsystem"]
    App --> CoreModel[":core:model"]
    App --> CoreCommon[":core:common"]

    FeatureRecent --> CoreData
    FeatureRecent --> CoreDesignSystem
    FeatureRecent --> CoreModel
    FeatureRecent --> CoreCommon

    FeatureViewer --> CoreData
    FeatureViewer --> CoreDomain
    FeatureViewer --> CoreDesignSystem
    FeatureViewer --> CoreModel
    FeatureViewer --> CoreCommon

    FeatureSettings --> CoreData
    FeatureSettings --> CoreDesignSystem
    FeatureSettings --> CoreModel
    FeatureSettings --> CoreCommon

    CoreData --> CoreDomain
    CoreData --> CoreModel
    CoreData --> CoreCommon

    CoreDomain --> CoreModel
    CoreDomain --> CoreCommon

    CoreDesignSystem --> CoreCommon
```

### Module Responsibilities

* **`build-logic/convention`**: Centralized Gradle convention plugins managing compilation, Compose setup, Kotlin toolchains, and Android configurations.
* **`core:common`**: Pure JVM module containing shared primitives (`FwResult`, `FwError`), and `DispatcherProvider`.
* **`core:model`**: Pure JVM domain entities, configuration thresholds (`Limits`), file descriptors, and user preference models.
* **`core:domain`**: Pure JVM business logic: Structure of Arrays (SoA) JSON engine, `LineIndexer`, `TextWindowReader`, `StreamTextSearcher`, `FileSecurityScanner`, and `FileTypeResolver`.
* **`core:data`**: Storage Access Framework abstraction (`FileRepository`), `ContentResolver` operations, and DataStore persistence (`UserPreferencesRepository`, `RecentFilesRepository`).
* **`core:designsystem`**: Jetpack Compose theme, Material 3 color palettes, typography, error display cards (`FwErrorPanel`), and localized UI strings.
* **`feature:viewer`**: Screen composables and ViewModels for JSON, text, code, CSV table, Markdown preview, image, and Hex inspection.
* **`feature:recent`**: Recent file history display and quick actions.
* **`feature:settings`**: User configuration screen for theme, language, editor rules, and cache clearance.
* **`app`**: Application entry point, lightweight dependency injection (`AppContainer`), and top-level navigation.

---

## 3. File Routing & Security Resolution

### Intent Filtering

`AndroidManifest.xml` configures explicit intent filters for `ACTION_VIEW` and `ACTION_SEND`:
* Explicit MIME types: `application/json`, `text/*`, `image/*`.
* Common file extension patterns: `.json`, `.log`, `.txt`, `.md`, `.csv`, `.xml`, `.yaml`, `.yml`, `.kt`, `.java`, `.py`, `.js`, etc.
* Generic fallback: `application/octet-stream` and wildcard URIs.

### Resolution Pipeline

```
1. Input Uri Received
   │
2. Security Scan (FileSecurityScanner)
   ├─ Executable Magic Bytes (ELF, DEX, APK, Windows PE) -> Threat Blocked -> Isolated Hex View
   ├─ High-risk Shell Injection Signatures -> Threat Blocked -> Isolated Hex View
   └─ Safe -> Proceed
   │
3. Intent MIME Type Check (if specific and valid)
   │
4. File Name Extension Match (against known formats)
   │
5. Header Magic Bytes Sniffing (PNG, JPEG, GIF, WEBP, ZIP, PDF)
   │
6. Content Heuristic (UTF-8 validity check, NUL byte check, control char ratio < 5%)
   │
7. Final Fallback: Hex Viewer
```

### Storage Access Framework (SAF) Lifecycle

* **Persistent Permissions**: When opened via the SAF document picker, `takePersistableUriPermission(READ)` ensures durable access across app launches.
* **Transient Permissions**: When opened from third-party apps via `ACTION_VIEW`, access is bound to the intent lifecycle. If the process is restored after termination and the URI has expired, the repository captures the `SecurityException` and surfaces `FwError.UriExpired`, offering a clean reload button.

---

## 4. Processing & Rendering Engines

### 4.1 Dynamic Limits

Memory thresholds dynamically scale according to device `memoryClass` (standard 128MB baseline):

| Threshold | Baseline (128MB) | Scaling | Behavior on Overflow |
|---|---|---|---|
| Text Full In-Memory Load | 2 MB | $\times f$ | Transitions to streaming sparse line indexing; in-place editing disabled |
| Hard Reading Cap | $\min(\max(16\text{MB}, 0.25 \times \text{memoryClass}), 512\text{MB})$ (32 MB at 128MB) | Proportional | Stream read truncated with notification banner |
| JSON Tree Construction | 16 MB | $\times f$ | Falls back to plain text mode |
| JSON Formatting/Minifying | 8 MB | $\times f$ | Formatting disabled; displays raw stream |
| Maximum JSON Depth | 512 levels | Fixed | Hard fuse preventing recursive stack overflow |
| Maximum Line Chars (Render) | 10,000 chars | Fixed | Truncates visual display with ellipsis; full line remains searchable |

### 4.2 Streaming Text & Sparse Indexing

* **Sparse Indexing (`LineIndexer`)**: Performs a single-pass scan over the input stream, recording byte offsets every 512 lines (`LINE_INDEX_ANCHOR_STEP = 512`).
* **Multi-Encoding Scanning**: 8-bit encodings (UTF-8, GB18030, Big5, Shift_JIS) are scanned on `0x0A` byte boundaries, which do not overlap multi-byte sequence components. UTF-16 files are scanned using 2-byte aligned code units with BOM stripping.
* **Window Reader (`TextWindowReader`)**: Opens fresh streams skipped to the nearest floor anchor. Each page contains 512 lines, backed by a 9-page LRU cache with in-flight deduplication and `-1..+2` page viewport prefetching.
* **Full-Text Search (`StreamTextSearcher`)**: Performs a single-pass streaming scan in the background using `Dispatchers.IO`, handling arbitrarily long single lines without display truncation and supporting up to 500 match lines (with overflow banner).

### 4.3 Structure of Arrays (SoA) JSON Engine

* **Explicit-Stack Lexer**: Iterative state machine eliminating recursive calls. Enforces the 512-level depth limit, precise line/column tracking, and rejects trailing data after root values.
* **Parallel Primitive Storage**: `JsonNodeStore` tracks node relationships using 11 primitive arrays (`types`, `keyStarts`, `keyEnds`, `valueStarts`, `valueEnds`, `firstChildren`, `nextSiblings`, `lastChildren`, `parentIndices`, `depths`, `childCounts`). Node strings are referenced by text offsets rather than allocating heap objects.
* **O(1) Child Appending**: Tail pointers (`lastChildren`) allow immediate sibling linkage without iterating lists.
* **Virtualization-Friendly Traversal**: Depth-first traversal flattens visible nodes into an integer ID array consumed by `LazyColumn`.

### 4.4 Image Decoding

* Implements two-phase decoding via platform `BitmapFactory`.
* Queries dimensions with `inJustDecodeBounds = true`. Images exceeding the rejection limit (`IMAGE_MAX_PIXELS_REJECT = 100,000,000` pixels) are aborted to avoid decompression bombs.
* Safe images are downsampled via `inSampleSize` (with EXIF orientation correction) to match the display viewport and allocated memory. Bitmaps are reclaimed safely by Android's `NativeAllocationRegistry` GC without explicit `recycle()` races.

### 4.5 Persistence & Save Pipeline

* **In-Place Save**: Permitted for URIs with write permissions when the total file size is within `textFullLoadMax`.
* **Save As (`ACTION_CREATE_DOCUMENT`)**: Triggered when modifying read-only streams or creating files from clipboard content. Once saved, the new file is automatically recorded in recent history and transitioned to the active viewer.

---

## 5. State Management & Error Handling

* **Unidirectional Data Flow (UDF)**: Each screen exposes an immutable `StateFlow<UiState>` collected with `collectAsStateWithLifecycle()`. User actions trigger ViewModel intents.
* **Exhaustive Error Hierarchy**: Errors inherit from sealed interface `FwError`:
  * `PermissionDenied`: SAF read/write permission missing.
  * `UriExpired`: Temporary intent token expired after process restoration.
  * `NotFound`: Source file deleted or moved.
  * `JsonSyntax`: Parse error with specific line and column.
  * `JsonTooDeep`: Structure exceeded 512-level recursion safety cap.
  * `TooLarge`: File exceeded safety limits.
  * `Io`: Storage read/write failure.
  * `ImageTooLarge`: Image pixel dimensions exceeded safe rejection cap.
  * `OutOfMemory`: Device memory exhausted while processing file.
  * `DecodeFailed`: Charset or image decoding failure.
  * `SecurityThreat`: Disguised executable binary or malicious script detected.
  * `Unknown`: Unclassified error fallback.
* **Actionable Recovery (`FwErrorPanel`)**: Every error presentation provides clear next steps, such as reopening via file picker, switching to plain text or Hex mode, or navigating back.
