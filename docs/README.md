# FileWise Documentation

Documentation is split into two focused directories—**Product & UX Design** (`design/`) and **Engineering & Release** (`engineering/`)—while keeping public GitHub Pages files at the root of `docs/`.

```text
docs/
├── README.md                         # Documentation index (this file)
├── index.html                        # GitHub Pages landing page
├── privacy-policy.html               # Public Privacy Policy (Play Console URL — do not move)
├── design/                           # Product requirements, visual system & UX specs
│   ├── product-requirements.md       # Positioning, user scenarios (JTBD), priorities & non-goals
│   ├── design-system.md              # Prism Workbench Material 3 tokens, typography & components
│   └── interaction-spec.md           # UX audit, screen wireframes, navigation & Android UX standards
└── engineering/                      # Architecture, build, security, i18n & release docs
    ├── architecture.md               # Multi-module graph, routing pipeline & processing engines
    ├── build-and-quality.md          # Toolchain, R8 policy, threat model, tests & CI gates
    ├── i18n-and-a11y.md              # Localization rules, BiDi safety, TalkBack & WCAG contrast
    └── release-playbook.md           # Channels, signing, Fastlane metadata & release checklist
```

## Quick Links

### Product & UX Design (`design/`)
- [Product Requirements](design/product-requirements.md) — Target users, prioritized Jobs-to-be-Done, and explicit scope guardrails.
- [Design System (Prism Workbench)](design/design-system.md) — Named color tokens, semantic file-type badges, syntax highlighting palette, typography, and reusable Compose primitives.
- [Interaction & Screen Specification](design/interaction-spec.md) — UX audit, flattened navigation model, ASCII wireframes for every screen, and Android UX compliance matrix.

### Engineering & Operations (`engineering/`)
- [Architecture Specification](engineering/architecture.md) — Module boundaries, SAF lifecycle, dynamic memory limits, SoA JSON engine, and streaming text indexing.
- [Build, Security & Quality](engineering/build-and-quality.md) — Gradle/AGP/Kotlin toolchain, strict dependency policy, 7-vector threat model, and automated verification.
- [Internationalization & Accessibility](engineering/i18n-and-a11y.md) — String key governance, `<plurals>`, BiDi isolation, TalkBack rules, and WCAG AA contrast.
- [Release Playbook](engineering/release-playbook.md) — Google Play / F-Droid / GitHub Releases workflows, signing parameters, Fastlane single source of truth, and pre-release checklist.

### Public Web Pages
- [Landing Page](index.html) (`https://lianglliu.github.io/FileWise/`)
- [Privacy Policy](privacy-policy.html) (`https://lianglliu.github.io/FileWise/privacy-policy.html`)
