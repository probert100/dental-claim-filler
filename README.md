# Dental Claim Filler

An Android app that turns a photo of a dental receipt into a filled ADA Dental Claim
Form PDF. The receipt is read on the phone by Gemini Nano through Firebase AI Logic, so
health and identity data stay on the device. If the phone has no on-device model, the
app asks before sending that one photo to the cloud.

Built for Google's #BuildHybridAI 2026 hackathon. Work in progress.

## Build

Requirements: JDK 17 or newer and the Android SDK (compileSdk 36).

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The app builds and runs without Firebase, with AI features off. To turn them on:

1. Create a Firebase project, add an Android app with package
   `org.syntheticdreams.dentalclaimfiller`, and enable Firebase AI Logic with the
   Gemini Developer API.
2. Download `google-services.json` into `app/` (it is gitignored; see
   `app/google-services.json.example` for the shape).
3. Run a debug build, copy the App Check debug token from Logcat, and register it in the
   Firebase console under App Check.

## Not affiliated

This project is not affiliated with or endorsed by the American Dental Association or
any insurer. The ADA claim form is not included; you import your insurer's blank form
in the app.

## License

Apache-2.0. See [LICENSE](LICENSE).

The bundled fonts, Inter and Space Grotesk (from [Google Fonts](https://github.com/google/fonts)),
are under the SIL Open Font License 1.1. Their licence texts are in
[third_party/fonts](third_party/fonts).

PDF form filling uses [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android)
(Apache-2.0), which depends on [Bouncy Castle](https://www.bouncycastle.org/licence.html)
(MIT-style licence).
