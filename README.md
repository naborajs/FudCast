<div align="center">
  <h1>FudCast</h1>
  <p><strong>No subscription walls. No cloud lock-in. Just calm, accurate meal logging on Android.</strong></p>
  <p>
    <a href="https://github.com/naborajs/FudCast/releases"><img alt="Latest Release" src="https://img.shields.io/github/v/release/naborajs/FudCast?label=release&color=1c1c1c"></a>
    <a href="https://github.com/naborajs/FudCast/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/naborajs/FudCast/total?color=0055ff"></a>
    <a href="https://github.com/naborajs/FudCast/stargazers"><img alt="Stars" src="https://img.shields.io/github/stars/naborajs/FudCast?color=ff6400"></a>
    <a href="LICENSE"><img alt="License" src="https://img.shields.io/github/license/naborajs/FudCast?color=1c1c1c"></a>
  </p>
  <p>Open-source, local-first nutrition & fitness tracker powered by your own <strong>Google Gemini</strong> and <strong>NVIDIA NIM</strong> API keys.</p>
  <p>
    <a href="https://github.com/naborajs/FudCast">Repository</a> ·
    <a href="https://github.com/naborajs/FudCast/issues">Issues</a> ·
    <a href="web/privacy.html">Privacy Policy</a> ·
    <a href="SECURITY.md">Security</a> ·
    <a href="mailto:msg@naborajs.me">msg@naborajs.me</a>
  </p>
</div>

![FudCast overhead workspace with stone bowl and minimalist Android phone](docs/assets/fudcast-hero.jpg)

---

## Why I built FudCast

Most calorie trackers feel the same. You open the app after lunch, hit a subscription popup, dig through cluttered food databases, and hand over your weight logs and body photos to someone else’s cloud.

**FudCast** flips that around. It keeps a quiet monochrome interface inspired by Sana’s light-and-ink clarity, stays strictly local-first on your phone, and lets you plug in your own free-tier **Google Gemini** and **NVIDIA NIM** keys directly—with zero paywalls, zero ads, and automatic fallback when a rate limit hits.

> **Upstream credit:** FudCast is a customized open-source fork built on the MIT-licensed [`apoorvdarshan/fud-ai`](https://github.com/apoorvdarshan/fud-ai) codebase by Apoorv Darshan. The original MIT copyright notice is preserved in [`LICENSE`](LICENSE).

---

## What it looks like

| Photo Scan | Live Voice |
| :---: | :---: |
| ![FudCast angled titanium phone scanning a meal](docs/assets/fudcast-scan.jpg) | ![FudCast refractive voice orb for live conversational meal logging](docs/assets/fudcast-voice.jpg) |
| Snap up to 10 photos, scan nutrition labels, or read barcodes via Open Food Facts and optional USDA lookup. | Natural two-way voice logging directly over your Gemini key with `gemini-4-live` and continuous camera frames. |

| Progress & Streaks | Local-First Privacy |
| :---: | :---: |
| ![FudCast frosted glass curves representing trends and streaks](docs/assets/fudcast-progress.jpg) | ![FudCast frosted glass vault cube symbolizing private local storage](docs/assets/fudcast-privacy.jpg) |
| Daily streak badge with morning grace, macro curves, water/fasting trackers, and weight forecasting. | Meals, keys, and opt-in weekly body progress photos stay inside private storage—excluded from Android Auto Backup. |

---

## Highlights

- **Calm monochrome UI** — warm paper `#f5f5f4` light mode, pure `#000000` dark mode, restrained `#0055ff` and `#ff6400` micro-accents, tabular numerals, and frosted liquid-glass surfaces.
- **Pure BYOK, no subscriptions** — RevenueCat billing defaults to disabled (`revenueCatGoogleApiKey = ""`). API keys live inside `EncryptedSharedPreferences` backed by Android Keystore (AES-256).
- **Gemini + NVIDIA exclusive routing** — built-in per-model rate-limit tracker (`AiQuotaTracker.kt`) monitors sliding 60-second RPM/TPM windows and daily RPD caps locally, stepping automatically to the next model on exhaustion or HTTP 429.
- **Home streak badge** — clean pill tracking consecutive logged days with morning grace so your streak doesn’t vanish before breakfast.
- **Opt-in local weekly body progress photos** — strictly **OFF by default**, saved only to private internal storage (`filesDir/body_progress_photos/`) with optional weight snapshot and note. Never uploaded and never copied into your shared gallery.
- **Multi-modal logging & fitness** — camera (single/multi-photo), gallery import, Open Food Facts barcode scanning (+ optional USDA key), live voice, text entry, Saved Meals, water/fasting logs, adaptive targets, and Health Connect sync.

---

## AI Routing: Google Gemini & NVIDIA NIM

FudCast sends food photos, notes, and Coach prompts directly from your phone over HTTPS to the provider you configure in **Settings → AI Models**.

| Role | Provider | Model ID | Local Tracker Defaults |
| --- | --- | --- | --- |
| **Live Voice** | Google Gemini | `gemini-4-live` (fallback: `gemini-3.8-live`) | Direct 16 kHz PCM speech-to-speech |
| **Primary Vision** | Google Gemini | `gemini-4-hydrogen` | `5 RPM · 50K TPM · 20 RPD` |
| **Primary Vision** | Google Gemini | `gemini-helium` | `5 RPM · 50K TPM · 20 RPD` |
| **High-Volume Vision** | Google Gemini | `gemini-3.5-flash-lite` | `500 RPD` |
| **High-Volume Vision** | Google Gemini | `gemini-3.1-flash-lite` | `500 RPD` |
| **Vision Fallback** | NVIDIA NIM | `nvidia/nemotron-3.5-super-vl-120b-a12b` | Unlimited in local tracker |
| **Vision Fallback** | NVIDIA NIM | `meta/llama-4-scout-17b-16e-instruct` | Unlimited in local tracker |
| **Chat & Coach Primary** | NVIDIA NIM | `nvidia/nemotron-3-ultra-550b-a55b` | Unlimited in local tracker |

- Endpoints:
  - Google Gemini: `https://generativelanguage.googleapis.com/v1beta`
  - NVIDIA NIM: `https://integrate.api.nvidia.com/v1`
- Check your account’s current limits and model availability directly in [Google AI Studio](https://aistudio.google.com/apikey) and your NVIDIA developer console—free-tier quotas can change by region or account.

---

## Privacy & Security

- **HTTPS-only transport** — `network_security_config.xml` sets `cleartextTrafficPermitted="false"`. `SecureHttpClient.kt` enforces OkHttp `RESTRICTED_TLS` (TLS 1.2/1.3) and rejects weak certificate keys/hashes before sending request headers.
- **Auto Backup exclusions** — `backup_rules.xml` and `data_extraction_rules.xml` exclude `body_progress_photos`, `fudcast_body_photos.xml`, `fudcast_ai_quota.xml`, and `fudai_secure_keys.xml` from Android cloud backup.
- **Prompt-injection & bounds safety** — `PromptSafety.kt` strips control/bidi characters, wraps untrusted food notes and OCR text in XML boundaries, filters instruction-override phrases, and clamps impossible outputs (`0–15,000 kcal`, `0–1,500 g` per entry).
- **100% local-first (no Supabase or cloud DB)** — meals, weights, streaks, goals, Focus milestones, and opt-in transformation photos stay strictly on your Android device. Optional user-owned **Google Drive backup** (`fudcast-backup.zip`) is off by default and never uploads API keys or private transformation photos. See [`docs/notifications-plan.md`](docs/notifications-plan.md) for local reminders.

See [`web/privacy.html`](web/privacy.html) and [`SECURITY.md`](SECURITY.md) for full details.

---

## Build & Run (Android)

### Prerequisites

- **Android Studio** (Narwhal or newer recommended)
- **JDK 17**
- Android SDK matching `compileSdk = 37` (minor API level 2), `targetSdk = 36`, `minSdk = 26`

### CLI Build

```bash
git clone https://github.com/naborajs/FudCast.git
cd FudCast/android

# Debug APK (installs as com.naborajs.fudcast.debug)
./gradlew :app:assembleDebug

# Unit tests (fast manifest-only workout vectors)
./gradlew :app:testDebugUnitTest -PworkoutVectors=none
```

Install over ADB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.naborajs.fudcast.debug/com.apoorvdarshan.calorietracker.MainActivity
```

> **Package ID vs. Kotlin namespace:** `applicationId` is `com.naborajs.fudcast` (`com.naborajs.fudcast.debug` in debug builds). The internal Kotlin `namespace` stays `com.apoorvdarshan.calorietracker` to keep upstream diffing and imports clean.

### First Run & Onboarding

FudCast's first-time setup is built to stay fast, flexible, and private:

- **Metric (`kg / cm`) & Imperial (`lbs / ft`) anywhere** — defaults to metric for India and metric locales, with a clear one-tap toggle on height/weight, target weight, and pace steps. No forced country prompt during signup.
- **Body fat % — manual or AI photo estimate** — upload a well-lit, clothed photo in memory only (never saved to disk) for an approximate estimate, or skip and use the standard formula. Explicit or nudity images are strictly declined with a clear safety notice.
- **Custom activity & goal matching** — pick a preset, or describe your weekly routine and goal in plain English to have FudCast match the right category and pace (uses your configured Gemini/NVIDIA key, with an instant local fallback when offline or before pasting a key).
- **Custom local reminder times** — toggle meal/streak, daily summary, weight check-in, and body fat check-in reminders and pick the exact times you usually log. Granted reminders schedule immediately on-device when setup completes.
- **Health Connect (optional)** — syncs nutrition, weight, body measurements, and steps when available on your device.
- **Bring Your Own Key (BYOK)** — paste your Google Gemini key (`aistudio.google.com/apikey`) and/or NVIDIA NIM key (`build.nvidia.com/explore/discover`) right in onboarding or anytime under **Settings → AI Models**.
- **Optional progress photos** — turn on **Body Progress Photos** inside **Settings → Personal Info → Body Measurements** (off by default, stored privately on-device).

> **Distribution:** FudCast is currently open-source (MIT, free BYOK, zero subscriptions). See [`docs/notifications-plan.md`](docs/notifications-plan.md) for upcoming reminder refinements.

---

## License & Attribution

- **License:** MIT — see [`LICENSE`](LICENSE).
- **Upstream base:** [`apoorvdarshan/fud-ai`](https://github.com/apoorvdarshan/fud-ai) (Copyright (c) 2026 Apoorv Darshan).
- **Third-party notices:** [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`ASSET_CREDITS.md`](ASSET_CREDITS.md).
- **Maintainer:** Naboraj Sarkar (Nishant) — [msg@naborajs.me](mailto:msg@naborajs.me) · [github.com/naborajs/FudCast](https://github.com/naborajs/FudCast) · [Issues](https://github.com/naborajs/FudCast/issues)
