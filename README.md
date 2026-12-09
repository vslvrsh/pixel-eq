# PixelEQ

[![Android CI](https://github.com/vslvrsh/pixel-eq/actions/workflows/android-ci.yml/badge.svg)](https://github.com/vslvrsh/pixel-eq/actions/workflows/android-ci.yml)

A clean-room Android audio equalizer and DSP app built for **Google Pixel** running **Android 17 / 18** (no root required), featuring **Material 3 Expressive** UI, Android 17 frosted-glass overlays (Haze), per-device profiles, and high-precision `DynamicsProcessing` DSP.

## Features

- **Clean Separated DSP Pipeline (`android.media.audiofx.DynamicsProcessing`)**:
  - **PreEQ**: Dedicated to high-resolution **AutoEq** headphone correction profiles (up to 31 bands, bundled starter index + GitHub AutoEq sync + `.txt` import).
  - **PostEQ**: 10-band ISO manual **Graphic Equalizer** (`31.5 Hz – 16 kHz`, `±12 dB`) with geometric-mean upper band cutoffs (`sqrt(center[i] * center[i+1])`, top edge `20 kHz`), smooth curve drawing, and vertical sliders.
  - **MBC (Bass Tuner)**: Low-end shaping strictly below cutoff (`50–250 Hz`, Natural / Punchy / Sustain), non-destructive `-100 dB` noise gate, and unity-bypassed upper band.
  - **Automatic Preamp (Attenuator)**: Worst-case positive peak headroom across all active stages (`setInputGainAllChannelsTo`) plus optional `0 to -12 dB` manual attenuation.
  - **Peak Limiter**: Safe peak-catching defaults (`-0.8 dB` threshold, `>= 4:1` ratio, `0 dB` post-gain) exposing only Threshold and Release.
  - **Channel Balance**: Bipolar L/R attenuation slider (`-12 to +12 dB`) with center detent.
  - **True Stage Bypassing**: Inactive stages are omitted from `DynamicsProcessing.Config` so disabled filters and crossovers are never inserted into the audio chain.
- **Session Lifecycle & Hardware Safety**:
  - Per-session attachment via `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` / `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` by default, with guaranteed `release()` cleanup and `OnControlStatusChangeListener` recovery.
  - Optional **Legacy Mode (Session 0)** and optional **Shizuku / `DUMP`** AudioFlinger diagnostics in Settings.
  - Automatic per-device profiles (`Bluetooth`, `USB DAC`, `Wired`, `Speaker`) via `AudioDeviceCallback` and instant speaker protection on disconnect (`ACTION_AUDIO_BECOMING_NOISY`).
- **Material 3 Expressive + Android 17 Frosted Glass UI**:
  - Jetpack Compose Material 3 `1.5.0` (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, Dynamic Color) + Haze backdrop blur strictly on floating chrome.
  - In-app language selector (**System / Russian / English**) and searchable installed-app exclusion picker.

## Download / CI Artifacts

Every push to `main` runs the JVM unit test suite and builds a debug APK via GitHub Actions:
- Open the latest green run in [Actions → Android CI](https://github.com/vslvrsh/pixel-eq/actions/workflows/android-ci.yml) and download the `pixeleq-debug-apk` artifact.

## Building Locally

Requires **JDK 21**, **Gradle 9.5.0**, and **Android SDK 37** (`minSdk = 35`, `compileSdk = 37`, `targetSdk = 37`).

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

*(If you prefer `./gradlew`, generate the wrapper jar once with `gradle wrapper --gradle-version 9.5.0`.)*

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.
