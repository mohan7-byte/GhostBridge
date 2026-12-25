# GhostBridge

Dual-mode **Bluetooth + on-demand Hybrid Hotspot / `scrcpy`** Android controller written in **100% Pure Kotlin + Jetpack Compose (Material 3)** with zero C++/NDK dependencies.

Single APK (`com.ghostbridge.app`) runs on both phones:
- **Host Mode (Redmi — Android 10 / API 29, MIUI, Shizuku enabled)**
- **Controller Mode (Samsung — Android 10 / API 29)**

## Milestone Status

- **Milestone 1 (Implemented):**
  - Single-APK role selection (`HOST` / `CONTROLLER`) saved in DataStore
  - Persistent Bluetooth Classic RFCOMM (SPP) transport with newline-delimited JSON protocol (`kotlinx.serialization`) and ping/pong heartbeat + exponential reconnect backoff
  - Shizuku `IUserService` (`UID 2000`) with Android 10 `SurfaceControl.setDisplayPowerMode` (`getInternalDisplayToken` / `getPhysicalDisplayIds` + `getPhysicalDisplayToken` / legacy `getBuiltInDisplay` fallback)
  - Ghost-Touch Auto-Guard (`ACTION_SCREEN_ON` -> immediate `POWER_MODE_OFF`) + Force Screen Off / Wake Display / 3-second safety test
  - Live telemetry dashboard (Battery %, Charging, Signal/Network type, Shizuku status, Mobile Data, Torch, Ringer Mode) + low/high battery alerts (15% / 90% defaults with hysteresis)
  - Music & Media controller (`NotificationListenerService` + `MediaSessionManager`) with seek bar, volume slider, and customizable Quick App Launch chips
  - Quick controls: Mobile Data (`svc data`), Torch, Ringer Mode (Ring/Vibrate/Silent), 2-way Clipboard sync, Find My Redmi alarm
  - Host setup checklist (runtime permissions, Bluetooth, Shizuku bind, Notification Listener, DND access, battery optimization, MIUI shortcuts) + live service log
  - GitHub Actions workflow (`.github/workflows/build.yml`) using JDK 17 + Gradle 8.7 + `scrcpy-server` v3.1 asset fetch
- **Milestone 2 (Next):** Remote Dialer, Contacts & Call Log sync, Call Overlay, SMS/Notification mirroring with OTP extraction & one-tap copy.
- **Milestone 3 (Next):** On-demand Hotspot automation (`startTethering` + `LocalOnlyHotspot` fallback), `scrcpy-server` v3.1 TCP bridge, and fullscreen `MediaCodec` + `SurfaceView` viewer with touch/key injection.

## Download APK via GitHub Actions

Push to `main` (or trigger **Actions → Build GhostBridge APK → Run workflow**), then download the **`GhostBridge-app-debug`** artifact containing `app-debug.apk`.

## Quick Setup (Both Phones on Android 10)

1. Pair the Redmi and Samsung in **Android Bluetooth settings**.
2. Install `app-debug.apk` on both phones.
3. On **Redmi (Host)**:
   - Start **Shizuku** via USB ADB (`adb shell sh /sdcard/.../start.sh`).
   - Enable **Developer options → USB debugging (Security settings)**.
   - Choose **Host Mode** in GhostBridge, complete the Setup Checklist (Grant Location, Allow Shizuku, Enable Notification Listener, Optional DND Access, Ignore Battery Optimizations), and configure MIUI *Autostart* + *No restrictions*.
   - Tap **Test Screen Off (3s)** to confirm `SurfaceControl` blanks and restores the display cleanly.
4. On **Samsung (Controller)**:
   - Choose **Controller Mode**, tap the Bluetooth icon in the top bar, and select your paired Redmi.
