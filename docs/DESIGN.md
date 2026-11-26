# Design spec

Six screens, designed at 390 x 844. The exact markup, styles, and copy are in
`docs/design-source/*.dc.html`; this file is the summary to build from. Implement in
Jetpack Compose with Material 3 components restyled to these tokens.

## Principles

- Calm and clinical: flat cards, hairline borders, no gradients, no shadows.
- Blue means "on this phone". Orange is reserved for anything that goes to the cloud.
  Never use orange for a generic warning.
- Red is only for validation errors, always with an icon and text, never colour alone.
- Touch targets are at least 44 dp (Material's 48 dp is fine).
- No emoji. Icons are simple 1.8 px stroke outlines.

## Colour tokens

| Token | Hex | Use |
| --- | --- | --- |
| ground | `#F3F5F7` | Screen background |
| surface | `#FFFFFF` | Cards, inputs |
| ink | `#10243A` | Primary text, dark hero card, logo check mark |
| inkSoft | `#3B4854` | Long body text |
| muted | `#55616D` | Labels, secondary text |
| border | `#D9DFE6` | Card borders |
| borderStrong | `#B9C3CE` | Input and secondary button borders |
| divider | `#E6EAEF` | Lines inside cards |
| primary | `#1F5FBF` | Primary buttons, links, on-device status |
| primaryTint | `#EAF1FB` | On-device chips and badges |
| cloud | `#9A4508` | Cloud buttons, cloud labels |
| cloudTint | `#FFF1E3` | Cloud badges |
| error | `#B3261E` | Error text and input border |
| errorTint | `#FCEEEC` | Error banner background (text `#8C1D18`) |
| onDark | `#D5DEE8` | Secondary text on the ink card |

## Type

- Headings: Space Grotesk 700. Screen title 24 sp (Home title 30 sp), big numbers 20 to 26 sp, letter spacing -0.02 em.
- Body: Inter. 16 sp body, 15 sp list text and inputs, 13 sp labels and captions.
- Section labels: Inter 600, 13 sp, uppercase, letter spacing 0.06 em, `muted`.
- Both fonts are under the SIL Open Font License. Bundle the font files in `res/font`
  with their licence text rather than fetching them at runtime.

## Shape and spacing

- Screen padding 20 dp; vertical gap between blocks 14 to 20 dp.
- Cards: radius 14 dp (hero card 18 dp), 1 dp `border`, padding 14 to 16 dp.
- Inputs: height 46 dp, radius 10 dp, 1 dp `borderStrong`; error state 2 dp `error`.
- Buttons: height 52 dp, radius 14 dp. Primary is filled `primary` with white text.
  Secondary is `surface` with a 1 dp `borderStrong` border. Text buttons are 44 dp high.
- Chips and badges: radius 8 to 12 dp, tinted background, 12 to 14 sp medium text.

## Logo

A white tooth with an ink check mark on a `primary` tile. Files are in
`handoff-assets/icons/`: adaptive icon vector drawables in `res/`, a 512 px PNG, and
`logo-icon.svg`. On the Home screen the mark sits in a 40 dp tile with 10 dp radius,
left of the title.

## Fictional sample data

Use only this data in fixtures, previews, screenshots, and the demo.

- Subscriber: Jordan Avery, born 01/15/1980, subscriber ID SAMPLE-48213, group 00000, employer Example Co.
- Family: Sam Avery (spouse), Riley Avery (dependent child)
- Dentists: Maple Street Dental, Lakeside Dental
- Sample claim: Sam Avery, 11/24/2026, D0120 Periodic exam $70.00, D1110 Adult prophy $120.00, total $190.00

## Screens

### Home (`Main.dc.html`)

- Header: logo tile, title "Claims", and an icon button (shield with check) that opens Where your data goes.
- Status chip on `primaryTint`: lock icon, "Receipts are read on this phone". When no
  on-device model is available, the chip changes to the cloud colours and says so.
- Hero card on `ink`: heading "New claim", one line of help text, a white primary button
  "Photograph a receipt" with a camera icon, and a text button "Choose from gallery".
- Section "Recent claims": one row per claim with patient name, dentist and date on
  the left, amount and status on the right. Status is "PDF ready" in `primary` or
  "2 issues to fix" in `error`. A ready claim opens PDF ready; a draft opens Review.
- Footer row: person icon, "Profile and claim form", subscriber name; opens Profile setup.

### Review claim (`Review.dc.html`)

- Back arrow and title.
- Receipt strip: photo thumbnail, dentist name, "Read on this phone" (or "Read in the
  cloud" in the cloud colour), and a "View" button that shows the photo full screen.
- Two inputs side by side: Patient (dropdown of the subscriber and family members) and Date of service.
- Input "Dentist NPI (box 54)" with an inline error: "11 digits entered. An NPI has exactly 10."
- Card "Procedures": one row per line with code and description, a one-sentence plain
  explanation beneath, and the fee on the right. The footer shows a check with "Fees
  add up to the total" and the total in large type. Rows are editable; rows can be added and removed.
- Error banner on `errorTint` with a "Fix" action, for example "Box 18 says Self, but
  Sam Avery is not the subscriber."
- Bottom: primary button "Generate PDF" and a caption with the number of issues left.
  The button is disabled while errors remain.

### PDF ready (`Done.dc.html`)

- Back arrow and title "Claim form ready".
- Summary card: a page thumbnail, patient, date, total in large type, form version, and "23 boxes filled, 0 issues".
- Card "Before you mail it", numbered: sign box 36; leave box 37 unsigned because you
  already paid the dentist; attach a copy of the receipt.
- Chip: "Receipt photo deleted. No data was sent anywhere." Reflect what actually
  happened: if the cloud fallback was used, say that the photo was sent once.
- Buttons: "Share PDF" (primary), "Print" (secondary), "Edit this claim" (text).

### Cloud consent (`Consent.dc.html`)

Shown before any cloud extraction, for every receipt.

- Close button, a cloud icon in a `cloudTint` tile.
- Title "This phone can't read receipts on its own" and one paragraph explaining the choice.
- Card with two parts: "Sent to the cloud, once" (the receipt photo and what is printed
  on it) in the cloud colour, and "Stays on this phone" (profile, subscriber ID, dates
  of birth, the finished form) in `primary`.
- Caption: "You'll be asked again for every receipt. Nothing is sent unless you choose it here."
- Buttons: "Send this photo once" (filled `cloud`), "Enter values by hand" (secondary), "Where your data goes" (text).

### Where your data goes (`Privacy.dc.html`)

- Back arrow and title.
- Status card on `ink`: "On-device model" and its state ("Ready on this phone", "Downloading", or "Not available").
- A card listing the four features with a badge each: Reading the receipt (This phone),
  Explaining a procedure (Phone first), Matching a new claim form (Cloud), Checking and
  filling the form (No AI). One plain sentence under each says what is sent.
- Settings card: a switch "Delete receipt photo after the PDF is made" (on by default),
  and, in debug builds only, "Demo: act as a phone with no on-device model".

### Profile setup (`Setup.dc.html`)

- Back arrow, title "Your details", caption "Entered once, kept on this phone".
- Inputs: Subscriber name (box 12), Date of birth, Subscriber ID, Group number,
  Employer. The form also needs the subscriber's address and gender, and each family
  member's date of birth and gender; add those fields in the same style.
- Card "Covered family members": one row per person with relationship, and "Add a family member".
- Card "Claim form imported" with the form version and matched field count, and a "Replace" button.
- Primary button "Save details".

## States the designs do not show

Build these in the same style: first-run empty Home, extraction in progress, model
downloading, model busy with retry, extraction failed, offline while a cloud step is
needed, and the saved-dentist editor (name, address, phone, licence number, NPI).
