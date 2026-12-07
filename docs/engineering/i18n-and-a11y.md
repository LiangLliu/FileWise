# Internationalization & Accessibility (i18n & A11y)

## 1. Localization Architecture

All user-facing strings and plurals are centralized in **`:core:designsystem`**:

* `core/designsystem/src/main/res/values/strings.xml` — English (default fallback)
* `core/designsystem/src/main/res/values-zh-rCN/strings.xml` — Simplified Chinese

### 1.1 Engineering Rules

1. **Single Source of Truth**: Never hardcode user-visible strings in Kotlin or duplicate string XML files across feature modules. Android Lint enforces `HardcodedText` and `MissingTranslation` as build errors.
2. **Android 13+ Per-App Language Support**: Configured via `app/src/main/res/xml/locales_config.xml` and `AppLocalesMetadataHolderService`. `MainActivity` syncs `AppCompatDelegate.getApplicationLocales()` on `ON_RESUME` so changes made in Android System Settings stay consistent with in-app Settings.
3. **Positional Format Specifiers**: Multi-argument format strings must always use explicit positional arguments (`%1$s`, `%2$d`) so translators can reorder clauses naturally.
4. **Quantity Plurals (`<plurals>`)**: Any count-bearing phrase (spaces, lines, matches, characters) must use `<plurals>` resolved via `pluralStringResource(...)` or `UiText.PluralResource`.
5. **ViewModel / Error Resolution (`UiText`)**: Domain and ViewModel layers never hold localized strings or `Context`. Errors (`FwError`) map cleanly to `UiText` in `FwErrorMessages.kt`, resolved inside Composable scope via `stringResource` / `LocalResources.current` (never `LocalContext.current.getString`, which triggers Compose Lint `LocalContextGetResourceValueCall`).

---

## 2. String Key Naming Conventions

Rather than duplicating a static copy of `strings.xml` here (which drifts out of sync), contributors must follow these prefix conventions in `core/designsystem/src/main/res/values*/strings.xml`:

| Prefix | Scope | Examples |
|---|---|---|
| `home_*` | Home screen actions, search, empty & guide tips | `home_open_file`, `home_paste_clipboard` |
| `recent_*` | Recent files section, time buckets, empty state | `recent_title`, `recent_empty_title` |
| `settings_*` | Global settings sections, labels, dialogs, about | `settings_theme`, `settings_language` |
| `formatting_*` | Code/file formatting section headers & rules | `formatting_indent_style`, `formatting_format_on_save` |
| `action_*` | Reusable verbs & content descriptions | `action_search`, `action_save`, `action_save_as`, `action_back` |
| `viewer_*` | Viewer modes, titles, editor/status bar stats | `viewer_mode_tree`, `viewer_empty_file`, `viewer_editor_stats` |
| `search_*` | In-file search hint, counters, scanning state | `search_hint`, `search_match_position`, `search_overflow` |
| `dialog_*` | Confirmation dialog titles & messages | `dialog_unsaved_title`, `dialog_unsaved_body` |
| `toast_*` / `snackbar_*` | Transient feedback & Undo labels | `toast_saved`, `toast_copied`, `toast_save_failed` |
| `err_*` | Structured `FwError` titles & recovery bodies | `err_not_found_title`, `err_json_syntax_body` |
| `threat_desc_*` | Localized explanations for all `ThreatCode` values | `threat_desc_eicar`, `threat_desc_disguised_elf` |

### Copywriting Guidelines
* Use **active, concrete verbs** in sentence case ("Save changes", "Discard", "Open File")—avoid vague labels ("Submit", "OK").
* Keep vocabulary consistent end-to-end: the button label matches the resulting feedback message.
* Errors state plainly what happened and what the user can do next—no apologetic filler.

---

## 3. Bidirectional (BiDi) Text Safety

Dynamic values such as filenames, JSON keys/values, and search queries may contain Right-to-Left (RTL) scripts (Arabic, Hebrew) inside an LTR interface or vice versa.

* **Unicode Directional Isolation**: Wrap every user-supplied filename or dynamic snippet with `String.bidiIsolate()` (`core/designsystem/BiDi.kt`), which encloses text in First Strong Isolate (`\u2068`) and Pop Directional Isolate (`\u2069`).
* **Directional Icon Mirroring**: Back arrows, disclosure chevrons, indentation icons, and return glyphs must use `Icons.AutoMirrored` or `autoMirror = true` in `FwIcons.kt` so they invert properly in RTL locales.

---

## 4. Accessibility (A11y) Standards

### 4.1 Touch Targets
All interactive controls (`IconButton`, chips, list rows, bottom status strip pills, tree disclosure rows) must maintain a minimum touch target of `48dp × 48dp` (`Modifier.heightIn(min = 48.dp)` or Material 3 `minimumInteractiveComponentSize`).

### 4.2 Semantics & TalkBack Navigation
* **Explicit Roles**: Custom clickable or toggleable rows declare semantic `Role` (`Role.Button`, `Role.Switch`, `Role.RadioButton`, `Role.Tab`).
* **Readable File Content**: Never set a container-level `contentDescription` on text, JSON, CSV, or Markdown lists that overwrites or hides child `Text` nodes. TalkBack users must be able to read individual lines and cells directly.
* **Decorative Icons**: Leading icons paired with visible text pass `contentDescription = null` to avoid duplicate announcements; icon-only buttons always supply localized `contentDescription`.

### 4.3 Dynamic Font Scaling
Layouts must remain legible and unclipped up to `200%` system font scale (`fontScale = 2.0`):
* Avoid fixed heights (`Modifier.height(...)`) on text containers; prefer `heightIn(min = ...)` and `wrapContentHeight()`.
* Monospace line-number gutters, CSV column widths, and Hex column widths scale dynamically using `LocalDensity.current.fontScale`.

### 4.4 Color Contrast
All foreground/background pairs—including both Light and Dark **Prism Workbench** static themes and `FwSyntaxColors` (`core/designsystem/theme/SyntaxColors.kt`)—must satisfy **WCAG 2.1 AA** contrast ratios:
* Normal text (`< 18sp` regular / `< 14sp` bold): **>= 4.5 : 1**
* Large text & non-text UI components/icons: **>= 3.0 : 1**
