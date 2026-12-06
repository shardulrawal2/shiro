---
name: android-auditor
description: Strict Android architecture, security, and completeness auditor run after every Yantra CLI Launcher phase
---

# Android Auditor Checklist

Run this complete 5-point audit after completing EVERY phase before advancing to the next phase. If any check fails, record exact `file:line` violations and fix every issue immediately.

## 1. Stub & Dead-Code Scan
- Search `app/src/` recursively for `TODO`, `FIXME`, `NotImplementedError`, `TODO(`, `UnsupportedOperationException("stub")`, empty `when` branches, or mocked/hardcoded dummy returns in production source code.
- **Pass criteria:** Zero occurrences in `app/src/main/` and zero `@Ignore` / skipped tests in `app/src/test/`.

## 2. Pro-Only Cleanliness Check
- Inspect `app/build.gradle.kts`, `app/src/`, and `settings.gradle.kts`:
  - Confirm zero `productFlavors` or `flavorDimensions`.
  - Confirm `app/src/free/` and `app/src/pro/` do not exist.
  - Confirm zero Play Core In-App Review / In-App Update dependencies or `com.coderGtm.yantra.pro` upsell / `SCR-16` / `SignatureVerifier` classes.
  - Confirm `applicationId == "com.shiro.cli"` and `app_name == "Shiro"`.

## 3. Manifest & Resource Verification
- Inspect `app/src/main/AndroidManifest.xml`:
  - Confirm `ACTION_MAIN` (`CATEGORY_HOME`, `CATEGORY_DEFAULT`, `CATEGORY_LAUNCHER`) and `shiro://home` / `yantra://home` (`ACTION_VIEW`, `CATEGORY_BROWSABLE`) reside in **separate** `<intent-filter>` blocks.
  - Confirm `android:allowBackup="false"` and `tools:ignore="ProtectedPermissions"` on `PACKAGE_USAGE_STATS`.
- Inspect `app/src/main/res/font/source_code_pro.ttf`:
  - Confirm the file is non-empty and its first 4 bytes are valid TrueType/OpenType magic (`00 01 00 00` or `OTTO`).
- Inspect `app/src/main/res/values/font_certs.xml`:
  - Confirm valid official Google Play Services font provider cert arrays are present.
- Inspect `app/src/main/res/xml/network_security_config.xml`:
  - Confirm `<base-config cleartextTrafficPermitted="false">` and only valid literal `<domain>` entries (`localhost`, `127.0.0.1`, `10.0.2.2`) with zero CIDR masks or wildcards (`*`, `/`).

## 4. Security & Edge-Case Audit
- Inspect implemented phases for mandatory controls:
  - **All phases:** `android:allowBackup="false"`, zero hardcoded secrets in source.
  - **Phase 2+:** `Pattern.quote()` wrapping all live query strings before `Regex(...)`.
  - **Phase 3+:** IME buffer clear order on submit (`editableText.clear()`, `BaseInputConnection.removeComposingSpans`, `InputMethodManager.restartInput`), 24 dp edge-exclusion on left/right swipes, `overrideLastWord` non-duplication.
  - **Phase 4+:** Pure recursive-descent `calc` (no `ScriptEngine`, `Runtime.exec`, `WebView.evaluateJavascript`), `PendingIntent.FLAG_IMMUTABLE`, `RECEIVER_NOT_EXPORTED`.
  - **Phase 6+:** `EncryptedSharedPreferences` for `aiApiKey`, DeepSeek `reasoning_content` null fallback, `AtomicBoolean` single-run `init` guard, Lua VM stripping `luajava`/`os.execute`/`io`/`package.loadlib` with timeout + instruction cap.
  - **Phase 7+:** AES-256-GCM + PBKDF2 `.yantrabak` validation prior to atomic `runInTransaction {}`, local-only `pending_crash.json` with zero PII/args.

## 5. Build & Test Gate
- Execute `.\gradlew.bat :app:assembleDebug` and `.\gradlew.bat :app:testDebugUnitTest` (plus `:app:lintDebug` and `:app:assembleRelease` in Phase 8).
- Confirm exit code `0`, zero compilation errors, and zero skipped/ignored unit tests.
