# Security Policy

## Reporting a Vulnerability

If you find a security issue in FudCast, please report it **privately** before public disclosure so it can be fixed safely.

**Preferred:** Open a [private GitHub security advisory](https://github.com/naborajs/FudCast/security/advisories/new) — end-to-end private and routed directly to the maintainer.

**Alternative:** Email **[msg@naborajs.me](mailto:msg@naborajs.me)**.

Please include:

- A clear description of the vulnerability and potential impact (key leakage, backup exposure, prompt injection, RLS bypass, etc.)
- Minimal steps to reproduce
- Affected component and version (`versionName` in `android/app/build.gradle.kts`, commit SHA, or web path)
- Your name or handle if you would like credit after remediation (optional)

You can expect an initial acknowledgement within **7 days** and triage details as soon as verified.

## Supported Versions

Security fixes land on the `main` branch of [`naborajs/FudCast`](https://github.com/naborajs/FudCast). Because FudCast is built from source and distributed without hosted subscriptions, pull or rebuild from the latest `main` commit for fixes.

## Core Security Architecture

- **HTTPS-only transport:** `android/app/src/main/res/xml/network_security_config.xml` sets `cleartextTrafficPermitted="false"` with system trust anchors. `services/SecureHttpClient.kt` enforces OkHttp `ConnectionSpec.RESTRICTED_TLS` (TLS 1.2/1.3) and verifies RSA ≥ 2048-bit / EC ≥ 256-bit / Ed25519 / Ed448 keys and rejects MD2/MD5/SHA-1 certificate signatures before sending request headers.
- **Encrypted API keys:** BYOK keys (Google Gemini, NVIDIA NIM, optional USDA) live locally inside `EncryptedSharedPreferences` (`fudai_secure_keys.xml`) backed by Android Keystore (AES-256).
- **Backup exclusions:** `backup_rules.xml` and `data_extraction_rules.xml` exclude `body_progress_photos`, `fudcast_body_photos.xml`, `fudcast_ai_quota.xml`, and `fudai_secure_keys.xml` from Android cloud Auto Backup. Keystore-bound files and quota counters are also excluded from device-to-device transfer.
- **No RevenueCat / billing SDK active:** personal and open-source builds keep `revenueCatGoogleApiKey = ""`, disabling hosted billing flows by default.
- **Prompt-injection & output clamping:** `services/ai/PromptSafety.kt` strips control and bidi characters, filters pseudo-XML delimiters (`<system>`, `<user_note>`, etc.), neutralizes common instruction-override phrases, and clamps impossible nutrition values (`0–15,000 kcal`, `0–1,500 g` per entry).
- **Opt-in local progress photos:** disabled by default; written solely inside private app storage (`filesDir/body_progress_photos/`), never copied to the shared gallery, and removed together with their metadata entry on delete.
- **100% local-first (no Supabase / no remote challenge server):** FudCast does not store meals, weights, streaks, or transformation photos on any maintainer-operated database. Optional Google Drive backup (`fudcast-backup.zip`) stays inside the user’s own Drive app folder, is off by default, and excludes API keys and private body progress photos.

## Scope

**In scope:**

- Android client under `android/` (`data/KeyStore.kt`, `data/BodyProgressPhotoRepository.kt`, `services/SecureHttpClient.kt`, `services/ai/AiQuotaTracker.kt`, `services/ai/PromptSafety.kt`, `services/voice/VoiceProviders.kt`, `services/health/HealthConnectManager.kt`, widgets, and backup XML configs)
- Static site and legal disclosures under `web/index.html`, `web/styles.css`, `web/privacy.html`, and `web/terms.html`
- Release signing hygiene (`keystore.properties` and `*.jks` must stay gitignored)

**Out of scope:**

- Vulnerabilities inside third-party providers (Google Gemini, NVIDIA NIM, Open Food Facts, USDA) — report directly to them
- Inaccurate nutrition data returned by public databases or AI models
- Android OS / Health Connect / Jetpack vulnerabilities — report to Google
- Attacks requiring an already unlocked device with physical access
- Exhaustion of a user’s own API key quota

## Safe Harbor

Good-faith security research that avoids accessing other users’ data, avoids service disruption, and gives reasonable time for remediation before public disclosure is welcome.

## Committed Build Tooling (Supply Chain)

`android/gradle/wrapper/gradle-wrapper.jar` is intentionally committed so builds bootstrap reproducibly. Verify unexpected changes against Gradle’s published checksums and keep `distributionSha256Sum` intact in `android/gradle/wrapper/gradle-wrapper.properties`.
