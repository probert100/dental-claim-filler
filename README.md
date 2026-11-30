# Dental Claim Filler

An Android app that turns a photo of a dental receipt into a filled ADA Dental Claim Form
PDF, ready to sign and mail to your insurer.

If your dentist doesn't bill your insurer, you pay at the desk and then file the claim
yourself: a dense form with 58 numbered boxes. This app reads the receipt, fills
in your details from a profile you enter once, checks the claim against the form's rules,
and fills your insurer's own blank form for you.

The receipt is read **on the phone** by Gemini Nano through Firebase AI Logic. A receipt
holds health and identity data, so by default nothing leaves the device. If a phone has no
on-device model, the app asks, for each receipt, before sending that one photo to the cloud.

Built for Google's #BuildHybridAI 2026 hackathon.

- [How Firebase AI Logic is used](#how-firebase-ai-logic-is-used)
- [Privacy design](#privacy-design)
- [Architecture](#architecture)
- [Build and run](#build-and-run)
- [Trying it out](docs/TESTING.md)
- [Demo video (2:45)](https://youtu.be/Y8s52iG0NHY)
- [Download the APK and the fictional sample documents](https://github.com/probert100/dental-claim-filler/releases/latest)

## What it does

1. **Profile, once.** Subscriber details, covered family members and saved dentists. Type
   them, or fill them in from a photo of your insurance card (name, subscriber ID, group
   number, employer) and driver's license (name, date of birth, gender, address). Stored
   encrypted on the phone.
2. **Claim form, once.** You import the blank, fillable ADA claim form PDF from your
   insurer's website. The app does not ship the form.
3. **Photograph the receipt.** The app reads the date, patient, dentist, procedure codes and
   fees. On a tick-box receipt, "Read in parts" finds the rows with a fee written on them
   and reads only those.
4. **Review.** Every value can be edited. Each procedure gets a one-sentence plain-language
   explanation. Rule checks show errors next to the field (for example "11 digits entered.
   An NPI has exactly 10.") with a Fix button where the app can fix it for you.
5. **Generate PDF.** The form is filled with fixed rules, no AI. Share it, print it, and
   follow the three "Before you mail it" steps.

## How Firebase AI Logic is used

Every model call goes through the Firebase AI Logic SDK (`firebase-ai` 18.2.0 and
`firebase-ai-ondevice` 16.0.0-beta08), behind one interface, `ClaimAi`, with one
implementation, `FirebaseClaimAi`. The inference mode for each feature follows how
sensitive its data is:

| Feature | Inference mode | What can leave the phone |
| --- | --- | --- |
| Reading the receipt | `ONLY_ON_DEVICE` | Nothing |
| Reading the receipt on a phone with no on-device model | `ONLY_IN_CLOUD`, only after the consent screen, every time | That one photo, once |
| Filling Your details from an insurance card or driver's license | `ONLY_ON_DEVICE` | Nothing |
| The same on a phone with no on-device model | `ONLY_IN_CLOUD`, only after a consent prompt for that photo | That one photo, once |
| Explaining a procedure | `PREFER_ON_DEVICE` | The procedure code and description, only if the phone can't answer |
| Matching a claim form whose field names differ | `ONLY_IN_CLOUD`, when you tap the button | The blank form's field names |
| Checking and filling the form | No AI | Nothing |

Details:

- **Structured output on the device.** Receipt fields come back as typed Kotlin objects
  through `@Generable` data classes and the `firebase-ai-ksp-processor`
  (`extract/ReceiptSchema.kt`). On-device answers should stay under 256 tokens, so the
  receipt is read in two requests on the same image: the header, then the procedure lines.
- **Hard receipts are read in parts.** From the review screen, "Read in parts" cleans the
  photo with plain image maths (`extract/InkCleanup.kt`: darkest colour channel, lighting
  flattened, contrast stretched, so a pink carbon copy becomes dark ink on white), cuts it
  into up to six strips at the blank gaps between text lines (`extract/Bands.kt`), each
  holding about the same amount of text, and reads the procedures one strip per request.
  Still `ONLY_ON_DEVICE`, and no other model or OCR library is involved. AICore's own input
  check refuses some cut-out strips before the model runs (`REQUEST_PROCESSING_ERROR`), so
  a refused strip is tried once more as photographed, without the clean-up.
- **On a tick-box receipt, only the rows that were done reach the model.** Many dental
  receipts print every procedure the office offers, each with a short line for the fee,
  and the dentist writes a fee on the few that were done. Gemini Nano cannot pick those
  few out of sixty printed rows. So "Read in parts" first looks for them with plain image
  maths (`extract/PricedRows.kt`, no model): fee lines are short thin lines stacked in a
  column, and a row was done when there is ink over its line. Those rows are cut out,
  made level, stacked into one small picture and sent in a single `ONLY_ON_DEVICE`
  request. A receipt without such lines is read strip by strip as above.
- **The cloud reads it in one request** (`FullReceipt`), so the photo is sent exactly once,
  with no retries.
- **The UI says which path answered**, from `response.inferenceSource`: "Read on this phone"
  in blue or "Read in the cloud" in orange on the review screen, and "On this phone" or
  "Cloud" under each explanation.
- **Model lifecycle.** At startup the app checks `FirebaseAIOnDevice.checkStatus()` and
  starts `download()` if needed. Reading, Home and Where your data goes show the download
  state.
- **AICore quotas.** `BUSY` is retried with exponential backoff (1, 2, 4 s). The daily quota,
  background use, and "model downloading" each get their own message, plus an offer to use
  the cloud instead (which again goes through consent).
- **Cloud model:** `gemini-3.5-flash-lite`. It answered in about 2 s on our tests;
  `gemini-3.8-flash` took a minute or more per request.

## Privacy design

- **On the device by default.** Receipt reading uses `ONLY_ON_DEVICE`. The photo can reach
  the cloud only from the consent screen, which states what is sent and what stays, and is
  shown again for every receipt.
- **Only what the form needs.** The driver's license schema has no field for the license
  number, so the model never returns it and the app never holds it. Card and license photos
  stay in memory only: they are never written to storage, and the camera's file is deleted
  at once. The values fill the screen unsaved, so you check them before saving.
- **Encrypted at rest.** The profile, claims, receipt photos, filled PDFs, explanations and
  settings are sealed with AES-256-GCM under a non-exportable Android Keystore key. Backup
  and device transfer are off.
- **No backend.** No account, no server of ours, no database. The app's only network traffic
  is Firebase AI Logic and Firebase App Check.
- **Nothing private in logs.** The app never logs prompts, photos, extracted values or model
  answers, and has no analytics or crash reporting. Errors are kept as an exception type and
  error code only.
- **Photos are deleted** after the PDF is made, unless you turn that off in Where your data
  goes. A plain copy of a PDF exists only while you share or print it and is removed at the
  next start.
- **Honest status.** The PDF-ready screen says what actually happened, for example "Receipt
  photo deleted. It was sent to the cloud once to be read."
- **SDK diagnostics.** The ML Kit layer under Firebase AI Logic's on-device inference sends
  Google its own SDK usage events (they show in Logcat as `FIREBASE_ML_SDK`). The app adds
  none of its own and has found no setting to turn these off.

## Architecture

Kotlin, Jetpack Compose (Material 3), one activity, `minSdk 26`. No ViewModel library: state
lives in app-scoped objects in `DentalClaimApp` and in saveable Compose state.

```
app/src/main/java/org/syntheticdreams/dentalclaimfiller/
  ai/        ClaimAi interface, FirebaseClaimAi (the only SDK code), model status and download
  extract/   prompts, @Generable schemas, image prep, parsing, ReceiptReader, Explainer
  validate/  claim and field rules (pure Kotlin, unit tested)
  pdf/       form import, field mapping, cloud field matching, filling (PdfBox-Android)
  data/      profile, claims, photos, settings, Keystore-sealed storage
  ui/        one package per screen; theme in ui/theme
```

How a receipt becomes a claim:

```
photo ─► ImagePrep (upright, 1,600 px, plus a 3,200 px copy) ─► sealed photo
      ─► ReceiptReader ─► ClaimAi (on device: header + lines; in parts: cleaned up, then
                                   only the rows with a written fee, or strip by strip)
                    └─► no model? ─► consent ─► ClaimAi (cloud, one request)
      ─► ReceiptParser (codes ^D\d{4}$, money, dates) ─► ReceiptToClaim (match patient, dentist)
      ─► Review (ClaimRules, Explainer) ─► ClaimFinisher ─► ClaimFormValues ─► PdfForms ─► sealed PDF
```

The claim form's field names are in `docs/claim-form-mapping.json` (also bundled as an
asset). A copy of the form that names its fields differently can be matched in the cloud
(`pdf/FormMatch.kt`); the answer is checked (names must exist, types must agree, each field
used once) and cached per form.

## Build and run

Requirements:

- JDK 17 or newer
- Android SDK with the **Android 37.2** platform (`compileSdk`); `targetSdk` is 36
- A device or emulator on Android 8.0 (API 26) or newer. Reading receipts on the device
  needs a phone with Gemini Nano through AICore, such as a Pixel 11.

Clone and build:

```
git clone https://github.com/probert100/dental-claim-filler.git
cd dental-claim-filler
./gradlew assembleDebug
./gradlew testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle finds the SDK through `ANDROID_HOME` or a `local.properties` file with
`sdk.dir=/path/to/Android/sdk` (Android Studio writes it for you).

**Without Firebase** the app builds and runs with every AI feature off: you can still enter
claims by hand, check them and fill the form. To turn the AI features on:

1. Create a Firebase project. Add an Android app with package
   `org.syntheticdreams.dentalclaimfiller`.
2. In the console, open AI Services > AI Logic > Get started and choose the Gemini Developer
   API.
3. Download `google-services.json` into `app/`. It is gitignored; see
   `app/google-services.json.example` for its shape. Gradle applies the Google services
   plugin only when the file is there.
4. Run a debug build and copy the App Check debug token from Logcat
   (`DebugAppCheckProvider`). Register it under App Check in the Firebase console. Release
   builds use Play Integrity.

## Status and limits

- Tested on a Samsung Galaxy S25 Ultra (Android 17) with Gemini Nano: the sample receipt
  is read on the phone in about 9 seconds, and procedure explanations come from the phone.
- Filling Your details from the sample insurance card and license was tested on the S25
  (read on the phone in about 6 seconds each) and in the cloud path on the emulator
  (consent, reading, declining). Gemini Nano sometimes drops the last character of a value
  ("Aver" for "Avery", "0000" for "00000"), which is why the values fill the screen unsaved
  for you to check. Its first answers put the family name in the first-name field; the
  schema now asks for the family name first, in the order licenses print it.
- A real, dense tick-box receipt photographed sideways and from a distance was beyond
  Gemini Nano: it made up procedure codes in a counting sequence and copied one fee onto
  unmarked rows, even after the photo was turned upright. The review screen now flags
  that pattern ("These procedure codes look made up"), checks the NPI's check digit and
  warns about dates over a year old. "Turn the photo and read again" opens a preview to turn
  the photo either way and pinch to zoom in on the receipt; only the part in view is read.
  On that receipt, zooming in still did not give Nano readable codes.
- Added on Nov 29: the photo is also kept at 3,200 px (sealed, deleted with the photo), so
  zooms and strips are cut from real pixels, and "Read in parts" (above). Measured on the
  S25: the sample receipt read in parts takes about 13 seconds (three strips) against 9
  seconds for the normal read, with the same three correct lines. On the dense tick-box
  receipt, two strips took about 23 seconds. Nano then read some printed rows correctly,
  which the normal read never did, but it still could not tell which boxes were ticked and
  added rows that were not marked; the review screen flagged the result.
- Added later on Nov 29: finding the rows with a written fee (`extract/PricedRows.kt`).
  On the same dense tick-box receipt, on the S25, "Read in parts" now takes 7 to 10
  seconds and returns exactly the two rows that were done, with the right codes and
  descriptions, where it returned sixteen mostly invented rows before. The handwritten
  fees are the weak point: one of the two came back with a wrong digit on every run.
  Painting the printed fee lines over made that digit right and another wrong, so the
  fee cell is sent untouched, and the review shows "Handwritten fees are easy to misread:
  check each fee against the photo." The sample receipt has no fee lines and reads in
  parts as before (three strips, about 10 seconds, the same three lines). Tried on that
  one real receipt only; the finder is unit tested on drawn pages (tilted, two blocks
  side by side, a fee across its whole line, a fee on every row).
- Tested on an Android 17 emulator, which has no on-device model: the cloud fallback with
  consent, cloud explanations, cloud form matching, offline handling, review, PDF filling,
  sharing and printing.
- The on-device model download is run by AICore. On the S25 a first download request
  stalled with no progress; the app now asks again whenever it comes to the front and AICore
  reports the model as not yet downloading.
- The form mapping is for the 2019 ADA claim form. Other versions or insurer copies with
  different field names can be matched in the cloud.
- Procedure codes are checked by format only (`D` and four digits). The app has no list of
  codes: the CDT code set belongs to the ADA, and descriptions come from your receipt.
- English receipts only, and US dental claims only.

## Not affiliated

This project is not affiliated with or endorsed by the American Dental Association, any
dental insurer, or Google. The ADA owns the claim form and the CDT code set; neither is
included. You import your insurer's blank form in the app.

## License

Apache-2.0. See [LICENSE](LICENSE).

Third-party components:

- Inter and Space Grotesk fonts ([Google Fonts](https://github.com/google/fonts)), SIL Open
  Font License 1.1. Licence texts are in [third_party/fonts](third_party/fonts).
- [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), Apache-2.0, which depends
  on [Bouncy Castle](https://www.bouncycastle.org/licence.html) (MIT-style licence).
- AndroidX and the Firebase SDKs, Apache-2.0. The on-device components that Firebase AI
  Logic uses (ML Kit GenAI) and the Gemini API are provided under Google's own terms.
