# Interaction & Screen Specification

> Part of the **Design Documentation** ([Product Requirements](product-requirements.md) · [Design System](design-system.md)).

## 1. Summary of UX Problems Fixed by This Redesign

| Area | Legacy Design Flaw | Redesign Solution |
|---|---|---|
| **Home Screen** | Two cramped equal-width top buttons; non-persistent onboarding card reappearing every launch; permanent sample chips; accidental delete via naked `×` button. | `MediumTopAppBar` + compact 1-tap Clipboard bar + bottom-end `ExtendedFAB` + time-grouped cards + type filter chips + swipe-to-remove with Snackbar Undo; onboarding & samples live cleanly in empty state and DataStore-persisted flag. |
| **Navigation** | Hard `if/when` route cuts with zero animation and no Predictive Back; 3-level nested Settings with 1-item intermediate menu. | Flattened 2-level Settings; typed back stack with Material 3 Shared-Axis X transitions + Android 14+ `PredictiveBackHandler`. |
| **Viewer Chrome** | Triple-stacked top bars (~180dp lost); 5 overloaded top action icons; duplicate `Minify`; read-only `Format/Minify` jumping `.log` / MD / CSV into raw editing. | Single compact `TopAppBar` (title + metadata subtitle + `Search` + `More ⋮`); thumb-reachable **Bottom Inspector Dock** + live `Aa` Display `ModalBottomSheet`; Format/Minify scoped properly to Edit mode IME accessory bar & code overflow. |
| **JSON Viewer** | No search; no node detail/JSONPath copy; monochrome Raw text mode; no indent guides; boxed `OutlinedTextField`; no explicit `Save As`. | Tree & Raw search with auto-expand; tap/long-press Node Inspector sheet (JSONPath + copy); indent guide lines; syntax-highlighted Raw mode; full-bleed editor + IME bar + explicit `Save As`. |
| **Text / Code / MD / CSV** | Inaccurate wrapped jump on 512-line chunks; no `Go to Line`; no inline match highlight; no code/log coloring; static MD links; bare CSV cells. | Per-line virtualized `LazyColumn` over LRU pages (exact jumps); auto-focused inline TopBar search with substring highlights; `Go to Line`; clickable encoding chip; lightweight code/log highlighter; enhanced MD & CSV inspectors. |
| **Hex / Image / Error** | Bare Hex dump without headers/jump/narrow mode; fixed Image top bar & reset-only double-tap; error screens lacking `TopAppBar`; legacy `Toast`. | Sticky Hex column headers + `8B/16B` toggle + offset jump; immersive tap-toggle Image viewer + `1x ↔ 2.5x` animated zoom + metadata/bg/rotate/share bar; `FwErrorScaffold` + `SnackbarHost` everywhere. |

---

## 2. Navigation Architecture

```mermaid
flowchart LR
    External["External App\nACTION_VIEW / ACTION_SEND"] --> Viewer["ViewerActivity\n(Session-Keyed Host)"]
    Home["MainActivity: Home\n(Recent + Clipboard + FAB)"] -->|"Open File / Recent / Paste"| Viewer
    Home -->|"Shared-Axis X + Predictive Back"| Settings["Settings\n(Appearance, Reading, Tips, About)"]
    Settings -->|"Shared-Axis X + Predictive Back"| Formatting["Code Formatting Rules\n(Live Preview + Inline Controls)"]
    Viewer -.->|"In-Place ModalBottomSheet"| QuickDisplay["Quick Display Sheet (Aa)\nFont Size · Wrap · Line # · Encoding"]
```

- **Modal Hierarchy**:
  - `ModalBottomSheet`: contextual pickers & inspectors (`Aa` Quick Display, Encoding Picker, JSON Node Inspector, CSV Cell Inspector, Language Picker, Default Opener Guide).
  - `AlertDialog`: explicit confirmations or numeric input (`Unsaved Changes`, `Clear Recent`, `Go to Line`, `Jump to Offset`).
  - `SnackbarHost`: all transient operation feedback and Undo actions.

---

## 3. Screen-by-Screen Wireframes & Interaction Contracts

### 3.1 Home & Recent Files (`MainHomeScreen`, `RecentScreen`)

```text
┌─────────────────────────────────────────┐
│ FileWise                      [🔍] [⚙] │  MediumTopAppBar (collapses on scroll)
├─────────────────────────────────────────┤
│ ┌─────────────────────────────────────┐ │
│ │ [📋] Paste from Clipboard       ›  │ │  Compact tonal 1-tap action strip
│ │      Inspect JSON, logs, or text    │ │
│ └─────────────────────────────────────┘ │
│                                         │
│ [All] [JSON] [Text & Code] [Image] [Hex]│  FilterChips (shown when >1 category)
│                                         │
│ Today                                   │  Time buckets: Today / Yesterday / Earlier
│ ┌─────────────────────────────────────┐ │
│ │ [{}] api_response.json           ⋮  │ │  FwFileTypeBadge + overflow menu
│ │      JSON · 42.3 KB · 5m ago        │ │  Swipe left -> Remove + Snackbar Undo
│ ├─────────────────────────────────────┤ │
│ │ [📄] crash_2026.log              ⋮  │ │
│ │      LOG · 14.2 MB · 2h ago         │ │
│ └─────────────────────────────────────┘ │
│                      ┌────────────────┐ │
│                      │ [📂] Open File │ │  ExtendedFAB (collapses on scroll)
│                      └────────────────┘ │
└─────────────────────────────────────────┘
```
- **Recent Search**: Tapping `[🔍]` in the Home TopAppBar swaps the bar to an auto-focused filter input that filters recent files live by filename.
- **Undo-Safe Deletion**: Swiping or choosing "Remove" hides the row immediately and shows a Snackbar with `Undo`; persistable URI permission is released only after the Snackbar dismisses without Undo.
- **Empty State**: Centered workbench empty state with quick sample pills (`sample.json`, `sample.log`) + dismissible default-opener guide card persisted via `homeGuideDismissed` in DataStore.

### 3.2 JSON Viewer (`JsonViewerScreen`)

```text
┌─────────────────────────────────────────┐
│ ←  api_response.json          [🔍] [⋮] │  Single TopAppBar (subtitle: JSON · 42 KB)
│    JSON · 42.3 KB                       │  ⋮: Edit, Copy, Share, Save As,
├─────────────────────────────────────────┤     Format, Minify, View as Plain Text
│  ▾ {4}                                  │
│  │ ▸ "meta": {3}                        │  Subtle 1dp vertical indent guide lines
│  │ ▾ "items": [12]                      │
│  │ │ ▾ [0] {5}                          │
│  │ │ │ "id": 10482                      │  Tap leaf / long-press any node ->
│  │ │ │ "name": "FileWise Workbench"     │  Node Inspector BottomSheet (JSONPath,
│  │ │ │ "offline": true                  │  type, full value, Copy Value/Key/Path)
├─────────────────────────────────────────┤
│ [ 🌳 Tree | </> Raw ]   [⊞] [⊟]  [Aa]  │  Bottom Dock (Raw shows Format/Minify/Aa)
└─────────────────────────────────────────┘
```
- **Inline Search**: TopBar transitions to an auto-focused search input (`1/8`, `↑`, `↓`, `×`); matching nodes auto-expand ancestors in Tree mode and highlight matched text inline in both Tree and Raw modes.
- **Edit Mode**: Full-bleed borderless monospace editor; TopBar shows `[←]`, `api_response.json •` (dirty dot), and filled `[Save]`; IME-docked accessory bar directly above the soft keyboard holds `[Format]`, `[Minify]`, `[Save As]`, and live line/char count.

### 3.3 Text, Code, Log, Markdown & CSV Viewer (`TextViewerScreen`)

```text
┌─────────────────────────────────────────┐
│ ←  server_prod.log            [🔍] [⋮] │  Single TopAppBar (subtitle: LOG · 14.2 MB)
│    LOG · 14.2 MB                        │  ⋮: Edit, Copy, Share, Save As, Go to Line,
├─────────────────────────────────────────┤     Format/Minify (formattable code only)
│   1 │ 2026-12-07 10:01:02 [INFO] Boot   │
│   2 │ 2026-12-07 10:01:03 [WARN] Retry  │  Per-line virtualized LazyColumn
│   3 │ 2026-12-07 10:01:04 [ERR] Timeout │  Lightweight code & log syntax coloring
│   4 │   at io.net.Socket.read(42)       │  Inline search keyword highlight
├─────────────────────────────────────────┤
│ [UTF-8]   Ln 1 / 84,210           [Aa]  │  Bottom Status Strip:
│  ↑ tap     ↑ tap to Go to Line     ↑    │  Encoding Sheet · Go to Line · Display Sheet
└─────────────────────────────────────────┘
```
- **Markdown / CSV**: Bottom Dock left hosts `[Preview | Source]` or `[Table | Source]`. Markdown adds copy buttons on code blocks, clickable links, task checkboxes, and GFM tables; CSV adds `#` row index, `rows × cols` pill, and tap-cell full content sheet.
- **Edit Mode**: Identical clean full-bleed editor + IME-docked `[Format]`, `[Minify]`, `[Save As]` + line/char count.

### 3.4 Hex Inspector (`HexViewerScreen`)
- Single `TopAppBar` showing filename + exact byte size (`1.42 MB · 1,488,896 B`).
- Sticky column header row (`OFFSET | 00..07 (or 0F) | ASCII`).
- Bottom strip: clickable offset pill (`0x00000000` → `Jump to Offset` dialog), `8B / 16B` width toggle (auto-defaults to `8B` on compact phones `< 440dp` for zero horizontal scrolling), and `[Aa]` font size control.

### 3.5 Image Viewer (`ImageViewerScreen`)
- Single tap smoothly toggles top & bottom translucent bars (`AnimatedVisibility` + system bar sync).
- Double-tap smoothly animates `1x ↔ 2.5x` centered toward the tap focal point; pinch-zoom (`1x–6x`) + bounded single-finger drag pan when zoomed.
- Bottom bar displays dimensions/size/zoom (`1920 × 1080 · 840 KB · 100%`) + `[Background Cycle: Checker / Dark / Light]`, `[Rotate 90°]`, and `[Share]`.

### 3.6 Settings (Flattened 2-Level Structure)
- **Level 1 (`SettingsScreen`)**: Material 3 `FwGroupedCard` sections capped at `720dp` max width on tablets/foldables:
  1. *Appearance & Language*: Inline 3-way `SegmentedButtonRow` (Auto / Light / Dark), Dynamic Color `Switch` (Android 12+), Language `ModalBottomSheet`.
  2. *Reading & Editor Defaults*: Inline Font Size stepper (`A- / 13sp / A+`) + live monospace preview row, Show Line Numbers `Switch`, Wrap Lines `Switch`, Code & File Formatting entry (with live rules summary).
  3. *Tips & Privacy*: How to Set as Default (`ModalBottomSheet`), Clear Recent Files (Confirm Dialog + Snackbar).
  4. *About*: Offline guarantee banner (`100% Offline · Zero Network Permissions`) + GitHub / Privacy Policy / Apache 2.0 License.
- **Level 2 (`FormattingSettingsScreen`)**:
  - Top **Live Formatting Preview Card** backed by the actual `JsonFormatter`, `CodeFormatter`, `SqlFormatter`, and `XmlFormatter` engines (switchable mini tabs `JSON | Code | SQL | XML`).
  - All 2–3 choice rules (`Indent Style`, `Tab Size`, `EOL`, `Brace Style`, `SQL Case`) rendered as inline segmented controls—zero modal dialogs.
  - TopBar `Reset` action restores defaults with Undo Snackbar.

---

## 4. Android UX Best Practices Compliance

| Practice | Standard |
|---|---|
| **Edge-to-Edge** | `enableEdgeToEdge()` with dynamic light/dark system bar icons (`applyThemedSystemBars`) and proper `Scaffold` / `navigationBarsPadding` / `imePadding`. |
| **Predictive Back (API 34+)** | `PredictiveBackHandler` drives fluid interactive back progress on Home ↔ Settings ↔ Formatting; `BackHandler` guards active search bars and unsaved edits. |
| **Adaptive Layouts** | `720dp` centered content max-width on Medium/Expanded screens (`>= 600dp`); Hex automatically adapts `8B` vs `16B` to viewport width. |
| **Accessibility & BiDi** | `>= 48dp` hit targets, WCAG AA >= 4.5:1 contrast, TalkBack line-level readability, dynamic `fontScale` up to `2.0x`, `bidiIsolate()` on all filenames and values. |
| **Performance** | Zero extra navigation/UI dependencies; per-line `LazyColumn` over LRU cached pages; all parsing/highlighting/formatting off the main thread. |
