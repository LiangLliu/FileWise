# Release Playbook

## 1. Distribution Channels

| Channel | Artifact | Signing | Requirements |
|---|---|---|---|
| **Google Play** | Android App Bundle (`.aab`) + `mapping.txt` | Play App Signing (upload key) | Data Safety form ("No data collected"), live Privacy Policy URL (`https://lianglliu.github.io/FileWise/privacy-policy.html`) |
| **F-Droid / IzzyOnDroid** | Source Build / APK | F-Droid Key / Self-Signed | 100% open-source dependencies, Apache 2.0 license, Fastlane metadata |
| **GitHub Releases** | Signed APK (`.apk`) + SHA-256 checksums | Release Keystore | Automated via `.github/workflows/release.yml` on tag `v*.*.*` |

---

## 2. Signing & Version Management

### 2.1 Keystore Hygiene
* Generate an RSA 4096 upload/release keystore (never commit `*.jks`, `*.keystore`, or `keystore.properties` — all are excluded by `.gitignore`):
  ```bash
  keytool -genkeypair -v -keystore release.jks -alias filewise \
    -keyalg RSA -keysize 4096 -validity 10000
  ```
* CI injects signing secrets via GitHub Actions repository secrets:
  * `KEYSTORE_BASE64`
  * `KEYSTORE_PASSWORD`
  * `KEY_ALIAS`
  * `KEY_PASSWORD`
* Keep encrypted offline backups of the keystore and passwords.

### 2.2 Parameterized Release Builds
`app/build.gradle.kts` supports explicit version and strict-signing Gradle properties so release builds never silently fall back to unsigned artifacts:

```bash
./gradlew bundleRelease assembleRelease \
  -Pfilewise.versionCode=2 \
  -Pfilewise.versionName=1.0.1 \
  -Pfilewise.requireSigning=true
```

Tagging a release (`git tag v1.0.1 && git push origin v1.0.1`) automatically triggers `.github/workflows/release.yml`, which runs unit tests and Android Lint, builds signed APK & AAB, archives `mapping.txt`, and attaches artifacts + SHA-256 checksums to the GitHub Release.

---

## 3. Store Metadata & ASO (Single Source of Truth)

All Play Store and F-Droid localized titles, descriptions, icons, and graphics live exclusively under `fastlane/metadata/android/` to prevent copy drift:

* **English (`en-US`)**: `fastlane/metadata/android/en-US/`
  * `title.txt` (<= 30 chars): `FileWise: JSON & Text Viewer`
  * `short_description.txt` (<= 80 chars)
  * `full_description.txt`
  * `images/icon.png`, `images/featureGraphic.png`
* **Simplified Chinese (`zh-CN`)**: `fastlane/metadata/android/zh-CN/`
  * `title.txt` (<= 30 chars): `FileWise: JSON 与文本查看器`
  * `short_description.txt` (<= 80 chars)
  * `full_description.txt`
  * `images/icon.png`, `images/featureGraphic.png`

> Whenever user-facing capabilities change significantly, update `fastlane/metadata/android/{en-US,zh-CN}/` and `docs/privacy-policy.html` together before cutting a release.

---

## 4. Pre-Release Verification Checklist

Run every item prior to tagging or uploading to Play Console:

- [ ] **1. Full Automated Verification**:
  ```bash
  ./gradlew test --rerun-tasks lintDebug assembleDebug bundleRelease --console=plain
  ```
  Confirm 100% unit test pass rate, 0 Lint errors/warnings across all modules, and 0 Kotlin compiler warnings.
- [ ] **2. Artifact & Mapping Check**:
  * Signed `app/build/outputs/bundle/release/app-release.aab` produced.
  * R8 deobfuscation file `app/build/outputs/mapping/release/mapping.txt` archived / uploaded to Play Console.
- [ ] **3. Zero-Permission Audit**:
  ```bash
  aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
  ```
  Verify `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are absent.
- [ ] **4. External Intent Smoke Test (Physical Device)**:
  * `.json`: Opens in JSON Viewer (tree & raw view, search, edit, format/minify).
  * `.csv` / `.tsv`: Opens with Table View + raw text toggle.
  * `.md`: Opens with Markdown Preview + raw text toggle.
  * `.log` / `.txt` (including 50 MB+): Streams smoothly, search & charset switch work without ANR/OOM.
  * `.png` / `.jpg` / `.webp`: Opens in Image Viewer with EXIF orientation & smooth zoom.
  * Disguised executables (e.g., ELF/APK renamed to `.txt`): Blocked by security panel with safe read-only Hex option; regular `.bin`/`.apk` open directly in Hex mode.
- [ ] **5. Editing & SAF Save As**:
  * Writable URI saves in place without losing unsaved edits on error.
  * Read-only URI or clipboard content saves via SAF `ACTION_CREATE_DOCUMENT` and appears in Recent Files.
- [ ] **6. Edge-Case Resilience**:
  * 0-byte file shows clean empty state.
  * `> 512`-level JSON triggers `JsonTooDeep` with 1-tap plain-text fallback.
  * 200% system font scale and Dark/Light themes render cleanly with zero clipping.
- [ ] **7. Play Console & Privacy Policy**:
  * `https://lianglliu.github.io/FileWise/privacy-policy.html` returns HTTP 200.
  * Data Safety form declares "No data collected / No data shared".

---

## 5. Rollout Strategy

1. **Internal Testing**: Verify on physical Android 8.0, 12, 14, and 15+ devices (including light/dark theme, Chinese/English per-app language, and external file managers / chat apps).
2. **Closed Testing** (for personal developer accounts: satisfy Google Play 12+ opted-in testers for 14 continuous days requirement).
3. **Production Staged Rollout**:
   * Day 1: 20% rollout — monitor Android Vitals.
   * Day 3: 50% rollout if crash rate `< 0.1%` and ANR rate `< 0.05%`.
   * Day 5: 100% full release.
