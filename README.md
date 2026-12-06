# TS JARVIS – Android starter project

This is the first native Android prototype for TS JARVIS.

## Included in this starter
- Dark blue JARVIS-inspired interface
- Tamil (`ta-IN`) speech recognition request
- Tamil text-to-speech output
- Basic offline/local responses for greeting, name, time and date
- Addresses the user as “Sir”

## Important limitations
This is **Version 0.1**, not the finished AI assistant. It does not yet include a remote AI brain, always-on listening, background operation, or control of other apps. Those features require additional implementation, permissions, privacy safeguards, and (for online AI) a secure backend/API configuration. Never put a private AI API key directly inside an Android app.

## Build an APK using GitHub Actions
1. Create a GitHub account if you do not have one.
2. Create a new repository named `TS-JARVIS`.
3. Upload the contents of this folder to the repository (not the outer folder itself).
4. Open the repository's **Actions** tab and enable workflows if prompted.
5. Select **Build TS JARVIS APK** and press **Run workflow**.
6. When it finishes, open the run, scroll to **Artifacts**, and download `TS-JARVIS-debug`.
7. Extract the ZIP and install `app-debug.apk` on your Android phone. Android may ask you to allow installation from that source.

## Test
- Grant microphone permission.
- Tap “பேச தொடங்கு”.
- Try: “வணக்கம் ஜார்விஸ்”, “நேரம் என்ன?”, “இன்று என்ன தேதி?”, “உன் பெயர் என்ன?”
- Tamil speech recognition and Tamil TTS availability depend on the speech services and voice data installed on the phone.

## Technical
- Package: `com.tsjarvis.app`
- Minimum Android: 6.0 (API 23)
- Compile/target SDK: 35
- JDK: 17
