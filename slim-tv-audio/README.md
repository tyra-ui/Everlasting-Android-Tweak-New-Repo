# Everlasting Slim TV Audio

Standalone, native Android TV utility containing only two controls: Android's system equalizer and a capped loudness boost. This project is isolated under `slim-tv-audio/` and uses a distinct application ID (`com.tyra.everlasting.slimtvaudio`), so it can coexist with the full app.

## Build

```sh
gradle assembleDebug  # use Gradle 8.9
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds and uploads this APK as the `slim-tv-audio-debug-apk` artifact.

## Behavior and limitations

- Minimum Android 12 (API 31); target/compile API 35. The interface uses native Android widgets with remote-focusable switches and sliders.
- Equalizer band count, center frequencies, and levels are queried from the device. The app requests effects on global audio session 0; some TV firmware blocks this, and successful creation does not guarantee an audible change.
- Volume boost uses `LoudnessEnhancer` on global session 0, capped at +6 dB. Boost can cause clipping or stress TV speakers; use a low setting.
- A foreground service keeps enabled effects alive across the app moving to the background and restores settings after a service restart. Android force-stop, firmware policy, and device audio routing can still stop or bypass it.
- No network, storage, microphone, boot, overlay, or unrelated permissions/features are included. The service notification is shown only while an effect is enabled.
- Tested through source/build automation only until a physical TV is available; device support and D-pad behavior still need hands-on confirmation.
