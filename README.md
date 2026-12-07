# FileWise

Fast, offline JSON & text viewer for Android. Built with Jetpack Compose and Kotlin Coroutines.

[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)](https://developer.android.com)
[![Permissions](https://img.shields.io/badge/Permissions-Zero%20(No%20Internet)-brightgreen.svg)](#security--privacy)
[![Tests](https://img.shields.io/badge/Tests-Passing-brightgreen.svg)](#building-from-source)
[![APK Size](https://img.shields.io/badge/APK%20Size-~2.1%20MB-orange.svg)](#architecture)

---

## Overview

FileWise is a lightweight, zero-permission file viewer and editor for Android. Designed to replace heavy office suites or ad-ridden tools when opening text, code, logs, and structured data, it launches instantly from system file pickers, chat apps, or clipboard shortcuts.

### Supported Formats & Capabilities

* **JSON**: Interactive tree view (expand/collapse nodes) and text mode with syntax highlighting, bidirectional formatting/minifying, depth fuse (512 levels) to prevent recursion issues, and precise line/column syntax error reporting.
* **Code & Development Files**: Kotlin (`.kt`), Java, Python, Go, Rust, C/C++, JavaScript, TypeScript, XML, YAML/YML, HTML, SQL, Shell scripts, Gradle, Properties, and generic text. Configurable formatting engine supporting custom indentation, EOL conversions, brace styles, language-specific syntax rules, and format-on-save.
* **Structured Data**:
  * **CSV / TSV**: Dedicated Table View with aligned columns, sticky header, alternating rows, RFC 4180 multiline quotes, and horizontal scroll, alongside raw text mode.
  * **Markdown (`.md`)**: Instant Preview Mode rendering headings (H1–H6), inline styles (bold, italic, inline code, strikethrough, links), blockquotes, nested lists, and code blocks, alongside editable text mode.
* **Large Files & Logs (`.log`, `.txt`)**: Sparse index window reader supporting large files smoothly without out-of-memory errors; multi-encoding detection (UTF-8, GB18030, Big5, Shift_JIS, UTF-16LE/BE) and single-pass background search.
* **Images (`.png`, `.jpg`, `.webp`, `.gif`, `.bmp`)**: Memory-safe two-phase decode with EXIF orientation correction, downsampling, checkerboard transparency, bounded pinch-to-zoom/pan, and double-tap reset. (`.svg` opens as editable XML/text.)
* **Hex Fallback (`.bin`, `.pdf`, `.zip`, etc.)**: 4KB paged hexadecimal inspector displaying Offset, Hex, and ASCII columns.
* **Editing & Persistence**: In-place saving for writable URIs within memory limits, and Storage Access Framework (SAF) "Save As" (`ACTION_CREATE_DOCUMENT`) for read-only or newly created content.
* **Pre-Execution Threat Detection**: Offline binary signature and malicious shell pattern scanner protecting devices from dangerous executables (ELF, DEX, APK, PE) before parsing, offering isolated Hex inspection fallback.

---

## Architecture

The project follows modern Android architecture recommendations (Now in Android / Multi-Module conventions):

```
FileWise/
├── build-logic/convention/       # Composite build convention plugins (Kotlin, Compose, Library, App)
├── core/
│   ├── common/                   # Pure JVM: Result/Error models, DispatcherProvider
│   ├── model/                    # Pure JVM: Domain entities, Limits, FileDescriptor
│   ├── domain/                   # Pure JVM: SoA JSON engine, LineIndexer, TextWindowReader, SecurityScanner
│   ├── designsystem/             # Compose theme, Material 3 color schemes, typography, shared UI components
│   └── data/                     # Repository layer, ContentResolver abstraction, Preferences DataStore
├── feature/
│   ├── recent/                   # Recent files history and entry list
│   ├── settings/                 # Theme, language, editor settings, and advanced file formatting preferences
│   └── viewer/                   # Viewers: JSON tree/text, Markdown, CSV, Streaming text, Image, Hex
└── app/                          # App shell, DI container (AppContainer), activity hosts, and navigation
```

### Key Technical Highlights

1. **Structure of Arrays (SoA) JSON Engine**: 11 parallel primitive arrays track node hierarchies and text offsets without allocating separate object nodes for key-values, cutting memory expansion from 8x to 1.3x.
2. **Sparse Line Indexing**: O(1) page lookups with 512-line anchors, 9-page LRU cache, and `-1..+2` viewport prefetching for smooth scrolling on large files.
3. **Pure-JVM Core**: Core parsing, security scanning, and search algorithms have zero Android dependencies and run in JVM unit tests in milliseconds.
4. **Zero Network Permissions**: The `AndroidManifest.xml` explicitly strips `android.permission.INTERNET` and `ACCESS_NETWORK_STATE`. All operations remain on-device.

---

## Security & Privacy

* **100% Offline**: Zero network capability compiled into the binary.
* **No Telemetry**: No analytics SDKs, advertising libraries, or crash reporting servers.
* **Scoped Storage**: Reads files strictly via system-delegated `Uri` handles. Temporary access tokens are released when closing the viewer.

---

## Building from Source

### Prerequisites

* JDK 21
* Android Studio (compatible with AGP 9.5+ / Gradle 9.9+) or command-line Android SDK
* Android SDK Platform 37.1 (`compileSdk = 37`, `compileSdkMinor = 1`, `minSdk = 26`)

### Build Commands

```bash
# Run unit test suite
./gradlew test

# Assemble debug APK
./gradlew assembleDebug

# Run release build with R8 optimizations and resource shrinking
./gradlew assembleRelease
```

---

## Documentation

* [Architecture Specification](docs/01-architecture-spec.md): Architectural design, memory caps, SoA JSON engine, and routing pipeline.
* [Engineering & Quality](docs/02-engineering-and-quality.md): Build configuration, R8 optimization, threat model, and test coverage.
* [Release Playbook](docs/03-release-playbook.md): Distribution channels, metadata structure, and release checklist.
* [Internationalization & A11y](docs/04-i18n.md): Localization keys contract, bidirectional text safety, and accessibility requirements.
* [Privacy Policy](docs/privacy-policy.html): Complete privacy policy statement.

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
