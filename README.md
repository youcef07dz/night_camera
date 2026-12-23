<div align="center">

<img src="app/src/main/res/drawable/noctis_icon_fg_1797986192105.jpg" width="96" height="96" alt="Noctis Cam icon" style="border-radius: 22px;" />

# Noctis Cam

**Manual Night Camera for ARMv7 (`armeabi-v7a`) Android Devices**

</div>

---

## Features

- **Pure Camera2 Manual Engine** — Built for lean, responsive performance on 32-bit **ARMv7 (`armeabi-v7a`)** and newer Android devices (Android 7.0+ / API 24).
- **Precise Manual Controls**
  - **Shutter Speed (`SS`)** — Logarithmic slider, step buttons, and presets across the sensor's full range, plus `AUTO`.
  - **ISO Sensitivity** — Full hardware ISO range slider, step buttons, and presets, plus `AUTO`.
  - **Zoom** — Smooth pinch-to-zoom, slider, and presets (`CONTROL_ZOOM_RATIO` on API 30+, `SCALER_CROP_REGION` fallback on API 24–29).
  - **Live Light Enhance** — Real-time OpenGL ES 2.0 GPU exposure gain, shadow gamma lift, soft highlight roll-off, and night-vision filters (`NAT`, `NVG`, `AMB`, `BW`).
- **Force-Stop & Refresh on Shutter Change** — Automatically stops repeating, aborts queued captures, and rebuilds the capture session (or full `CameraDevice` reopen in Settings) whenever shutter speed changes so long exposures never lag when switching back to fast speeds.
- **Photo & Video Recording** — Video quality selector from **360p to 4K** (`360p`, `480p`, `720p`, `1080p`, `2K`, `4K`) and **FPS control** (`AUTO`, `15`, `24`, `30`, `60`), with live hardware capability badges.
- **Zero-Permission MediaStore Gallery** — Saves photos to `Pictures/NoctisCam` and videos to `Movies/NoctisCam`, with an in-app dark gallery for viewing, sharing, and deleting.

## Download & Release Workflow

APKs are built on demand via the **manual** GitHub Actions workflow (`Build Noctis Cam APK & Release`) — it **does not run on push**.

1. Go to the **Actions** tab on [github.com/youcef07dz/night_cam](https://github.com/youcef07dz/night_cam).
2. Select **Build Noctis Cam APK & Release** → **Run workflow**.
3. Choose an optional release tag, target ABI (defaults to **`armeabi-v7a`**, or `split-all`, `universal`, `arm64-v8a`), and optional release notes.
4. Once finished, download the `.apk` from the published **GitHub Release** or workflow artifacts.

## Local Build

```bash
# ARMv7 (armeabi-v7a) APK
./gradlew :app:assembleDebug -PtargetAbi=armeabi-v7a

# All split APKs + universal
./gradlew :app:assembleRelease -PsplitApks=true
```
