# FudCast Notifications Plan (100% Local)

FudCast runs all reminders **locally on the Android device** via `AlarmManager` / `WorkManager` and `NotificationService.kt` — **no push server, no Firebase Cloud Messaging, no Supabase, and no remote tracking.**

## Active Local Channels

| Channel ID | Name | Purpose | Default State |
| :--- | :--- | :--- | :--- |
| `streak` | Streak Saver | Gentle evening nudge (e.g. 7:00 PM) only if nothing has been logged today and the user has an active streak | Opt-in (asked in onboarding / Settings) |
| `daily` | Meal Reminders | Customizable Breakfast, Lunch, and Dinner reminders aligned to `MealSchedule` | Opt-in |
| `weight_log` | Weigh-in Reminder | Optional morning check-in (e.g. 8:00 AM) to keep weight trend accurate | Opt-in |
| `body_fat_log` | Body Fat Reminder | Occasional reminder when tracking body fat % | Off by default |
| `weight_goal` | Goal Reached Alert | Fires once when logged weight reaches target weight | On when notifications enabled |
| `water` | Hydration Reminder | Local repeating schedule (once daily or every 1–4 hrs between chosen hours) | Off by default (enabled with Water Tracking) |
| `app_update` | App Updates | One-shot local update check notice (de-duped per version) | Optional |

## Planned Additions (Next Iteration)

1. **Weekly Transformation Photo Reminder (`body_progress_photo`)**
   - Strictly gated behind the opt-in **Body Progress Photos** toggle (never fires while OFF).
   - Weekly cadence (e.g., Sunday morning, consistent lighting hint).
   - Deep-links directly to **Settings → Personal Info → Body Measurements**.
2. **Smart Quiet Hours & Do-Not-Disturb Respect**
   - Respect user-configurable quiet window (default `10:00 PM – 7:00 AM`).
   - Never double-fire a meal reminder if the user already logged that meal slot today.
3. **Actionable Notification Buttons**
   - Meal reminder → `Quick Log` / `Scan Photo` / `Snooze 1h`
   - Hydration reminder → `+250 ml` action (logged locally without opening the app)
   - Streak saver → `Speak Meal (Gemini Live)` deep link

## Android Permissions & Privacy Rules

- **Android 13+ (`POST_NOTIFICATIONS`)**: requested only when the user enables a reminder; declining never blocks app usage.
- **Exact Alarms**: fallback cleanly to inexact `WorkManager` scheduling when exact-alarm permission is not granted.
- **Reinstall / Clear Data**: all scheduled alarms are cancelled cleanly inside `deleteAllData()` and re-armed on `RECEIVE_BOOT_COMPLETED`.
- **Zero Sensitive Content on Lock Screen**: never include body progress photo previews, weight numbers, or API-key details in notification text by default.
