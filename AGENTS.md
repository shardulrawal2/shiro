# AGENTS.md — Shiro CLI Launcher v11.1.0 (Personal Pro-Only Native Android Build)

## 1. Single Personal Pro Variant Only
- Single default Gradle build variant (`app/src/main/`). Do **NOT** create `productFlavors`, `flavorDimensions`, `app/src/free/`, `app/src/pro/`, `FlavorCapabilities`, or `FlavorCommandRegistrar`.
- `applicationId = "com.shiro.cli"`, `app_name = "Shiro"`.
- Every Pro feature is permanently unlocked for personal use. Do **NOT** build the `pro` upsell command, `SCR-16` (Upsell / Play In-App Review), Play Core Review/Update SDKs, `SignatureVerifier`, or remote crash-upload networking.

## 2. Native Kotlin Tech Stack Lock
- 100% Native Kotlin (JVM 17), Android Gradle Plugin (Kotlin DSL `.gradle.kts` — AGP `8.9.1` with Gradle `8.14`, or AGP `8.7.3` with Gradle `8.11.1`, cleanly on JDK 17+ target).
- AndroidX AppCompat + XML Layouts + ViewBinding + Material Components + `RecyclerView` (`DiffUtil`). **NEVER use Flutter, React Native, or TypeScript.**
- `minSdk = 24`, `compileSdk = 35`, `targetSdk = 35`.
- Binary size target: release APK under 8.0 MB via R8 full-mode shrinking + resource shrinking. Zero ads, zero Firebase/FCM, zero third-party telemetry.
- Core libraries only: AndroidX Core KTX, AppCompat, Material, ConstraintLayout, RecyclerView, DynamicAnimation (`1.1.0`), Room (KSP), WorkManager, Security-Crypto (`EncryptedSharedPreferences`), Biometric, Kotlin Coroutines, `OkHttp 4.x`, `kotlinx.serialization-json`, `com.skydoves:colorpickerview`, `io.noties.markwon:core`, `com.github.yalantis:ucrop`, `org.luaj:luaj-jse`, `com.airbnb.android:lottie:6.7.1`, `nl.dionsegijn:konfetti-xml:2.0.5`, JUnit + Robolectric.

## 3. Mandatory Android & AGP Guardrails (NEVER VIOLATE)
1. Enable `buildFeatures { viewBinding = true; buildConfig = true }` and `testOptions { unitTests.isIncludeAndroidResources = true }` in `app/build.gradle.kts`.
2. Read optional `weatherAPIkey` and `backupPassword` from `local.properties` into `BuildConfig`, safely defaulting to `""` if missing so fresh builds never fail.
3. Maintain root `.gitignore` excluding `local.properties`, `.gradle/`, `**/build/`, and `*.jks`.
4. In `AndroidManifest.xml`, keep `ACTION_MAIN` (`CATEGORY_HOME` + `CATEGORY_DEFAULT` + `CATEGORY_LAUNCHER`) in a **separate** `<intent-filter>` from the `shiro://home` / `yantra://home` (`ACTION_VIEW` + `CATEGORY_BROWSABLE`) deep link so Android `ROLE_HOME` registration succeeds. Add `tools:ignore="ProtectedPermissions"` on `PACKAGE_USAGE_STATS`.
5. Bundle genuine `SourceCodePro-Regular.ttf` in `app/src/main/res/font/source_code_pro.ttf` (never create a dummy/empty font file) and populate `font_certs.xml` with official Google Play Services font provider certs.
6. In `res/xml/network_security_config.xml`, enforce TLS 1.2+ globally (`cleartextTrafficPermitted="false"`) and allow cleartext ONLY for valid `<domain>` entries (`localhost`, `127.0.0.1`, `10.0.2.2`) — NEVER put invalid CIDR ranges or wildcards like `192.168.*` in `<domain>`.
7. Security baseline: `android:allowBackup="false"`, `FLAG_IMMUTABLE` on all `PendingIntent`s, `RECEIVER_NOT_EXPORTED` on all dynamic `BroadcastReceiver`s, `Pattern.quote()` on every live suggestion regex, pure recursive-descent `calc` parser (no `ScriptEngine`/`Runtime.exec`/`WebView.eval`), sandboxed Lua VM (no `luajava`/`os.execute`/`io`/`package.loadlib`), and Android Keystore `EncryptedSharedPreferences` for BYOK AI API keys.

## 4. Zero-Stub Policy & Audit Gate
- Never leave `TODO`, `FIXME`, `NotImplementedError`, empty `when` branches, placeholder UI strings, or skipped tests. Every command and screen in scope must be fully implemented and tested.
- After completing every phase, run its Gradle verification commands AND execute every check in `.agents/skills/android-auditor/SKILL.md`, fixing all findings before advancing.

## 5. Roadmap Note
- Queued for Bonus Phase 9 (after Phase 8 passes): Shiro-themed Easter eggs, hidden interactive CLI mini-games, and secret terminal modes.
