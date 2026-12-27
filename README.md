# HAIDARI SMART AI
**Personal Visual AI Assistant — QH SMART / QH VisionX**

Native Android starter application written in Kotlin + Jetpack Compose.

## Features in this source release
- First-run local account setup (`QH SMART`) with a user-created PIN.
- PIN verifier stored as PBKDF2-HMAC-SHA256 hash + random salt (not plaintext).
- Android document/photo picker for selecting/changing the assistant portrait with persistable read access.
- Visual call screen with listening/speaking state and a lightweight animated avatar overlay.
- Speech recognition using Android SpeechRecognizer (Persian locale; device/provider support varies).
- Android TextToSpeech output; voice gender/accent availability depends on installed TTS engines.
- Local conversation history and settings.
- Optional OpenAI-compatible chat-completions endpoint configuration. API key is stored using an Android Keystore-backed AES-GCM vault.
- No API key or password is embedded in source code.

## Requirements
- Android Studio Ladybug or newer
- JDK 17
- Android SDK 35
- Internet permission only needed for optional remote AI calls.

## Build
1. Open this folder in Android Studio.
2. Allow Gradle sync.
3. Run on Android 8.0+ (API 26+).
4. On first launch, create your local PIN.
5. Select an avatar photo from the photo picker.
6. Configure an HTTPS API endpoint and API key only if you have a compatible provider.

## API configuration
The app sends a standard OpenAI-compatible request:
`POST {baseUrl}/chat/completions`
with `Authorization: Bearer <key>` and JSON body containing `model` and `messages`.

Use a trusted HTTPS backend/provider. For a production deployment, do **not** ship a long-lived provider secret in a distributed mobile app. Put provider credentials on your own backend and let the app authenticate to that backend. The in-app encrypted vault protects local-at-rest storage but cannot prevent a rooted/compromised device owner from extracting secrets.

## Important limitations
- The avatar uses a selected still image with a subtle animated speaking indicator/overlay. It is not a photorealistic live talking-head generator and does not perform true phoneme-level lip-sync.
- Speech recognition and Dari voice quality depend on Android's installed recognition/TTS services. Persian (`fa-IR`) is used as the closest broadly supported recognition locale; it is not guaranteed to be Afghan Dari.
- The first release is an MVP foundation. Add a dedicated Dari-Afghanistan TTS and a licensed real-time avatar/lip-sync provider through backend adapters for production quality.
- Local PIN is a device-local gate, not a cloud identity system or account recovery system.
- This source has not been compiled on your specific machine. Verify Gradle/SDK versions in Android Studio before release.

## Security
- Never commit real API keys, passwords, signing keys, or production secrets to GitHub.
- The API key is entered by the user at runtime and encrypted with an AES key held by Android Keystore.
- Use HTTPS only for remote AI services.
- Add a server-side account system, rate limiting, consent, deletion/export controls, and privacy policy before public release.

## Project layout
- `app/src/main/java/com/qhsmart/haidari/MainActivity.kt` — UI and app flow
- `app/src/main/java/com/qhsmart/haidari/SecureVault.kt` — Android Keystore AES-GCM storage
- `app/src/main/java/com/qhsmart/haidari/LocalStore.kt` — local settings/history/PIN verifier
- `app/src/main/AndroidManifest.xml` — permissions and app declaration
