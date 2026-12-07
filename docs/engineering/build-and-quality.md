# Engineering, Build, and Quality Standards

## 1. Build Configuration & Toolchain

### 1.1 Toolchain Specification

* **Gradle**: `9.9.3`
* **Android Gradle Plugin (AGP)**: `9.5.3`
* **Kotlin & Compose Compiler Plugin**: `2.5.0`
* **Compose BOM**: `2026.12.00` (Compose `1.13.1`, Material 3 `1.5.0`)
* **JDK Toolchain**: OpenJDK 21
* **SDK Targets**: `compileSdk = 37` (`compileSdkMinor = 1`), `targetSdk = 37`, `minSdk = 26` (Android 8.0+)
* **Gradle Acceleration**: `org.gradle.parallel=true`, `org.gradle.caching=true`, `org.gradle.configuration-cache=true`

### 1.2 Release Optimizations & Packaging

* **R8 Full Optimization**: Release builds enable code shrinking/obfuscation (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) with `proguard-android-optimize.txt` + `app/proguard-rules.pro`.
* **Complete Multi-Language Bundles**: Language splits are explicitly disabled (`bundle { language { enableSplit = false } }`) so in-app per-language switching works reliably across Play, F-Droid, and sideloaded builds.
* **Curated Vector Icons**: `core:designsystem` bundles only the required Apache-2.0 Material vectors in `FwIcons.kt` + `material-icons-core` (avoiding the 34 MB / 11,105-class `material-icons-extended` dependency).
* **Release Artifact Footprint**: Signed R8-optimized release AAB (`app-release.aab`) is ~5.0 MB; standalone R8 release APK is ~2–3 MB.

### 1.3 Strict Dependency Policy

To preserve zero-network trust, fast startup, and minimal binary size:

| Category | Allowed Libraries | Disallowed / Excluded | Rationale |
|---|---|---|---|
| **UI Framework** | Jetpack Compose BOM, Material 3, Activity Compose, `material-icons-core` + `FwIcons` | Legacy XML Views, DataBinding, `material-icons-extended` | Modern declarative UI without legacy or icon-pack bloat |
| **Architecture** | Lifecycle Runtime KTX, ViewModel Compose | Hilt, Dagger, Koin | Manual `AppContainer` DI eliminates reflection and startup overhead |
| **Persistence** | Jetpack Preferences DataStore | SharedPreferences, Room, SQLite | Async non-blocking I/O; zero native SQLite overhead |
| **Networking** | **None** | OkHttp, Retrofit, Ktor, Volley | Physical zero-network guarantee |
| **Analytics & Ads** | **None** | Firebase, GA, Crashlytics, AdMob | Absolute privacy; zero telemetry |
| **Parsing & Media** | Platform `BitmapFactory`, custom SoA JSON/text/formatter engines | Gson, Jackson, Moshi, Glide, Coil | Bounded memory, exact error locations, zero third-party CVEs |

---

## 2. Threat Model & Security Defenses

### 2.1 Zero-Permission Enforcement

`app/src/main/AndroidManifest.xml` explicitly removes network permissions merged from any transitive library:

```xml
<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />
```

Verified via `aapt2 dump permissions`: no `INTERNET`, `ACCESS_NETWORK_STATE`, or external storage permissions exist in the merged release manifest.

### 2.2 Attack Vectors & Mitigations

| Threat | Attack Vector | Potential Impact | Engineering Defense |
|---|---|---|---|
| **T1: Disguised Executables & Binary Smuggling** | Executable binary (ELF, DEX, PE, Mach-O, Java Class, APK/ZIP) renamed with a text/JSON extension, or NUL/control-byte smuggling | Deceptive rendering or unintended downstream execution | `FileSecurityScanner` inspects header bytes + extension context across 17 typed `ThreatCode` rules. Flagged files are blocked from rich parsing and routed to read-only Hex inspection; legitimate `.apk`/`.bin` open directly in Hex mode. |
| **T2: Destructive Shell / EICAR Payloads** | Scripts containing `rm -rf /`, `dd` to `/dev/`, `mkfs`, fork bombs, `/dev/tcp` or `nc -e` reverse shells, `/system` remount, or EICAR test signatures | Accidental execution/data loss if copied | Pre-parse content heuristic blocks direct rendering and warns with localized threat reason + safe Hex option. |
| **T3: Oversized Files & Infinite Streams** | Multi-GB logs or named pipes | OOM / ANR | `Limits` scales caps to device `memoryClass`; `LineIndexer` enforces `readHardCap` with cancellation checkpoints; copy/share IPC capped at 256 KB to prevent `TransactionTooLargeException`. |
| **T4: Deeply Nested JSON / XML XXE & Billion Laughs** | 10,000-level JSON or XML `DOCTYPE` / `ENTITY` expansion bomb | StackOverflowError / CPU & memory DoS | Iterative `JsonLexer` trips at 512 levels (`JsonTooDeep`); `XmlFormatter` disables external DTDs/entities and routes `DOCTYPE`/`ENTITY`/`CDATA` to a non-expanding fault-tolerant formatter. |
| **T5: Image Decompression Bombs & GPU Texture Overflow** | Tiny compressed image expanding to >100M pixels or `1 × 100,000,000` aspect ratio | Native OOM / HWUI texture crash | Two-phase bounds probe rejects `> 100M` pixels; `ImageScale` clamps both total decoded pixels and single-axis `16,384 px` texture limits. |
| **T6: Backup & Device-Transfer Data Leakage** | Cloud backup or device migration extracting recent file URIs/history | File metadata exposure | `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `data_extraction_rules.xml` exclude all app domains. |
| **T7: Private Sandbox Path Traversal** | Malicious external app sending `file:///data/data/com.lianglliu.filewise/...` or `/proc/self/...` | Reading private DataStore preferences | `FileDataSource.assertSafeUri` canonicalizes `file://` paths and blocks private app data directories and `/proc/self`. |

---

## 3. Quality Assurance, CI & Verification

### 3.1 Automated Unit Test Suite

Run all JVM unit tests across every module:

```bash
./gradlew test
```

* **Current Baseline**: **230 unit tests**, 100% pass rate (0 failed, 0 skipped).
* **Coverage Highlights**:
  * `:core:model`: `LimitsTest`
  * `:core:domain`: `FileSecurityScannerTest`, `FileTypeResolverTest`, `HeuristicCharsetDetectorTest`, `JsonLexerTest`, `JsonTreeModelTest`, `LineIndexerTest`, `LineSyntaxTokenizerTest`, `TextWindowReaderTest`, `ByteWindowReaderTest`, `StreamTextSearcherTest`, `HexDumperTest`, `ImageScaleTest`, `TextFormatHelperTest`, `CodeFormatterTest`, `XmlFormatterTest`, `SqlFormatterTest`
  * `:core:data`: `DefaultFileRepositoryTest`, `RecentFilesRepositoryTest`, `UserPreferencesRepositoryTest`, `SecurityExceptionMappingTest`
  * `:core:designsystem`: `FwErrorMessagesTest`
  * `:feature:recent` & `:feature:settings`: `RecentViewModelTest`, `SettingsViewModelTest`
  * `:feature:viewer`: `JsonViewerViewModelTest`, `TextViewerViewModelTest`, `CsvAndMarkdownParserTest`, `HexViewerViewModelTest`, `ImageViewerViewModelTest`
  * `:app`: `SamplePayloadHolderTest`

### 3.2 Static Analysis, Compiler & CI Gates

* **Continuous Integration (`.github/workflows/ci.yml`)**: Runs on every push and PR to `master`—executes `./gradlew test --no-daemon` and `./gradlew lintDebug --no-daemon`.
* **Android Lint (`./gradlew lintDebug`)**: Maintained at **0 errors and 0 warnings** across all 6 Android modules (`app`, `core:data`, `core:designsystem`, `feature:recent`, `feature:settings`, `feature:viewer`), including zero `HardcodedText`, `MissingTranslation`, `UnusedResources`, and `LocalContextGetResourceValueCall` (use `LocalResources.current` / `stringResource`) issues.
* **Kotlin Compiler**: **0 warnings** under Kotlin `2.5.0` across all 9 project modules (plus `build-logic`).

---

## 4. Accessibility & Layout Standards

Full internationalization and accessibility contracts live in [Internationalization & Accessibility (i18n & A11y)](i18n-and-a11y.md). Key engineering invariants:

1. **Touch Targets**: All interactive targets maintain at least `48dp × 48dp`.
2. **Real TalkBack Content Readability**: Never place container-level `contentDescription` on text/code pages that shadows child `Text` nodes; screen readers must be able to traverse actual file lines.
3. **Dynamic Font Scaling**: All layouts, gutters, CSV columns, and Hex columns scale cleanly with `LocalDensity.current.fontScale` up to `2.0x`.
4. **BiDi Text Isolation**: User-controlled filenames and dynamic values wrap with `String.bidiIsolate()` (`\u2068...\u2069`).
