# Engineering, Build, and Quality Standards

## 1. Build Configuration & Toolchain

### 1.1 Toolchain Specification

* **Gradle**: 9.9.3
* **Android Gradle Plugin (AGP)**: 9.5.3
* **Kotlin**: 2.5.0
* **JDK Toolchain**: OpenJDK 21
* **SDK Targets**: `compileSdk = 37` (`compileSdkMinor = 1`), `targetSdk = 37`, `minSdk = 26` (Android 8.0 Oreo+)
* **Build Acceleration**: `org.gradle.parallel=true`, `org.gradle.caching=true`, `org.gradle.configuration-cache=true`

### 1.2 Release Optimizations & Packaging

* **R8 Optimization**: Release builds enable full-mode R8 code obfuscation (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`), combined with `proguard-android-optimize.txt`.
* **Language Packaging**: Multi-language splits are disabled (`bundle { language { enableSplit = false } }`) to guarantee that all localized strings remain accessible when installed via F-Droid, GitHub APK releases, or manual sideloading.
* **Release Artifact Size**: Unsigned release APK with full R8 optimization is approximately 2.1 MB.

### 1.3 Dependency Policy

To ensure security, offline operation, and small footprint, the dependency tree is strictly restricted:

| Category | Allowed Libraries | Disallowed / Excluded | Rationale |
|---|---|---|---|
| **UI Framework** | Jetpack Compose BOM, Material 3, Activity Compose | Classic XML Views, Databinding | Modern declarative UI, zero legacy layout overhead |
| **Architecture** | ViewModel Compose, Lifecycle Runtime Ktx | Hilt, Dagger | Manual dependency container (`AppContainer`) eliminates reflection and startup delays |
| **Storage** | Jetpack Preferences DataStore | SharedPreferences, Room, SQLite | Non-blocking async I/O on background dispatchers; zero native binary bloat |
| **Network** | **None** | OkHttp, Retrofit, Ktor, Volley | Zero networking capability compiled into the application |
| **Analytics & Ads** | **None** | Firebase, Google Analytics, AppCenter, AdMob | Absolute privacy; zero tracking |
| **Parsing & Media** | Native `ImageDecoder`, `BitmapFactory`, custom SoA parser | Gson, Jackson, Moshi, Glide, Coil | Custom SoA parser provides O(1) appending and line tracking; native APIs eliminate third-party dependencies |

---

## 2. Threat Model & Security Defenses

### 2.1 Zero-Permission Enforcement

The application manifest explicitly strips network permissions:

```xml
<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />
```

Audited using `aapt2 dump permissions`: only the internal platform broadcast token `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` is present.

### 2.2 Attack Vectors & Mitigations

| Threat | Attack Vector | Potential Impact | Engineering Defense |
|---|---|---|---|
| **T1: Malicious Executables** | Opening disguised `.apk`, `.dex`, `.elf`, or Windows `.exe`/`.dll` | Arbitrary execution risks on system | `FileSecurityScanner` checks the first 512 bytes for executable magic numbers (`0x7F 'E' 'L' 'F'`, `'d' 'e' 'x'`, `'P' 'K'`, `'M' 'Z'`). Files flagged as high risk are blocked from standard rendering and directed to safe read-only Hex inspection. |
| **T2: Script Injections** | Shell scripts containing destructive commands (`rm -rf`, `mkfs`, fork bombs) | Data loss if copied or inadvertently executed | Content heuristic scans the initial 8KB for dangerous shell commands. Flagged as `SecurityScanResult.Threat`, requiring explicit safe inspection. |
| **T3: Oversized Files & Infinite Streams** | Opening multi-gigabyte files or infinite named pipes | Out-of-memory crashes | Pre-check against `FileDescriptor.sizeBytes`. Read streams are bounded by `Limits.readHardCap`. Sparse index generation runs incrementally on background coroutines with cancellation support. |
| **T4: Deeply Nested JSON** | Recursive payload with 10,000+ nested brackets | StackOverflowError | Non-recursive explicit-stack lexer (`JsonLexer`) with a hard depth fuse at 512 levels. Triggers `FwError.JsonTooDeep` and falls back to plain text. |
| **T5: Decompression Bombs** | High-resolution image payload with small compressed size | Native allocation failure | Two-phase decode: first probes dimensions using `inJustDecodeBounds = true`. Rejects images exceeding `IMAGE_MAX_PIXELS_REJECT` (100M pixels) before memory is allocated. |
| **T6: Sandbox Snooping** | Third-party inspection of recent file data | File path disclosure | `android:allowBackup="false"`. DataStore records only content URIs and display names. File payloads are never mirrored into private cache directories. |

---

## 3. Quality Assurance & Test Verification

### 3.1 Automated Test Coverage

The test suite covers domain logic, file repositories, streaming search, format detection, and ViewModels:

```bash
./gradlew test
```

Current test execution summary:
* **Pass Rate**: 100% (0 failures, 0 errors, 0 skipped across all modules)
* **Execution Time**: ~2.5 seconds on JVM

Key test suites:
* `FileSecurityScannerTest`: Executable headers (ELF, DEX, APK, PE), destructive shell patterns, and safe text differentiation.
* `TextViewerViewModelTest`: Sparse indexing, pagination, search navigation, and Save As transitions.
* `JsonViewerViewModelTest` & `JsonLexerTest`: Tree expansion, formatting, minifying, depth limit fuse, and syntax error mapping.
* `TextWindowReaderTest` & `LineIndexerTest`: Multi-encoding byte boundary alignment, BOM stripping, and window pagination.
* `DefaultFileRepositoryTest` & `SecurityExceptionMappingTest`: SAF descriptor resolution, input stream handling, and security exception mapping.
* `HeuristicCharsetDetectorTest`: Character encoding detection (UTF-8, UTF-16, GB18030, BOM).
* `HexViewerViewModelTest` & `ImageViewerViewModelTest`: Hex dump generation, error handling, and image bounds rejection.
* `SettingsViewModelTest` & `RecentViewModelTest`: User preferences, language, editor settings, and recent history.
* `UserPreferencesRepositoryTest` & `TextFormatHelperTest`: Comprehensive file formatting preferences persistence, multi-language formatting engines (JSON, SQL, XML, Code), and migration safety.
* `SamplePayloadHolderTest`: In-process payload bridge lifecycle.

### 3.2 Static Analysis & Lint Standards

* CI runs `./gradlew lintDebug` to enforce strict formatting and accessibility checks.
* **Error Level Checks**:
  * `HardcodedText`: Forbids hardcoded strings in user-facing UI.
  * `MissingTranslation`: Ensures parity between English (`values/`) and Chinese (`values-zh-rCN/`).
  * `UnusedResources`: Flags obsolete drawables, colors, or strings.
* Current Lint status: **0 errors**.

---

## 4. Accessibility & Layout Standards

1. **Touch Targets**: All interactive elements maintain a minimum hit box of $48\text{dp} \times 48\text{dp}$.
2. **Virtualization Semantics**: Streaming text list merges every 512 lines into a single accessible node with `a11y_lines_range` descriptions, preventing TalkBack from stalling on large files.
3. **Dynamic Font Scaling**: Layouts support system font scaling up to 200% (`fontScale = 2.0`) without content clipping or overlapping controls.
4. **BiDi Text Isolation**: File names and dynamic content are wrapped with Unicode directional isolates (`\u2068...\u2069`) via `String.bidiIsolate()` to maintain consistent Left-to-Right layout when viewing RTL filenames.
