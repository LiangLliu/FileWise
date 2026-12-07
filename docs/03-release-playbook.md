# Release Playbook

## 1. Distribution Channels

| Channel | Format | Signing | Requirements |
|---|---|---|---|
| **Google Play** | Android App Bundle (`.aab`) | Play App Signing | Data Safety form (Zero Data Collection), Privacy Policy URL |
| **F-Droid / IzzyOnDroid** | Source Build / APK | F-Droid Key / Self-Signed | 100% open-source dependencies, Apache 2.0 license, Fastlane metadata |
| **GitHub Releases** | Standalone APK (`.apk`) | Release Keystore | Automated GitHub Actions release workflow with SHA-256 checksums |

---

## 2. Keystore & Signing Management

1. **Key Generation**:
   ```bash
   keytool -genkeypair -v -keystore release.jks -alias filewise \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. **Security Practices**:
   * `*.jks` and `keystore.properties` are strictly excluded in `.gitignore`.
   * CI builds inject the release keystore via repository secrets (`KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, `KEYSTORE_PASSWORD`).
   * Backups are archived in encrypted offline physical storage and a team password vault.

---

## 3. Store Metadata & ASO

### 3.1 Titles and Descriptions

#### English (`en-US`)

* **Title** (<= 30 chars): `FileWise: JSON & Text Viewer`
* **Short Description** (<= 80 chars): `Fast, offline JSON, log and code viewer. Tree view, syntax highlight, no ads.`
* **Full Description**:
  ```markdown
  FileWise is a fast, 100% offline file viewer and editor for Android.

  Open text files, developer code, logs, and structured data instantly from file managers, messaging apps, email attachments, or the clipboard.

  KEY CAPABILITIES:
  • JSON: Interactive collapsible tree view, syntax highlighting, formatting, minifying, and syntax error indicators.
  • Code & Scripts: Support for Kotlin, Java, Python, Go, Rust, C/C++, JavaScript, TypeScript, XML, YAML, HTML, Shell, and Markdown.
  • Structured Data: Dedicated Table View for CSV/TSV, and formatted Preview Mode for Markdown.
  • Large Files & Logs: Streams files up to 50MB+ smoothly with sparse indexing, multi-encoding detection (UTF-8, GB18030, Big5, Shift_JIS, UTF-16), and instant full-text search.
  • Images & Hex: Pinch-to-zoom image viewer, and 4KB-paged Hex inspector for unknown binaries.
  • Security Scanning: Pre-execution checks block dangerous executables and scripts.
  • Editing & Saving: Edit files within memory limits and save in place or export via Storage Access Framework (SAF).

  PRIVACY GUARANTEE:
  • Zero Network Permissions: No INTERNET permission in the manifest. Files never leave your device.
  • No Tracking: No analytics, tracking SDKs, or advertisements.
  • Open Source: Licensed under Apache 2.0.
  ```

#### Simplified Chinese (`zh-CN`)

* **应用名称**（<= 30 字符）：`FileWise: JSON 与文本查看器`
* **简短说明**（<= 80 字符）：`秒开 JSON、日志与代码文件。树形折叠、语法高亮、零广告、完全离线。`
* **完整说明**：
  ```markdown
  FileWise 是一款轻量、快速且 100% 离线的 Android 文件查看与编辑工具。

  支持从系统文件管理器、微信/QQ 等聊天软件、邮件附件直接打开，或从剪贴板一键粘贴解析。

  核心功能：
  • JSON 专家视图：交互式树形层级折叠展开、语法高亮、格式化与压缩、精确定位语法错误行列。
  • 开发者代码与脚本：全面支持 Kotlin、Java、Python、Go、Rust、C/C++、JavaScript、TypeScript、XML、YAML、HTML、Shell 等常见格式。
  • 结构化数据呈现：CSV/TSV 支持专用表格视图与横向滚动；Markdown 具备排版渲染预览模式。
  • 大文件与日志流式解析：稀疏行索引流畅支撑 50MB+ 超大日志文件；多编码自动识别（UTF-8、GB18030、Big5、Shift_JIS、UTF-16）；支持后台全文高亮搜索。
  • 图片与 Hex 检查：支持双指缩放拖拽查看图片；提供 4KB 分页的十六进制（Hex）底层检查视图。
  • 离线威胁扫描：打开前自动校验可执行文件（ELF、DEX、APK、PE）及高危恶意脚本特征，有效防护系统安全。
  • 编辑与另存为：支持在内存安全阈值内进行文本编辑，支持原文件保存及 SAF「另存为」新文件。

  隐私与安全保障：
  • 物理零网络：安装清单中显式剔除网络权限，任何数据均 100% 仅在本地运算。
  • 纯净无广告：不包含任何统计埋点、广告组件或追踪 SDK。
  • 自由开源：基于 Apache License 2.0 协议开源。
  ```

---

## 4. Pre-Release Verification Checklist

Execute these checks prior to tagging a release:

- [ ] **1. Clean Test Suite**: `./gradlew test` passes 100% across all modules.
- [ ] **2. Static Analysis**: `./gradlew lintDebug` finishes with 0 errors.
- [ ] **3. Release Build Verification**:
  ```bash
  ./gradlew assembleRelease
  ```
  Ensure R8 optimization succeeds, `mapping.txt` is produced, and the unsigned APK size is ~2.1 MB.
- [ ] **4. Permission Audit**:
  ```bash
  aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
  ```
  Verify `android.permission.INTERNET` and `ACCESS_NETWORK_STATE` are absent.
- [ ] **5. File Intent Routing**:
  Verify opening files from external apps (e.g., file manager):
  * `.json`: Opens in JSON Viewer.
  * `.csv`: Opens with Table View toggle available.
  * `.md`: Opens with Preview Mode toggle available.
  * `.log` / `.txt`: Opens in Streaming Text Viewer.
  * `.png` / `.jpg`: Opens in Image Viewer.
  * Disguised executables (ELF / DEX / PE / Mach-O / Class / ZIP renamed to `.txt`/`.json`): Blocked with threat dialog, offering safe Hex mode; legitimate `.apk` / `.bin` open directly in read-only Hex mode.
- [ ] **6. Edge-Case Resilience**:
  * 0-byte file displays "File is empty" state gracefully.
  * 50MB+ text file scrolls smoothly without ANR or OOM.
  * Highly nested JSON (512+ levels) triggers depth fuse without crashing.
- [ ] **7. Editing & Save As**:
  * In-place save succeeds on writable URIs.
  * "Save As" prompts SAF system picker and creates valid destination file.
- [ ] **8. Data Safety & Privacy Policy**:
  * Google Play Console Data Safety form marked as "No data collected".
  * Hosted Privacy Policy (`https://lianglliu.github.io/FileWise/privacy-policy.html`) returns HTTP 200.

---

## 5. Rollout Strategy

1. **Internal Track / Canary**: Distribute to internal testers; verify on physical Android 8.0, 12.0, 14.0, and 15+ devices.
2. **Staged Rollout**:
   * Day 1: 20% rollout; monitor Google Play Android Vitals for unexpected crashes.
   * Day 3: 50% rollout if crash rate < 0.1% and ANR rate < 0.05%.
   * Day 5: 100% full release.
