# Project handoff

Written Nov 26, 2026 for a Claude Code session starting from an empty repo.
`CLAUDE.md` holds the standing rules; this file holds the context and the plan.

## 1. What we are building

People who pay their dentist up front must file their own insurance claim: they get a
receipt from the dentist and have to copy it onto the ADA Dental Claim Form. The app does
that for them.

1. The user enters their insurance details once and imports their insurer's blank claim form PDF.
2. For each visit they photograph the receipt.
3. The on-device model extracts the date, procedure codes, descriptions, and fees.
4. The user reviews the values on one screen, with validation warnings.
5. The app fills the PDF and offers share and print.

It is an entry for Google's #BuildHybridAI 2026 hackathon (Android category). Judges
score four things equally: technical use of Firebase AI Logic hybrid inference, a
complete product rather than a proof of concept, real-world impact, and idea quality.

## 2. Current state

Nov 26, 2026: **M0 done.** `assembleDebug`, `testDebugUnitTest` and `lintDebug` pass; the
app opens to the first-run Home screen (checked on an Android 17 emulator). Firebase is
wired but off until `app/google-services.json` exists. Toolchain: AGP 9.5.3 (built-in
Kotlin), Gradle 9.6.0, Kotlin 2.4.21, compileSdk 37.2 (AndroidX now requires 37.1+),
targetSdk 36, JDK 17.

Nov 27, 2026: Firebase project created; `google-services.json` in `app/` (gitignored), App
Check debug token registered for the emulator, Play Integrity registered (App Check is
**not enforced**; decide in M6, since a sideloaded judge APK may fail Play Integrity).
Structured-output build pieces added (KSP, serialization, firebase-ai-ksp-processor) with
the receipt schema classes in `extract/`. Inter and Space Grotesk bundled.

Nov 27, 2026: **M1 code done, device test pending.** `ClaimAi` and `FirebaseClaimAi`
(`ONLY_ON_DEVICE`, temperature 0, 256 output tokens, BUSY backoff 1/2/4 s), model status and
download at startup (`OnDeviceModel`), image prep (EXIF upright, manual quarter turns, long
edge 1,600 px), prompts, `ReceiptParser` (code filter, money, dates, total check) with 46
unit tests, and a debug-only extraction screen opened from either receipt button on Home.
On the Android 17 emulator: status `UNAVAILABLE`, both requests fail cleanly with
`ModelUnavailable`. Not done yet: cropping to the paper (manual rotate only). A fictional
Avery receipt and its generator are in `samples-private/` (gitignored) for printing.

Nov 27, 2026: **M2 done** (started before the M1 device test, at the user's request). The
profile (subscriber, family members, saved dentists) is one JSON file, `files/profile.bin`,
sealed with AES-256-GCM under a non-exportable Android Keystore key (`data/SecretBox.kt`,
`data/EncryptedStore.kt`, atomic writes). Backup and device transfer are already off. If the
file cannot be opened (key lost), the app starts empty and says so. Screens: Your details,
family member editor, saved-dentist editor, with a discard prompt for unsaved changes and
`validate/FieldRules` (dates, state, ZIP, NPI). No new dependencies; navigation is a small
saveable back stack in `ui/AppNavigation.kt`. Decisions: family members use the subscriber's
address on the form; gender "U" is labelled "Unspecified". The "Claim form imported" card
comes with M3. Checked on the Android 17 emulator: details survive a force-stop, and the
stored file contains none of the entered names, IDs, dates or JSON keys. 82 unit tests pass.

Nov 27, 2026: **M3 done on a test template; the real blank form is still needed.**
The user imports their blank form with the system file picker (`pdf/ClaimFormTemplate`); the
app copies it to app-private storage and counts mapped fields it contains (card on Your
details: "ADA 2019 version · 202 fields matched"). `pdf/ClaimFormValues` (pure, unit tested)
turns claim data into field values and enforces the section 7 auto rules; `pdf/PdfForms`
(the only PdfBox code) fills the existing fields and builds appearance streams. Filled forms
are sealed with the Keystore key (`data/FilledForms`); a plain copy is written to
`cache/shared/` only to share, open or print (FileProvider), and is deleted at next start.
A debug-only "PDF fill test" screen (from the extraction test screen) fills the saved profile
with made-up rows D9901 to D9910. Checked on the Android 17 emulator: import, 10-row fill,
the Android PDF viewer, the print preview, and a macOS render all show text, checkboxes and
all ten rows. No blank copy of the form was at hand, so the test used a template with the
form's field layout only (names, positions, flags; no artwork, no values), kept in the
gitignored `samples-private/`. Still to do:
import the real blank form on the Pixel and check the fill against the printed form artwork.
Debug APK is about 29 MB (PdfBox and Bouncy Castle); minify in M6 if size matters.

Nov 28, 2026: **M4 done on the emulator; the Pixel run is still needed.** The real flow
replaces the debug screen: Home's camera button uses the system camera app (no camera
permission; the camera's file in `cache/capture/` is deleted as soon as the photo is
prepared) and the gallery button uses the photo picker. The prepared photo is sealed in
`files/receipts/` under a new claim id. "Reading the receipt" (`ui/reading`) runs both
requests on this phone through `extract/ReceiptReader` (app-scoped, so rotation does not
restart it), with rotate, try again and "Enter values by hand"; hard failures (no model,
downloading, busy, quota, background) stop there, soft ones open review with a notice.
`extract/ReceiptToClaim` and `ProfileMatch` (unit tested) turn the receipt into a draft:
the patient is matched by name, the dentist by name or phone against saved dentists.
`validate/ClaimRules` (unit tested) implements section 7: NPI, codes, 1 to 10 lines, dates,
the box 18 Self rule (error with a Fix that picks the named person), fees vs. total
(warning), plus subscriber name and ID, imported form, and the patient's date of birth
(warning). Review (`ui/review`) saves edits as you type; editing a claim that has a PDF
deletes that PDF and makes it a draft again. "Generate PDF" fills the form, adds or updates
the dentist in Your details, and deletes the receipt photo. PDF ready (`ui/ready`) shows
page 1 drawn by PdfBox, the mailing steps, a chip that says what happened to the photo,
Share, Print and Edit. Claims live in one sealed file, `files/claims.bin`. Home lists them
with "PDF ready", "N issues to fix" or "Ready to make". The debug extraction screen now
opens with a long press on the Home logo (debug builds only). Checked on the Android 17
emulator: camera capture, gallery pick, by-hand entry, the NPI error and a bad code fixed on
review, generate, the thumbnail, Share (opened in the system print preview with all values),
edit after generating, restart. Not checked: on-device extraction into review (no model on
the emulator), which needs the Pixel.

Nov 28, 2026: **M5 done on the emulator; the phone runs are still needed.** A phone with no
on-device model (status `UNAVAILABLE`, or an on-device "not available" error while not
downloading), or the debug switch, goes from "Reading the receipt" to the consent screen
(`ui/consent`) for every receipt. "Send this photo once" reads the whole receipt in one
`ONLY_IN_CLOUD` request (`FullReceipt` schema, no retries, so the photo goes once); a failed
cloud read goes back through consent to try again. After an on-device failure (busy, quota,
downloading, unreadable) the reading screen also offers "Read it in the cloud instead", which
opens consent. New `AiFailure` kinds `Offline` and `CloudFailed`. Procedure explanations
(`extract/Explainer`, `PREFER_ON_DEVICE`, 64 tokens on-device) run one at a time for lines
without errors, are cached in sealed `files/explanations.bin`, and show "On this phone" or
"Cloud". Cloud template mapping (`pdf/FormMatch`, `ClaimFormTemplate.matchInCloud`): when an
imported form's field names differ, a button on the claim form card sends only field names
and types; pairs are checked (names exist, types agree, each used once), stored per form
(`template/match-<key>.json`, no personal data) and reused if the same form is imported again.
"Where your data goes" (`ui/privacy`): model status card, the four features, the delete-photo
switch (on by default; turning it on deletes kept photos of finished claims) and, in debug
builds only, "Demo: act as a phone with no on-device model". Settings are in sealed
`files/settings.bin`; release builds force the demo switch off. Home's chip turns to the
cloud colours when there is no model (or the switch is on) and says when the model is
downloading. The PDF-ready chip says if the photo went to the cloud, or if only codes and
descriptions did for explanations.
**Cloud model changed** from `gemini-3.8-flash` to `gemini-3.5-flash-lite`: timed on the
emulator, one explanation took 60 to 125 s on 3.8-flash, 13 s on 3.5-flash and under 2 s on
3.5-flash-lite; the cloud receipt read went from about 60 s to 2.1 s with the same correct
values. 3.8-flash also rejects thinking level MINIMAL.
Checked on the Android 17 emulator, with the fictional Avery receipt: consent, offline send
(says the photo was not sent), retry through consent, cloud read (all values right), cloud
explanations, generate with the photo deleted and kept, the switch deleting a kept photo, and
cloud matching of a copy of the test template with every field renamed (201 of 202 matched,
all 201 pairs right, the filled PDF had no missing fields). Not checked: the on-device paths
(explanations on the phone, the "busy" and "downloading" states) and the demo switch on a
phone that has a model; these need the Pixel. 153 unit tests pass.
Open question: the Firebase SDK queues its own `FIREBASE_ML_SDK` log events (seen in Logcat
as `TransportRuntime`); this is Firebase AI Logic's telemetry, not ours. Decide in M6
whether to mention it in the README privacy section or look for a switch to turn it off.

Nov 28, 2026: **M6 materials written; the submission steps are the user's.** README rewritten
(what it does, Firebase AI Logic use with the mode table, privacy design including the ML
Kit `FIREBASE_ML_SDK` diagnostics, which have no opt-out the app could find, architecture,
build steps, limits, no-affiliation note, licences) and `docs/TESTING.md` for judges.
Version 1.0.0 (code 2). Judge APK: debug build `dist/dental-claim-filler-1.0.0-debug.apk`
(gitignored), chosen because it has the demo switch and needs no signing key; it carries the
Firebase app config, as every Firebase app does. A fresh clone built and passed its tests
without `google-services.json` and built with it. History sweep: no keys, tokens, PDFs,
keystores, receipts or code lists in any commit; the only image is the launcher icon; the
only codes are five used in test fixtures; the author email is in commit metadata.
A fresh install whose App Check debug token is not registered (the judge case) was tried on
the emulator on Nov 29: every cloud call failed, because the console had App Check for
Firebase AI Logic set to "Enforced". It was switched to "Unenforced (monitoring only)" that
evening. The console says it enforces again by itself on January 21, 2027.

The original handoff contains:

| Path | What it is |
| --- | --- |
| `CLAUDE.md` | Standing rules, stack, verified API facts |
| `docs/HANDOFF.md` | This file |
| `docs/DESIGN.md` | Tokens and a spec for each of the six screens |
| `docs/claim-form-mapping.json` | Field names for the 2019 claim form (202 fields) |
| `docs/design-source/*.dc.html` | Source markup of the screen designs, for exact styles and copy |
| `handoff-assets/icons/` | Launcher icon: `res/` vector drawables, 512 px PNG, SVG |
| `.gitignore` | Starter ignore rules for secrets and private files |

The design source files need their design tool to render. Read them as markup: every
style is inline, and the copy is literal text.

## 3. Test devices

- **Pixel 11 Pro:** the on-device path. The hackathon FAQ lists the Pixel 11 as a Gemini Nano 4 device.
- **Galaxy S25 Ultra:** used to show the cloud fallback. Whether it has a supported
  on-device model is unknown, so the app needs a debug toggle that simulates "no
  on-device model".

## 4. Steps only the user can do

Stop and ask for these when you reach them. Do not work around them.

1. Create the Firebase project, register the Android app, and enable AI Logic with the
   Gemini Developer API provider (console: AI Services > AI Logic > Get started).
2. Download `google-services.json` into `app/`. It is gitignored; keep a
   `google-services.json.example` with placeholder values in the repo.
3. Register the App Check debug token that the debug build prints to Logcat.
4. Connect the phones over adb and install builds.
5. Import a blank claim form PDF on the phone, and photograph the fictional test receipt.
6. Decide the open items in section 11.
7. Record the demo video, create the Devpost submission, and make the repo public.

## 5. Inference design

The mode for each feature follows the sensitivity of its data.

| Feature | Mode | What leaves the phone |
| --- | --- | --- |
| Receipt extraction (photo to JSON) | `ONLY_ON_DEVICE` | Nothing |
| Extraction when no on-device model is available | `ONLY_IN_CLOUD`, only after the consent screen, per receipt | The photo, once |
| Plain-language explanation of a procedure line | `PREFER_ON_DEVICE` | Code and description only, if it falls back |
| Template mapping for a newly imported PDF | `ONLY_IN_CLOUD` | The PDF's field names only |
| Validation and PDF filling | No AI | Nothing |

- Create one `GenerativeModel` per mode and keep them in `FirebaseClaimAi`.
- Record `response.inferenceSource` for each call and show it in the UI ("Read on this phone").
- At startup, check the on-device model's status and start its download if needed.
- Handle `BUSY` with exponential backoff, and show a "model is downloading" state.

## 6. Extraction spec

On-device output should stay under 256 tokens, so extraction is two requests on the same
prepared Bitmap. Both ask for structured JSON.

Image prep: rotate upright (receipts are often photographed sideways), crop to the
paper, downscale so the long edge is about 1,600 px.

Request 1, header:

```json
{
  "date_of_service": "MM/DD/YYYY",
  "patient_name": "string as written, or empty",
  "dentist_name": "string",
  "dentist_address": "street, city, state, zip",
  "dentist_phone": "string",
  "dentist_license": "string, or empty",
  "total_charged": "0.00"
}
```

Request 2, procedure lines:

```json
{
  "procedures": [
    {"code": "D0000", "description": "as printed", "fee": "0.00"}
  ]
}
```

Prompt guidance for request 2: many receipts are pre-printed grids listing every
procedure, where the dentist ticks or slashes the box beside the ones performed and
handwrites the fee on that row. The model must return only the rows that are marked or
that have a handwritten fee, not every printed row.

After parsing:

- Drop any line whose code does not match `^D\d{4}$`, and tell the user a line was dropped.
- If the fees do not sum to `total_charged`, show a warning; do not silently fix it.
- Every extracted value is editable on the review screen.
- If extraction fails or returns nothing, open the review screen empty for manual entry.

## 7. Validation rules

Pure Kotlin in `validate/`, each rule unit tested. Errors block "ready to mail";
warnings do not.

| Rule | Level |
| --- | --- |
| Dentist NPI is exactly 10 digits | Error |
| Each procedure code matches `^D\d{4}$` | Error |
| At least one procedure line, at most 10 | Error |
| Dates are MM/DD/YYYY and not in the future | Error |
| Box 18 "Self" only when the patient is the subscriber | Error |
| Line fees sum to the total | Warning |
| Boxes 4 to 11 empty unless a second plan is reported | Auto-enforced |
| Boxes 48 to 52a (billing dentist) empty | Auto-enforced |
| Boxes 45 to 47 empty unless an accident is reported | Auto-enforced |
| Box 38 place of treatment defaults to 11 | Auto-enforced |
| Box 1 "Statement of Actual Services" checked | Auto-enforced |
| Remind the user not to sign box 37 when they already paid | Shown on the PDF-ready screen |

## 8. Build plan

Finish each milestone's acceptance criteria before moving on.

### M0. Project skeleton (Thursday)

- Compose project, `minSdk 26`, package name from section 11, Apache-2.0 `LICENSE`,
  `README.md` stub, `.gitignore` from this handoff.
- Firebase and App Check wired with the debug provider.
- Launcher icons copied from `handoff-assets/icons/res/` into `app/src/main/res/`;
  delete the default `mipmap-*dpi` PNGs.
- Theme from `docs/DESIGN.md`.
- **Done when:** `./gradlew assembleDebug` passes and the app opens to an empty Home screen.

### M1. On-device extraction (Thursday)

- `ClaimAi` interface and `FirebaseClaimAi`; model status check; image prep; the two requests.
- A bare debug screen: pick a photo, show the parsed JSON and `inferenceSource`.
- **Done when:** on the Pixel 11 Pro in airplane mode, a photo of the fictional receipt
  returns the correct date, codes, and fees. This is the project's main risk: report
  the actual results to the user, including misreads, before continuing.

### M2. Data and profile (Friday)

- Encrypted storage; subscriber profile, family members, saved dentists; Profile setup screen.
- **Done when:** details survive an app restart and are unreadable in the app's files without the key.

### M3. PDF import and fill (Friday)

- Import a PDF with the system file picker; read its field names; fill using
  `docs/claim-form-mapping.json`; save to app-private storage; share and print.
- **Done when:** a filled PDF opens in a PDF viewer with text, checkboxes, and all ten
  procedure rows rendering correctly. If PdfBox-Android cannot fill this form, fall
  back to drawing text at fixed coordinates and tell the user.

### M4. Review and validation (Friday)

- Review screen per the design; validation rules with unit tests; Home screen with the claims list; PDF-ready screen.
- **Done when:** the full flow works on the Pixel: photo, review, fix an error, generate, share.

### M5. Hybrid features (Saturday)

- Consent screen and cloud fallback; debug toggle to simulate no on-device model.
- Procedure explanations (`PREFER_ON_DEVICE`).
- Cloud template mapping for a PDF whose field names differ from the built-in mapping; cache the result.
- "Where your data goes" screen; error states for downloading, busy, and offline.
- **Done when:** the fallback flow works on the S25 Ultra or with the toggle, and each
  feature shows which path answered.

### M6. Submission materials (Sunday)

- README: what it is, setup steps, architecture, how Firebase AI Logic is used, a
  no-affiliation note for the ADA and any insurer, the privacy design.
- A release or debug APK for judges, plus testing instructions.
- Final sweep: no keys, tokens, PII, form PDFs, or code lists in the repo or its history.
- **Done when:** a fresh clone builds by following the README.

### Cut order if time runs short

1. Procedure explanations
2. Cloud template mapping

Never cut: on-device extraction, the review screen, PDF filling, and the consent-gated
cloud fallback. Together they are the hybrid story the judges score.

## 9. Risks

| Risk | Fallback |
| --- | --- |
| The model misreads tick marks or handwritten fees | Every value is editable. Try cropping the photo into sections. If still poor, the demo uses a printed, itemized receipt. |
| The hybrid SDK differs from the docs | Pin versions; keep calls behind `ClaimAi`. |
| PdfBox-Android mishandles this form | Draw text and marks at fixed coordinates. |
| On-device quota or busy errors | Backoff and a clear retry state. |
| S25 Ultra has an on-device model after all | Use the simulate toggle for the demo. |

## 10. Reference pages (all opened on Nov 26, 2026)

- Hackathon rules: https://firebasehybridaihackathon.devpost.com/rules
- Hackathon FAQ: https://firebasehybridaihackathon.devpost.com/details/faqs
- Firebase hybrid inference, Android get started: https://firebase.google.com/docs/ai-logic/hybrid/android/get-started
- Firebase hybrid inference, Android configuration options: https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options
- ML Kit GenAI Prompt API, Android: https://developers.google.com/ml-kit/genai/prompt/android/get-started
- Firebase agent skills: https://firebase.google.com/docs/ai-assistance/agent-skills

Firebase agent skills install for Claude Code, as shown on that page:

```
claude plugin marketplace add firebase/agent-skills
claude plugin install firebase@firebase
```

The relevant skill is `firebase-ai-logic-basics`. The hackathon encourages using these skills.

## 11. Open decisions for the user

Ask these at the start of the first session, then record the answers here.

1. **App name and package name.** "Dental Claim Filler" is a placeholder. Until decided,
   use `com.example.dentalclaimfiller` and keep the name in one string resource.
2. **Entry type.** Individual, or on behalf of a company (the rules require employer consent for that).
3. **License.** Apache-2.0 unless the user says otherwise.
4. **Demo receipt style.** A fictional handwritten tick-box receipt, or a printed itemized one.

### Answers (recorded Nov 26, 2026)

1. **Package name:** `org.syntheticdreams.dentalclaimfiller`. App name stays "Dental Claim Filler" for now (one string resource, `app_name`).
2. **Entry type:** Individual.
3. **License:** Apache-2.0.
4. **Demo receipt style:** Fictional handwritten tick-box receipt first; switch the demo to a printed itemized receipt only if M1 shows the model misreads it.

## 12. Kickoff prompt

Paste this into Claude Code from the repo root:

> Read CLAUDE.md, docs/HANDOFF.md, docs/DESIGN.md and docs/claim-form-mapping.json.
> Ask me the open decisions in HANDOFF section 11. Then install the Firebase agent
> skills, check the unverified API points listed in CLAUDE.md against the current
> Firebase docs, and start milestone M0. Stop whenever you reach a step only I can do
> and tell me exactly what to do.
