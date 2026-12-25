# GhostBridge

Dual-mode **Bluetooth + on-demand Hybrid Hotspot / `scrcpy`** Android controller written in **100% Pure Kotlin + Jetpack Compose (Material 3)** with zero C++/NDK dependencies.

Single APK (`com.ghostbridge.app`) runs on both phones:
- **Host Mode (Redmi — Android 10 / API 29, MIUI, Shizuku enabled)**
- **Controller Mode (Samsung — Android 10 / API 29)**

## Features (Milestones 1, 2 & 3 Complete)

- **Layer 1 — Always-On Pure Bluetooth RFCOMM (Zero Wi-Fi/Hotspot):**
  - Persistent `HostForegroundService` + auto-reconnect with exponential backoff + ping/pong heartbeat
  - Shizuku `IUserService` (`UID 2000`) Android 10 `SurfaceControl` Screen-Off + Ghost-Touch Auto-Guard (`ACTION_SCREEN_ON`) + 3s safety test
  - Live Telemetry Dashboard (Battery %, Charging, Signal/Network, Shizuku, Hotspot) + 15%/90% battery alerts
  - Music & Media Controller (`MediaSessionManager`) with seek bar, volume slider & customizable Quick App Launch chips
  - Remote Dialer, Contacts Search, Recent Call Log, Incoming/Active Call Overlay (Accept/Reject/End/Mute/Speaker)
  - SMS (`SMS_RECEIVED`) & Notification Listener mirroring with automatic 4–8 digit OTP extraction + One-Tap **Copy OTP** notification action
  - Quick Controls: Mobile Data (`svc data`), Torch, Ringer Mode (Ring/Vibrate/Silent), 2-way Clipboard Sync, Find My Redmi alarm
- **Layer 2 — On-Demand Hybrid Mirroring:**
  - Automated Redmi Hotspot (Shizuku `IConnectivityManager.startTethering` primary + Android `LocalOnlyHotspot` fallback with `WifiNetworkSpecifier` auto-connect)
  - `scrcpy-server` v3.1 launched via Shizuku + **same-domain SELinux TCP ↔ `LocalSocket("scrcpy")` bridge** inside UID 2000
  - Fullscreen hardware `MediaCodec` H.264 + `SurfaceView` viewer with multi-touch & hardware key injection (Back/Home/Recents/Vol-/Vol+/Power/Blank)
  - Automatic Hotspot & `scrcpy-server` shutdown on exit or idle timeout, plus an External Scrcpy Client toggle
- **Optimized Build:**
  - GitHub Actions builds an **R8-minified, resource-shrunk, `arm64-v8a` + `armeabi-v7a` debug-signed release APK** (`GhostBridge-APK` artifact) for fast cold starts and a fraction of debug APK size!

## Download APK via GitHub Actions

Push to `main` (or trigger **Actions → Build GhostBridge APK → Run workflow**), then download the **`GhostBridge-APK`** artifact (`app-release.apk`).
