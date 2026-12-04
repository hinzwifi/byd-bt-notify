# BYD BT Notify (Phone + Car DiLink)

Lightweight Kotlin + Material 3 Bluetooth notification forwarder built for **Xiaomi China ROM (locked bootloader, no root)** + **BYD DiLink tablet head units**.

## Features
- **Zero root, zero bootloader unlock, zero Wi-Fi hotspot required** — runs purely over Classic Bluetooth (RFCOMM).
- **Phone APK (`phone-app`)**:
  - Material 3 searchable **App Picker** to choose exactly which apps forward notifications.
  - Auto-connects when your phone connects to your BYD Bluetooth.
  - Deduplicates rapid/ongoing notifications and includes a **Test** button.
- **Car DiLink APK (`car-app`)**:
  - **Tablet-sized Material 3 UI** with huge easy-to-press buttons (`74dp–84dp` height).
  - **Floating Heads-Up Banner** over any app (Waze, DiLink Home, DiLink-Auto) with big **READ ALOUD** and **DISMISS** buttons.
  - **Voice Read-Aloud (TTS)** with automatic car audio ducking.
  - **Privacy Mode toggle** — hides message body on the floating banner & TTS until tapped.

## Setup
1. **Install Phone APK** (`phone-app-debug.apk`) on your Xiaomi 17 Pro Max:
   - Grant Bluetooth & Notification permissions.
   - Enable **Notification Access** for *BYD BT Notification Forwarder*.
   - Allow **Disable Battery Saver** (and in HyperOS App Info, turn on **Autostart** + lock the app in Recents).
   - Tap **Pick BYD Car** and choose your paired BYD Bluetooth device.
   - Toggle on the apps you want forwarded (WhatsApp, Messenger, Viber, Grab, SMS, etc.).
2. **Sideload Car APK** (`car-app-debug.apk`) onto your BYD Seal 5 DM-i DiLink screen:
   - Open **BYD Notify (Car)** and tap **ALLOW FLOATING BANNER** (Display over other apps) + Bluetooth permission.
   - Toggle **FLOATING BANNER**, **VOICE READ-ALOUD**, and **PRIVACY MODE** as desired.
   - Tap **TEST ALERT** to preview the floating banner & voice read-aloud.

## Build
```bash
./gradlew :phone-app:assembleDebug :car-app:assembleDebug
```
