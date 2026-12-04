# Swift Translate Android

Native Android app project in Kotlin. The Web prototype remains on the default branch; Android development is on `android-apk`.

## Build APK with GitHub Actions

1. Open the repository's **Actions** tab.
2. Select **Build Swift Translate APK**.
3. Wait for the workflow to finish.
4. Open the successful run and download the `Swift-Translate-debug` artifact.
5. Extract the ZIP to get `app-debug.apk`.

The workflow fetches the existing launcher image `1796058046974.png` from the repository and packages it as the Android app icon.

## Current implementation

- Android native Kotlin project, minSdk 29 (Android 10).
- Local Gemini API key storage encrypted with Android Keystore (AES-GCM).
- Manual text translation using Gemini API.
- Screen capture permission prompt, foreground media-projection service, floating bubble, draggable magnifier, OCR (Latin/Japanese/Chinese recognizers), and live translation overlay.
- Basic settings and legal-information screens.
- Optional Accessibility service declaration for supported text-field interaction.

## Important limitations

Screen OCR and overlay behavior depend on Android version, device vendor, secure-window restrictions, and the target app. Some apps block screenshots or expose no readable text. The current Accessibility service is a foundation and does not yet implement a complete replace-text confirmation flow. Continuous OCR/translation is rate-limited to avoid flooding the Gemini API. The user must grant screen-capture and overlay permissions explicitly.

The Gemini model identifier is configured in `TranslationClient.kt`; if the selected model is not enabled for the supplied API key, change it to a model available in the user's Google AI Studio project.
