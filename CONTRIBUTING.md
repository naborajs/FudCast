# Contributing to FudCast

Thanks for checking out FudCast! This is a local-first, open-source Android nutrition and fitness tracker maintained by **Naboraj Sarkar (Nishant)** and built on the MIT-licensed [`apoorvdarshan/fud-ai`](https://github.com/apoorvdarshan/fud-ai) base.

Bug reports, tight PRs, UI polish, and security fixes are all welcome.

## Repository Layout

- `android/` — primary active app (Kotlin + Jetpack Compose, Android 8.0 / API 26+)
- `web/` — static landing page, Privacy Policy, and Terms of Use (plain HTML/CSS, zero JS framework)
- `supabase/` — optional isolated `fudcast` Postgres schema & RLS migration (off by default)
- `docs/assets/` — FudCast documentation artwork used by `README.md`
- `ios/` — inherited upstream SwiftUI codebase (kept for upstream reference/compatibility; active FudCast customization focuses on Android)

## Getting Started (Android)

1. Fork [`naborajs/FudCast`](https://github.com/naborajs/FudCast) and clone your fork.
2. Open `android/` in **Android Studio** (Narwhal or newer) with **JDK 17**.
3. Ensure Android SDK Platform matching `compileSdk = 37` (minor API level 2) and `targetSdk = 36` is installed.
4. Build and run unit tests:

```bash
cd android
./gradlew :app:testDebugUnitTest -PworkoutVectors=none
./gradlew :app:assembleDebug
```

Install the debug build side-by-side (`com.naborajs.fudcast.debug`):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.naborajs.fudcast.debug/com.apoorvdarshan.calorietracker.MainActivity
```

## First-Run AI Setup

FudCast defaults to **BYOK-only** with RevenueCat disabled (`revenueCatGoogleApiKey = ""`):

1. Open **Settings → AI Models** in the app.
2. Paste your own **Google Gemini** key (for photo analysis, fallback Flash-Lite tiers, and `gemini-4-live` voice) and/or **NVIDIA NIM** key (`nvapi-...` for Coach chat and vision fallback).
3. Keep API keys strictly local inside `EncryptedSharedPreferences`—never commit keys, `local.properties`, `keystore.properties`, or `*.jks` files.

## Android Code Conventions

- **Jetpack Compose** with manual DI via `AppContainer` — no Hilt.
- **State flow:** `*ViewModel` exposes `StateFlow<UiState>`, collected in Compose; repositories expose `Flow<T>`.
- **Resources:** every user-facing string lives in `android/app/src/main/res/values/strings.xml`. Enums expose `@get:StringRes val displayNameRes: Int`.
- **AI routing:** `AIProvider.fudCastProviders` exposes `GEMINI` and `NVIDIA`. Route calls through `AiQuotaTracker` and sanitize untrusted notes/labels through `PromptSafety`.
- **Local privacy:** keep opt-in body progress photos inside `filesDir/body_progress_photos/` (default OFF) and preserve exclusions in `backup_rules.xml` and `data_extraction_rules.xml`.
- **Network safety:** keep `cleartextTrafficPermitted="false"` in `network_security_config.xml` and reuse `SecureHttpClient` for HTTPS requests.
- **Namespace:** keep `applicationId = "com.naborajs.fudcast"` while preserving the Kotlin `namespace = "com.apoorvdarshan.calorietracker"` for clean imports and upstream diffing.

## Web Pages & Docs

To preview the static site locally:

```bash
cd web
npx serve -l 8000
```

Keep `web/index.html`, `web/privacy.html`, `web/terms.html`, and `web/styles.css` lightweight, framework-free, accessible, and accurate to the app’s actual runtime behavior. Always verify relative asset paths (`assets/fudcast/*` and `docs/assets/*`) resolve cleanly before opening a PR.

## Pull Requests

1. Branch from `main` and keep changes focused on one clear goal.
2. Add or update unit tests when changing AI routing, quota limits, prompt safety, or data persistence.
3. Describe **why** the change matters, which checks you ran, and any environment limits (for example, missing SDK components or untested physical hardware).
4. Never remove or alter copyright notices in `LICENSE` or `THIRD_PARTY_NOTICES.md`.

## Reporting Issues & Contact

- **Bugs & ideas:** [github.com/naborajs/FudCast/issues](https://github.com/naborajs/FudCast/issues)
- **Security issues:** [private vulnerability reporting](https://github.com/naborajs/FudCast/security/advisories/new) — do not file public issues for vulnerabilities.
- **Direct contact:** [msg@naborajs.me](mailto:msg@naborajs.me)

## License

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
