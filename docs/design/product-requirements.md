# Product Requirements (PRD)

> Part of the **Design Documentation** ([Design System](design-system.md) · [Interaction Spec](interaction-spec.md)).

## 1. Product Positioning

**FileWise** is a **100% offline, instant-open, precision file workbench for Android**—built for developers, QA engineers, SREs, and technical power users who regularly open structured data, logs, source code, Markdown, CSV/TSV tables, images, and unknown binaries from messaging apps, email, file managers, or the clipboard.

### Core Product Promises
1. **Zero Network, Zero Accounts, Zero Ads**: Physically strips `INTERNET` and `ACCESS_NETWORK_STATE` permissions so sensitive configs, API payloads, and production logs never leave the device.
2. **Instant Startup, Bounded Memory**: Opens external intents directly into the viewer without blocking I/O; handles multi-megabyte logs and deeply nested JSON safely via streaming and iterative parsers.
3. **Content First**: Maximizes screen space for inspecting real content while keeping frequent tools effortless to reach with one thumb.

---

## 2. Prioritized User Scenarios (Jobs-to-be-Done)

| Priority | Scenario | Est. Share | User Job | Target Experience |
|---|---|---|---|---|
| **P0** | **External Intent Open** (`ACTION_VIEW` / `ACTION_SEND`) | ~60% | Open a `.json`, `.log`, `.csv`, `.md`, source file, or image received in WeChat/Telegram/Slack/Files. | Single-layer clean header with file metadata subtitle; immediate content focus; 1-tap search, encoding switch, jump-to-line, and live display options (`Aa`). |
| **P0** | **Clipboard Instant Inspect** | ~25% | Paste a minified JSON payload or stack trace copied from chat/terminal, inspect structure, and copy a value or formatted output. | 1-tap compact clipboard bar on Home; auto-detects JSON vs text; instant tree view, search, JSONPath copy, and format/copy. |
| **P1** | **Recent Files Hub** | ~10% | Reopen recently viewed logs, configs, or tables and keep the list tidy without accidental deletions. | Time-grouped list (`Today` / `Yesterday` / `Earlier`), type filter chips, inline search, and swipe-to-remove with Snackbar Undo. |
| **P1** | **Light Editing, Formatting & Export** | ~4% | Edit a config/JSON/script within memory limits, optionally format/minify, and save in place or explicitly `Save As`. | Clear editing boundary with dirty indicator, full-bleed editor, IME-docked accessory bar, explicit `Save` + `Save As`, and syntax error preservation. |
| **P2** | **Binary & Security Threat Inspection** | ~1% | Safely inspect unknown binaries or flagged disguised executables/scripts without risking execution. | Clear localized threat explanation + 1-tap isolated read-only Hex inspection with column headers, `8B/16B` width toggle, and offset jump. |

---

## 3. Explicit Non-Goals (Scope Guardrails)

To keep release artifacts compact (~2–5 MB), cold start instantaneous, and security surface minimal, FileWise intentionally excludes:
- Cloud sync, user accounts, telemetry, crash reporting SDKs, or any network permissions.
- Full IDE workflows (LSP, Git clients, embedded terminals, project directory trees).
- Heavy office document editors (DOCX/XLSX/PDF authoring).

---

## 4. Feature Matrix by Viewer

| Viewer | Read Capabilities | Search & Navigation | Light Edit / Export |
|---|---|---|---|
| **JSON** | Collapsible SoA Tree (with indent guides) & syntax-highlighted Raw view; tap node for JSONPath + full value sheet | Tree & Raw search with ancestor auto-expand, inline highlight, `↑/↓` jump | Full-bleed editor, inline syntax error banner, Format/Minify, Save & Save As |
| **Text / Code / Log** | Per-line virtualized streaming over 512-line LRU cache; lightweight code & log-level syntax coloring; live `Aa` display sheet | Auto-focused TopAppBar search with inline match highlight, case toggle, exact `Go to Line` | In-place edit within safety cap, IME Format/Minify/Save As, charset switching |
| **Markdown** | Rendered preview (H1–H6, inline styles, links, code copy, blockquotes, nested/task lists, GFM tables) + Source toggle | Source search & `Go to Line` | Full editing & Save / Save As |
| **CSV / TSV** | RFC 4180 table with sticky header, `#` row index, aligned columns, tap-cell full inspector + Source toggle | Source search & `Go to Line` | Full editing & Save / Save As |
| **Hex** | 4 KB paged Offset/Hex/ASCII inspector, sticky column header, adaptive `8B/16B` width toggle | Exact `Jump to Offset` (hex or decimal) | Read-only safe isolation |
| **Image** | Two-phase downsampled decode, EXIF rotation, single-tap immersive toggle, `1x ↔ 2.5x` animated double-tap zoom | Pinch (`1x–6x`) + bounded pan | Background switcher, 90° preview rotate, Share image |
