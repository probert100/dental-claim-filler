# Dental Claim Filler (working title)

Android app for Google's #BuildHybridAI 2026 hackathon. It turns a photo of a dental
receipt into a filled ADA Dental Claim Form PDF. The receipt is read by the on-device
model (Gemini Nano through Firebase AI Logic), so health and identity data stay on the phone.

Read these before writing code:

- `docs/HANDOFF.md`: context, build plan with acceptance criteria, extraction spec, human-only steps
- `docs/DESIGN.md`: design tokens and a spec for each screen
- `docs/claim-form-mapping.json`: PDF field names for the claim form

## Deadline

- Feature freeze: Saturday Nov 28, 2026, end of day
- Submit: Monday Nov 30, 2026 by 12:00 PM ET (hard deadline 2:00 PM PT; later commits are not judged)

## Hard rules

1. **One AI stack.** Every inference call goes through the Firebase AI Logic SDK. No other
   model API, no ML Kit text recognition, no bundled model, no other LLM SDK. This is a
   hackathon eligibility rule.
2. **Nothing private in the repo.** Never commit `google-services.json`, App Check debug
   tokens, API keys, keystores, a real receipt, a filled claim form, or any real person's
   name, date of birth, or ID. All fixtures use the fictional Avery family and Maple
   Street Dental (see `docs/DESIGN.md`).
3. **Nothing ADA-owned in the repo.** The ADA owns the copyright to the claim form and to
   the CDT procedure code set. Never commit the form PDF or a list of codes with
   descriptions. The user imports their blank form at runtime. Validate procedure codes
   by format only: `^D\d{4}$`. Descriptions come from the receipt.
4. **Receipt data stays on the device by default.** Receipt extraction uses
   `ONLY_ON_DEVICE`. A cloud call with the photo happens only after the per-receipt
   consent screen. Never log extracted values, profile data, prompts with user data, or
   model output. No analytics, no Crashlytics.
5. **No backend.** No account, Firestore, or Auth. The only network traffic is Firebase
   AI Logic and App Check.
6. **The hybrid API is experimental.** Check signatures against the docs listed in
   `docs/HANDOFF.md` before using them. If the docs and this file disagree, the docs win;
   tell the user what changed.
7. **Public repo, Apache-2.0.** Every dependency must have a compatible license.
8. **Complete product over extra features.** Judges score a coherent product above a
   proof of concept. Finish each milestone's acceptance criteria before starting the next.

## Stack

- Kotlin, Jetpack Compose (Material 3), single activity, `minSdk 26`
- Firebase AI Logic: `firebase-ai` plus `firebase-ai-ondevice` (look up current versions)
- Firebase App Check: Play Integrity in release, debug provider in debug builds
- KSP, kotlinx.serialization and `firebase-ai-ksp-processor` for on-device structured output
- Fonts: Inter and Space Grotesk variable fonts in `res/font` (SIL OFL, texts in `third_party/fonts`)
- PdfBox-Android 2.0.27.0 (Apache-2.0, pulls in Bouncy Castle, MIT-style) to fill the PDF's existing form fields
- DataStore or Room for the profile, with files encrypted by an Android Keystore key
- Coroutines and Flow; JUnit for unit tests

## Package layout

```
ai/        ClaimAi interface + FirebaseClaimAi (the only place that touches the SDK)
extract/   prompts, JSON schema, parsing, image prep (rotate, crop, downscale)
validate/  pure-Kotlin validation rules, fully unit tested
pdf/       template import, field mapping, filling
data/      profile, family members, dentists, claims, encrypted storage
ui/        one package per screen, theme in ui/theme
```

Keep every SDK call behind `ClaimAi`, so an API change touches one file.

## API facts verified on Nov 26, 2026

```kotlin
// One GenerativeModel instance per inference mode; config lasts for the instance's lifetime.
val model = Firebase.ai(backend = GenerativeBackend.googleAI())
    .generativeModel(
        modelName = "CLOUD_MODEL_NAME", // required for every mode except ONLY_ON_DEVICE
        onDeviceConfig = OnDeviceConfig(
            mode = InferenceMode.ONLY_ON_DEVICE,
            maxOutputTokens = 200
        )
    )
// Which path answered: response.inferenceSource is ON_DEVICE or IN_CLOUD.
```

- Modes: `ONLY_ON_DEVICE`, `PREFER_ON_DEVICE`, `PREFER_IN_CLOUD`, `ONLY_IN_CLOUD`.
  `ONLY_*` throw when their path is unavailable. `PREFER_IN_CLOUD` falls back to on-device
  only when offline; other cloud failures throw.
- On-device limits: one Bitmap per request, 4,000 tokens for the whole request, avoid
  output over 256 tokens, single-turn only, no function calling, foreground only,
  English and Korean validated
- AICore enforces per-app quotas: handle `ErrorCode.BUSY` with exponential backoff;
  `ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED` is a long-term (e.g. daily) quota
- Hybrid is Experimental (`@OptIn(PublicPreviewAPI::class)`); the ML Kit Prompt API under it is beta

## API facts verified on Nov 26, 2026 (second pass, Firebase hybrid docs)

```kotlin
// Gradle: firebase-ai comes from the BoM (35.2.0 -> 18.2.0). The on-device artifact is
// NOT in the BoM: pin com.google.firebase:firebase-ai-ondevice:16.0.0-beta08 (betas only).

// Model status: FirebaseAIOnDevice.checkStatus() -> OnDeviceModelStatus
//   UNAVAILABLE | DOWNLOADABLE | DOWNLOADING | AVAILABLE
// Download (the SDK never downloads on its own; start it early):
FirebaseAIOnDevice.download().collect { status ->
    // DownloadStatus.DownloadStarted(bytesToDownload) | DownloadInProgress(totalBytesDownloaded)
    // | DownloadCompleted | DownloadFailed
}

// Text plus Bitmap:
val response = model.generateContent(content { image(bitmap); text(prompt) })
response.text; response.inferenceSource // ON_DEVICE or IN_CLOUD

// Structured output on-device or hybrid: ONLY via @Generable data classes + KSP.
// JsonSchema.obj(...) / responseSchema work only in ONLY_IN_CLOUD.
@Serializable @Generable(description = "...")
data class Header(@Guide(description = "...") val dateOfService: String /* ... */) { companion object }
val result = model.generateObject(Header.firebaseAISchema(), prompt)
val header: Header? = result.getObject()
```

- `OnDeviceConfig(mode, maxOutputTokens, modelOption = OnDeviceModelOption.STABLE)`;
  `PREVIEW` (nano-v4-full) and `PREVIEW_FAST` need AICore developer preview enrollment.
- On-device structured output build setup is in place (Nov 27): KSP 2.3.14, the
  `org.jetbrains.kotlin.plugin.serialization` plugin, `firebase-ai-ksp-processor` 17.0.0 and
  `kotlinx-serialization-json` 1.13.0. The schema classes are in `extract/ReceiptSchema.kt`.
- Status, download and warm-up are Kotlin-only.

## API facts confirmed from the SDK binaries (Nov 27, 2026)

Read with `javap` from firebase-ai 18.2.0 and firebase-ai-ondevice 16.0.0-beta08:

- `@Generable`, `@Guide`: `com.google.firebase.ai.annotations`. `@Guide` also takes
  `minimum`, `maximum`, `minItems`, `maxItems`, `format`, `enumValues`.
- KSP generates `X.Companion.firebaseAISchema(): JsonSchema<X>` (`com.google.firebase.ai.type.JsonSchema`).
- `generateObject(schema, prompt: String)` and `generateObject(schema, content, vararg content)`,
  so a Bitmap plus text can go in one structured call. Returns
  `com.google.firebase.ai.type.GenerateObjectResponse<T>` with `getObject(index = 0)` and `response`.
- `FirebaseAIOnDevice` (an object), `OnDeviceModelStatus`, `DownloadStatus`: `com.google.firebase.ai.ondevice`.
  `checkStatus()` is suspend; `download()` returns a `Flow<DownloadStatus>`.
- `InferenceMode`, `InferenceSource`, `OnDeviceConfig`: `com.google.firebase.ai`.
- `PublicPreviewAPI` and `content { }` (`ContentKt`): `com.google.firebase.ai.type`.
- On-device exceptions (all `FirebaseAIException`): `FirebaseAIOnDeviceNotAvailableException`,
  `FirebaseAIOnDeviceInvalidRequestException`, `FirebaseAIOnDeviceUnknownException` in
  `com.google.firebase.ai.type`.

- `generativeModel(modelName, ..., onDeviceConfig)`: `modelName` is required in every mode,
  including `ONLY_ON_DEVICE`. We pass `gemini-3.5-flash-lite` (changed Nov 28, 2026: on the
  emulator `gemini-3.8-flash` took 60 to 125 s per request, 3.5-flash-lite under 2 s, with
  no billing; `gemini-2.5-flash-lite` is closed to new users).

## API facts confirmed on the emulator (Nov 28, 2026)

- `OnDeviceConfig.IN_CLOUD` is a ready-made `ONLY_IN_CLOUD` config.
- `generateObject` with a KSP schema works in `ONLY_IN_CLOUD`. KSP treats every member
  property of a `@Generable` class as a schema field, computed getters included; put helpers
  in extension functions.
- `PREFER_ON_DEVICE` with no model logs a `FallbackGenerativeModelProvider` warning and
  answers from the cloud; `response.inferenceSource` is then `IN_CLOUD`.
- Cloud errors arrive as `ServerException` and friends in `com.google.firebase.ai.type`; no
  connection surfaces as `UnknownHostException` in the cause chain.
- `gemini-3.8-flash` rejects `ThinkingLevel.MINIMAL`. Thinking tokens count against
  `maxOutputTokens`, so keep cloud limits above the on-device ones.
- `OnDeviceConfig(mode, maxOutputTokens, temperature, topK, seed, candidateCount, modelOption, enableThinking)`.
- `BUSY` and the quota codes are ML Kit's `com.google.mlkit.genai.common.GenAiException.errorCode`
  (genai-common 1.0.0-beta5), wrapped in the Firebase exceptions. That class and
  `DownloadStatus.DownloadFailed.exception`'s type are not on the compile classpath, so
  `FirebaseClaimAi` reads them by reflection; the values are in `ai/AiCoreErrorCodes.kt`.
- With no on-device model (emulator), `ONLY_ON_DEVICE` throws
  `FirebaseAIOnDeviceNotAvailableException`, and `checkStatus()` returns `UNAVAILABLE`.

## API facts confirmed on the S25 (Nov 29, 2026)

- `GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR` (4) is AICore's check on the input.
  It fails in under 100 ms, before the model runs, and arrives as
  `FirebaseAIOnDeviceUnknownException`. Mapped to `AiFailure.Kind.InputRefused`.
- It refused some cut-out strips of the sample receipt: an almost blank strip in every
  form (cleaned, colour, padded), and a cleaned-up letterhead strip whose colour original
  passed. Whole receipts, the card and the license were never refused. So strips are cut
  to hold similar amounts of text (`extract/Bands.kt`), and a refused request is retried
  once with the picture as photographed (`ReceiptReader.orIfRefused`).
- An empty `procedures` list is a valid structured answer (a strip with no procedures).
- Reading in parts: about 2 to 9 s per strip on the S25.
- Tick-box receipts (`extract/PricedRows.kt`, pure Kotlin, no model): "Read in parts" first
  looks for rows with a fee written on a printed fee line and sends only those, cut out
  and stacked, with `ExtractionPrompts.PROCEDURES_ROWS`. AICore accepted that small
  picture (about 1,200 by 250 px) every time. On the one real receipt tried, the two rows
  came back with the right codes and descriptions in 7 to 10 s.
- Nano misreads handwritten fee digits: the same fee came back with a wrong digit on every
  run, cleaned or in colour. Painting the printed fee lines over fixed that digit and broke
  another (strokes that run along a line go with it), so the fee cell is sent untouched and
  the claim gets `ReceiptFacts.handwrittenFees`, which the review shows as a notice.
- The fee lines' own tilt does not give the row's tilt (paper curls), and the larger copy
  of the photo is what makes thin fee lines findable; see the comments in `PricedRows.kt`.

## PDF facts confirmed on Nov 27, 2026

- The 2019 form (Delta Dental copy) has no `/DR` font resources, yet its fields' `/DA` name
  `/Helvetica` and `/ZapfDingbatsITC`. `PdfForms.ensureFont` adds Helvetica under the missing name.
- It sets `NeedAppearances` true. PdfBox then skips building appearance streams, and print
  previews and non-interactive renderers show empty fields. `PdfForms.fill` sets it to false first.
- Checkboxes switch between `/Yes` and `/Off`. Boxes 12 and 20 are the only multiline fields.
- Standard Helvetica draws Latin-1 only; `PdfForms.fitText` strips other accents or uses "?".

## Commands

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Working agreements

- Commit in small steps with clear messages. Run unit tests before each commit.
- Ask the user before adding a dependency that is not listed here, changing scope, or
  cutting a feature.
- Some steps need the user (Firebase console, physical phones, video). When you reach
  one, stop and list the exact steps for them. They are collected in `docs/HANDOFF.md`.
- Report honestly: say what you built, what you ran, and what you could not test
  without a device.
