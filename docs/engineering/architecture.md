# Architecture Specification

> For product positioning, prioritized user scenarios, Material 3 visual tokens, and screen-by-screen UX wireframes, see [Product Requirements](../design/product-requirements.md), [Design System](../design/design-system.md), and [Interaction Specification](../design/interaction-spec.md).

## 1. Architectural Principles

FileWise is a lightweight, 100% offline file viewer and lightweight editor for Android.

1. **Physical Zero Network**: Network permissions (`INTERNET`, `ACCESS_NETWORK_STATE`) are stripped via `tools:node="remove"` in `AndroidManifest.xml`. File contents never leave the device.
2. **Instant Open**: `Application.onCreate` performs zero disk or blocking I/O; external file intents launch `ViewerActivity` directly.
3. **Bounded Memory**: Dynamic thresholds scale with device `memoryClass`. Large files stream via sparse line indexes and LRU window caches without loading full payloads into RAM.
4. **Resilient Degradation**: Unreadable, oversized, deeply nested, or suspicious files degrade cleanly (e.g., plain text fallback or isolated read-only Hex inspection) with clear recovery actions rather than crashing.

### Core Capability Matrix

| Capability | Engine / Mechanism | Module |
|---|---|---|
| **Intent Routing & Session Host** | `ACTION_VIEW` & `ACTION_SEND`; `ViewerSessionViewModel` + session-keyed ViewModels | `:app` |
| **Pre-Parse Security Scanning** | 17 typed `ThreatCode` checks (disguised ELF/DEX/PE/Mach-O/Java Class/ZIP, binary smuggling, destructive shell commands) | `:core:domain` |
| **JSON Engine** | Iterative RFC 8259 lexer + Structure of Arrays (SoA) `JsonNodeStore`, `BitSet` tree model, formatter/minifier | `:core:domain`, `:feature:viewer` |
| **Streaming Text & Logs** | 512-line sparse `LineIndexer`, `TextWindowReader` (9-page LRU cache), `HeuristicCharsetDetector`, single-pass $O(N)$ `StreamTextSearcher` | `:core:domain`, `:feature:viewer` |
| **Code & Multi-Language Formatting** | `CodeFormatter`, `XmlFormatter` (XXE-hardened), `SqlFormatter`, `JsonFormatter`, `TextFormatHelper` | `:core:domain` |
| **Markdown & CSV / TSV** | Async `MarkdownPreviewView` (H1–H6, inline styles, nested lists, fences) & RFC 4180 `CsvTableView` (sticky header, multiline quotes) | `:feature:viewer` |
| **Image Viewing** | Two-phase `BitmapFactory` decode, `100M` pixel cap + `16,384px` single-axis GPU clamp, zero-dep JPEG EXIF orientation, pinch-zoom | `:core:domain`, `:feature:viewer` |
| **Hex Inspection** | 4 KB paged `ByteWindowReader` + `HexDumper` with LRU caching and in-flight deduplication | `:core:domain`, `:feature:viewer` |
| **Editing & Persistence** | In-place overwrite (`"wt" -> "rwt" -> "w"` fallback) within memory limits; SAF `ACTION_CREATE_DOCUMENT` ("Save As") | `:core:data`, `:feature:viewer` |
| **Recent Files & Preferences** | Jetpack Preferences DataStore with corruption recovery, lossless TSV recent encoding, and persistable URI lifecycle | `:core:data`, `:feature:recent`, `:feature:settings` |

---

## 2. Multi-Module Architecture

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
    FeatureSettings --> CoreDomain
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

* **`build-logic/convention`**: Gradle convention plugins centralizing Android SDK targets, Compose compiler, Kotlin JVM toolchain (JDK 21), and library/app defaults.
* **`core:common`**: Pure JVM primitives (`FwResult`, `FwError`, `DispatcherProvider`).
* **`core:model`**: Pure JVM domain entities (`FileDescriptor`, `RecentFileItem`, `ViewerType`, `UserPreferences`, `FormattingPreferences`, `Limits`).
* **`core:domain`**: Pure JVM engines (`JsonLexer`, `JsonNodeStore`, `JsonTreeModel`, `JsonFormatter`, `LineIndexer`, `TextWindowReader`, `ByteWindowReader`, `StreamTextSearcher`, `HeuristicCharsetDetector`, `FileSecurityScanner`, `FileTypeResolver`, `CodeFormatter`, `XmlFormatter`, `SqlFormatter`, `HexDumper`, `ImageScale`).
* **`core:data`**: SAF & `ContentResolver` abstraction (`FileDataSource`, `FileRepository`), DataStore repositories (`UserPreferencesRepository`, `RecentFilesRepository`), and sandbox path guardrails.
* **`core:designsystem`**: Jetpack Compose Material 3 theme, static brand & syntax color tokens, curated `FwIcons` vector set, `UiText`, `BiDi`, `FwErrorPanel`, and centralized localized strings.
* **`feature:viewer`**: ViewModels and Compose screens for JSON, Text/Code/Log, Markdown, CSV/TSV, Image, and Hex viewing/editing.
* **`feature:recent`**: Recent files list ViewModel and UI.
* **`feature:settings`**: Global appearance, reading/editor defaults, and code formatting preferences.
* **`app`**: Application shell, manual DI container (`AppContainer`), `MainActivity` (Home + Settings navigation), and `ViewerActivity` / `ViewerHost` (session host).

---

## 3. File Routing, Session Lifecycle & Security Pipeline

### 3.1 Intent Filtering & Sandbox Protection
`AndroidManifest.xml` registers `ViewerActivity` (`documentLaunchMode="intoExisting"`) for:
* **`ACTION_VIEW`** (without `CATEGORY_BROWSABLE`): explicit MIME types (`text/*`, `application/json`, `application/xml`, `application/yaml`, `image/*`, etc.), case-insensitive extension patterns via API 26+ `pathAdvancedPattern`, and `application/octet-stream` fallback.
* **`ACTION_SEND`**: shared text payloads (`EXTRA_TEXT`) and shared file/image streams (`EXTRA_STREAM`).
* **Sandbox Isolation (`FileDataSource`)**: Rejects `file://` URIs targeting the app's own private sandbox directories or `/proc/self` before opening any stream.

### 3.2 Single-IPC Resolution Pipeline (`FileRepository.inspectUri`)
```text
1. Input URI Received
   │
2. Single-IPC Metadata + Header Probe (ContentResolver)
   ├─ Sandbox / permission failure -> FwError (PermissionDenied / UriExpired / NotFound)
   │
3. Pre-Parse Security Scan (FileSecurityScanner)
   ├─ Disguised executable (ELF / DEX / PE / Mach-O / Java Class / APK-ZIP under text ext)
   ├─ Binary smuggling in text (NUL bytes / >10% non-printable control bytes)
   ├─ Destructive shell / EICAR signatures
   │   └─ ThreatDetected -> Blocked UI -> Optional Read-Only Isolated Hex View
   └─ Safe -> Proceed
   │
4. Format Resolution (FileTypeResolver)
   ├─ Specific MIME Type
   ├─ File Extension Match
   ├─ Header Magic Bytes Sniffing (PNG, JPEG, WEBP, GIF, BMP, ZIP, PDF, etc.)
   ├─ Content Heuristic (JSON prefix guard, UTF-8 / UTF-16 / CJK text check)
   └─ Fallback: Hex Viewer
```

### 3.3 Viewer Session & SAF Permission Lifecycle
* **Session Switching**: `ViewerActivity` tracks sessions via `ViewerSessionViewModel` and session-keyed Compose ViewModels. On `onNewIntent`, `switchSession` clears the old `ViewModelStore` to reclaim AST/Bitmap/text memory immediately without calling `recreate()`.
* **Persistent vs. Transient SAF Grants**: Files picked via SAF call `takePersistableUriPermission(READ)` (and release it when removed from Recent or cleared in Settings). External `ACTION_VIEW` tokens are transient; if expired after process death, `SecurityException` maps cleanly to `FwError.UriExpired` with a one-tap reopen picker.

---

## 4. Processing & Rendering Engines

### 4.1 Dynamic Memory Limits (`Limits`)

Thresholds scale proportionally from a 128 MB `memoryClass` baseline ($f = \text{memoryClass} / 128$):

| Threshold | Baseline (128 MB) | Scaling | Overflow Behavior |
|---|---|---|---|
| Full Text In-Memory Load (`textFullLoadMax`) | 2 MB | $\times f$ | Streams via sparse index; in-place edit disabled |
| Hard Stream Read Cap (`readHardCap`) | 32 MB (`[16 MB, 512 MB]`) | $0.25 \times \text{memoryClass}$ | Stream read truncates with info banner |
| JSON Tree Construction (`jsonTreeMax`) | 16 MB | $\times f$ | Offers 1-tap fallback to Streaming Plain Text |
| JSON Format / Minify (`jsonPrettyMax`) | 8 MB | $\times f$ | Pretty/minify disabled; displays raw stream |
| JSON Nesting Depth (`JSON_MAX_DEPTH`) | 512 levels | Fixed | Iterative lexer trips `FwError.JsonTooDeep` |
| Max Rendered Line Chars | 10,000 chars | Fixed | Visual display truncated with ellipsis; full line remains searchable |
| Image Decode Rejection | 100M pixels | Fixed | Aborted during bounds probe (`FwError.ImageTooLarge`) |
| Image Single-Axis Texture Clamp | 16,384 px | Fixed | Downsampled by `ImageScale` to stay within GPU texture limits |

### 4.2 Streaming Text & Sparse Indexing
* **Sparse Indexing (`LineIndexer`)**: Single-pass scan recording byte anchors every 512 lines (`LINE_INDEX_ANCHOR_STEP = 512`), supporting 8-bit encodings (`UTF-8`, `GB18030`, `Big5`, `Shift_JIS`) and 2-byte aligned `UTF-16LE/BE` with BOM detection.
* **Window Reader (`TextWindowReader`)**: Seeks to the floor anchor and decodes 512-line windows backed by a 9-page LRU cache, in-flight `Deferred` deduplication, and `-1..+2` viewport prefetching.
* **Full-Text Search (`StreamTextSearcher`)**: Single-pass $O(N)$ background scan on `Dispatchers.IO`, handling arbitrarily long lines without truncation, capped at 500 matched lines with overflow notification.

### 4.3 Structure of Arrays (SoA) JSON Engine
* **Iterative Lexer (`JsonLexer`)**: Explicit stack eliminating JVM recursion stack overflows; strict RFC 8259 validation with exact line/column error reporting and trailing-token rejection.
* **Parallel Primitive Arrays (`JsonNodeStore`)**: 11 parallel primitive arrays (`types`, `keyStarts`, `keyEnds`, `valueStarts`, `valueEnds`, `firstChildren`, `nextSiblings`, `lastChildren`, `parentIndices`, `depths`, `childCounts`) referencing raw string offsets directly.
* **Iterative Tree Model (`JsonTreeModel`)**: `BitSet`-backed expansion state with $O(1)$ child appending and iterative depth-first visible-row flattening for `LazyColumn`.

### 4.4 Image Decoding & Persistence
* **Two-Phase Decoding (`BitmapLoader`)**: Probes dimensions via `inJustDecodeBounds = true`, rejects decompression bombs (`> 100M` pixels), computes safe `inSampleSize` (respecting both total decoded pixel budget and `16,384px` single-axis limit), and corrects JPEG EXIF orientation via a zero-dependency parser. Bitmap memory is reclaimed safely by Android's `NativeAllocationRegistry` GC.
* **Save Pipeline**: In-place save attempts `"wt" -> "rwt" -> "w"` modes via `FileDataSource`; read-only or in-memory sources (clipboard/shared text) transition seamlessly to SAF `ACTION_CREATE_DOCUMENT` ("Save As") and record the newly created URI in Recent Files.

---

## 5. State Management & Error Handling

* **Unidirectional Data Flow (UDF)**: ViewModels expose immutable `StateFlow<UiState>` collected with `collectAsStateWithLifecycle()`.
* **Exhaustive Error Hierarchy (`FwError`)**: `PermissionDenied`, `UriExpired`, `NotFound`, `JsonSyntax(line, column)`, `JsonTooDeep(maxDepth)`, `TooLarge(actual, limit)`, `Io`, `ImageTooLarge(width, height, maxPixels)`, `OutOfMemory`, `DecodeFailed(charset)`, `SecurityThreat(code, detail)`, and `Unknown`.
* **Actionable Recovery (`FwErrorPanel`)**: Every error surface maps to localized title/body text (`FwErrorMessages.kt`) and presents clear next actions (reopen file, view as plain text, inspect in safe Hex mode, or navigate back).
