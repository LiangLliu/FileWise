# Design System — Prism Workbench

> Part of the **Design Documentation** ([Product Requirements](product-requirements.md) · [Interaction Spec](interaction-spec.md)).

## 1. Visual Direction & Principles

FileWise adopts **Prism Workbench**, a calm, high-contrast Material 3 aesthetic built specifically for precision technical inspection on Android:

1. **Content First, Chrome Quiet**: 85%+ of every viewer viewport belongs to content. Avoid permanently stacking multiple full-height toolbars above content.
2. **Thumb-Zone Ergonomics**: Orientation and search live in the top bar; frequent mode switching, live reading controls (`Aa`), encoding/line-jump triggers, and the Home `ExtendedFAB` live in the lower thumb zone.
3. **Structural Clarity over Decoration**: Use crisp mineral surfaces, subtle `1dp` structural dividers/indent guides, tabular numerals (`tnum`), and semantic file-type tonal badges—never decorative gradients or cloned card bloat.
4. **Honest Feedback**: Material 3 `SnackbarHost` replaces legacy system `Toast`; removals offer Undo; copy uses direct active verbs in sentence case.

---

## 2. Color Tokens

Android 12+ supports **Material You Dynamic Color** (default ON, user-toggleable in Settings). When Dynamic Color is disabled—or on Android 8–11—FileWise applies the **Prism Workbench** static palette:

### 2.1 Core Surface & Accent Palette

| Token Role | Light Hex | Dark Hex | Usage |
|---|---|---|---|
| `primary` | `#2B4ACB` (Cobalt Ink) | `#A8BDFF` (Ice Cobalt) | Primary CTA, active indicators, JSON keys |
| `onPrimary` | `#FFFFFF` | `#0F2167` | Foreground on primary |
| `primaryContainer` | `#DDE4FF` | `#1C318A` | Active pills, selected chips, FAB container |
| `onPrimaryContainer` | `#0E1F63` | `#DDE4FF` | Foreground on primaryContainer |
| `secondary` | `#4E5A71` (Prism Slate) | `#B6C2D9` | Secondary buttons, muted icons |
| `secondaryContainer` | `#DCE3F2` | `#2B3547` | Tonal action bars, subtle containers |
| `tertiary` | `#00687A` (Precision Teal) | `#74D4EA` | Code accents, technical callouts |
| `surface` | `#F6F8FC` (Mineral Paper) | `#0E1117` (Workbench Slate) | Base screen canvas |
| `surfaceContainerLowest` | `#FFFFFF` | `#0A0D12` | Code editor plane, `FwGroupedCard` containers |
| `surfaceContainerLow` | `#EDF1F7` | `#161B22` | Bottom status strip, modal sheets, code blocks |
| `surfaceContainer` | `#E4E9F2` | `#1D2430` | Input fields, search bar containers |
| `surfaceContainerHigh` | `#DCE2EE` | `#252E3D` | Elevated surfaces, sheets |
| `outlineVariant` | `#CFD6E3` | `#2B3342` | Hairline dividers, tree indent guides, CSV gridlines |
| `error` | `#BA1A1A` | `#FFB4AB` | Syntax errors, security alerts, swipe-delete |

### 2.2 Semantic File-Type Badge Tokens (`FwFileTypeColors`)

Each file category uses a soft tonal container paired with a high-contrast foreground icon/label for instant scanning in Recent Files:

| Category | Extensions / Types | Light Ink / Container | Dark Ink / Container |
|---|---|---|---|
| **JSON** | `.json`, `.jsonc`, `.ndjson`, `.jsonl`, `.geojson` | `#2B4ACB` / `#E3E9FF` | `#A8BDFF` / `#1D2B53` |
| **Code & Script** | `.kt`, `.java`, `.py`, `.js`, `.ts`, `.go`, `.rs`, `.c`, `.cpp`, `.xml`, `.yaml`, `.sql`, `.sh`, `.html`, `.css` | `#0F766E` / `#D6F3EF` | `#5EEAD4` / `#113230` |
| **Markdown** | `.md`, `.markdown`, `.mdown`, `.mkd` | `#1D4ED8` / `#DBEAFE` | `#93C5FD` / `#172B4D` |
| **CSV / TSV** | `.csv`, `.tsv` | `#15803D` / `#DCFCE7` | `#86EFAC` / `#133322` |
| **Text & Log** | `.txt`, `.log`, `.ini`, `.conf`, `.env`, `.properties` | `#475569` / `#E2E8F0` | `#CBD5E1` / `#262F3D` |
| **Image** | `.png`, `.jpg`, `.jpeg`, `.webp`, `.gif`, `.bmp`, `.heic` | `#B45309` / `#FEF3C7` | `#FCD34D` / `#3B280D` |
| **Hex / Binary** | `ViewerType.HEX`, `.bin`, `.apk`, `.zip`, `.pdf` | `#7E22CE` / `#F3E8FF` | `#D8B4FE` / `#2E1A47` |

### 2.3 Syntax & Search Highlight Palette (`FwSyntaxColors`, WCAG AA >= 4.5:1)

| Token | Light | Dark | Role |
|---|---|---|---|
| `keyword` | `#1E40AF` | `#93B4FF` | JSON keys, code keywords, XML tags |
| `string` | `#166534` | `#7EE787` | String literals |
| `number` | `#B91C1C` | `#FFA198` | Numeric literals |
| `boolean` | `#6D28D9` | `#D2A8FF` | `true` / `false`, annotations |
| `nullValue` | `#57606A` | `#8B949E` | `null`, comments |
| `logError` | `#B91C1C` | `#F87171` | `ERROR` / `FATAL` / `EXCEPTION` markers |
| `logWarn` | `#9A3412` | `#FBBF24` | `WARN` / `WARNING` markers |
| `searchMatchBg` / `Fg` | `#FEF08A` / `#111827` | `#614A06` / `#FEF9C3` | All matched substrings |
| `activeMatchBg` / `Fg` | `#F59E0B` / `#111827` | `#F59E0B` / `#111827` | Currently focused search match |

---

## 3. Typography & Code Density

### 3.1 UI Chrome (`FontFamily.Default`)
- **Home Collapsing Title**: `headlineMedium` (`26sp`, SemiBold, `-0.2sp` tracking).
- **Viewer TopBar Title**: `titleMedium` (`16sp`, SemiBold, single-line ellipsis) + `labelSmall` (`11sp`, `onSurfaceVariant`) metadata subtitle.
- **List Rows & Cards**: `titleSmall` (`14sp`, Medium) headline + `bodySmall` (`12sp`, `onSurfaceVariant`) metadata.
- **Section Labels**: `labelLarge` (`13sp`, Medium, sentence case—no ALL-CAPS labels).

### 3.2 Monospace Code & Data Plane (`FontFamily.Monospace`)
- User-configurable `editorFontSizeSp` persisted in DataStore with discrete stops: `11`, `12`, **`13` (default)**, `14`, `16`, `18`.
- `lineHeight = (fontSizeSp * 1.55f).sp`.
- Gutter line numbers and Hex offsets render with `fontFeatureSettings = "tnum"` (tabular numerals) so vertical columns align cleanly.

---

## 4. Shared Design-System Components (`:core:designsystem`)

| Component | Responsibility |
|---|---|
| `FwGroupedCard` | Material 3 rounded (`16dp`) grouped preference/list container with subtle `surfaceContainerLowest`/`Low` fill and hairline inner dividers. |
| `FwFileTypeBadge` | `40dp × 40dp` rounded-square (`12dp`) semantic file-type icon/label badge. |
| `FwStatusStrip` | Compact bottom inspector dock (`surfaceContainerLow` + top `outlineVariant` hairline + `navigationBarsPadding`). |
| `FwDisplayOptionsSheet` | Reusable `ModalBottomSheet` (`Aa`) controlling live font size, wrap lines, line numbers, and optional viewer-specific triggers. |
| `FwErrorScaffold` | Standardized error presentation wrapping `TopAppBar` + refined `FwErrorPanel` with primary & secondary recovery buttons. |
| `FwIcons` | Curated Apache-2.0 Material vector icon set (zero `material-icons-extended` bloat). |
