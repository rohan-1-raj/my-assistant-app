# My Assistant

An offline-first Android voice assistant for reminders, alarms and timers. Built with Kotlin and Jetpack Compose.

## Features

- **Voice commands:** speak naturally; phrasing order doesn't matter (e.g. "remind me to call Mom at 6 pm" or "at 6 pm remind me to call Mom").
- **Reminders:** scheduled with deterministic IDs and an idempotent fire path, and reconciled on app resume, device boot and a periodic WorkManager job, so notifications aren't missed.
- **Alarms & timers:** set through the native Clock app; My Assistant keeps a record of each action.
- **Offline:** on-device speech recognition (English, India: `en-IN`) and a local rule-based command parser. No cloud needed.
- **Spoken confirmations** via text-to-speech.

## Requirements

- Android 13+ (API 33)
- Offline speech pack for **English (India)** installed on the device (Google voice typing settings → Offline speech recognition)

## Build

1. Open the project in Android Studio.
2. Sync Gradle and run on a device or emulator.
3. Grant microphone, notification and exact-alarm permissions when prompted.

## Spec

The app is rebuilt from `My_Asst_spec_sheet_v2.md`, which documents the architecture and requirements in full.
