# Quality Checks & Security Controls

This document records FudCast’s verification gates, transport requirements, and safety controls. Failures must be investigated and fixed—not hidden behind blanket lint baselines.

## Required Checks

Before merging significant changes to `android/`:

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug -PworkoutVectors=none
```

Before releasing signed APKs:

- Confirm `keystore.properties` and `*.jks` remain untracked and gitignored.
- Confirm `revenueCatGoogleApiKey` remains empty (`""`) for personal/open-source BYOK builds unless intentionally changed.
- Verify backup XML exclusions (`backup_rules.xml`, `data_extraction_rules.xml`) and `network_security_config.xml` remain intact.
- Check every internal link and asset path across `web/index.html`, `web/privacy.html`, `web/terms.html`, and `README.md`.

> **Current local verification status:** FudCast’s customized source, documentation, and site updates are staged locally. Running `:app:testDebugUnitTest` and `:app:assembleDebug` requires Android SDK Platform 37 (minor API level 2), Build-Tools, and valid `cmdline-tools` on the local machine.

## HTTPS & TLS Strength Requirements

- **Manifest policy:** `android/app/src/main/res/xml/network_security_config.xml` enforces `cleartextTrafficPermitted="false"` using system trust anchors. User trust anchors are enabled only under `<debug-overrides>`.
- **Client policy:** `services/SecureHttpClient.kt` configures OkHttp with `ConnectionSpec.RESTRICTED_TLS` (TLS 1.2/1.3) and validates certificates after platform trust/hostname checks and **before** request headers or bodies are sent:
  - RSA public keys must be **≥ 2048 bits**.
  - Elliptic-curve keys must be **≥ 256 bits**.
  - Other key algorithms are accepted only if `Ed25519` or `Ed448`.
  - Certificate signatures using `MD2`, `MD5`, or `SHA1` are rejected.

## Local Privacy & Backup Hygiene

- **Encrypted API keys:** stored in `fudai_secure_keys.xml` via `EncryptedSharedPreferences` (AES-256, Android Keystore).
- **Private progress photos:** stored in `filesDir/body_progress_photos/` with preferences in `fudcast_body_photos.xml` (default OFF, never written to shared media storage).
- **Excluded from cloud backup:** both `backup_rules.xml` and `data_extraction_rules.xml` exclude `body_progress_photos`, `fudcast_body_photos.xml`, `fudcast_ai_quota.xml`, and `fudai_secure_keys.xml`.
- **Excluded from device transfer:** `fudai_secure_keys.xml` and `fudcast_ai_quota.xml`.

## AI Safety & Bounds Checks

- **`PromptSafety.kt`:** strips control/bidi characters, replaces pseudo-XML closing/opening tags (`<system>`, `<user_note>`, `<instruction>`, etc.) with `[filtered]`, wraps untrusted food notes in explicit delimiters, scrubs common instruction-override phrases, and caps input length (`1,000` chars for meal notes, `4,000` chars for chat).
- **Nutrition clamping:** AI-returned entry values are clamped to `0–15,000 kcal` and `0–1,500 g` per macro (with `NaN`/`Infinity` mapped to `0.0`) before displaying or saving.
- **Rate-limit resilience:** `AiQuotaTracker.kt` enforces sliding 60-second RPM/TPM windows and per-day RPD counts locally, walking cleanly across `gemini-4-hydrogen` → `gemini-helium` → `gemini-3.5-flash-lite` → `gemini-3.1-flash-lite` → NVIDIA NIM vision/text fallbacks.

## Pure-Local Privacy & Backup

FudCast stores all user data strictly locally on device (zero Supabase or remote challenge server):
- Optional Google Drive backup (`fudcast-backup.zip`) lives exclusively in the user's own Drive app folder, off by default, never uploading API keys or `body_progress_photos/`.
- Local `deleteAllData()` wipes diary, preferences, API keys, transformation photos, and AI quota counters cleanly.
