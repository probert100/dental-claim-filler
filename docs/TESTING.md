# Trying Dental Claim Filler

These steps take about ten minutes. Use made-up details: the examples below are the
fictional Avery family the project uses everywhere.

## Install

Install the APK from the release page with `adb install -r app-debug.apk`, or open it on the
phone and allow the install. It is a debug build on purpose: it includes the demo switch
described below.

What you see depends on the phone:

- **A phone with Gemini Nano** (for example a Pixel 11): receipts are read on the phone. Home
  says "Receipts are read on this phone" in blue. This works in airplane mode.
- **Any other phone or an emulator:** Home says "This phone can't read receipts" in orange,
  and each receipt goes through the cloud consent screen.

## 1. Enter your details

Tap **Profile and claim form** at the bottom of Home.

- Subscriber: Jordan Avery, born 01/15/1980, subscriber ID SAMPLE-48213, group 00000,
  employer Example Co., any address.
- Add a family member: Sam Avery, spouse.
- Tap **Save details**.

## 2. Import a blank claim form

The app does not include the ADA claim form. Download the blank, fillable ADA Dental Claim
Form (2019 version) PDF from a dental insurer's website, then on Your details tap
**Import** on the claim form card and pick the file.

The card shows how many of the form's fields the app recognises. If your copy names its
fields differently, tap **Match the fields in the cloud**. Only the blank form's field
names are sent.

## 3. Photograph a receipt

On Home, tap **Photograph a receipt** (or **Choose from gallery**). Any itemized dental
receipt works, printed or handwritten with ticked rows.

- With Gemini Nano, "Reading on this phone" runs in two steps, then the review opens.
- Without it, the consent screen explains what would be sent. Tap **Send this photo once**
  to read it in the cloud, or **Enter values by hand**.

No receipt at hand? Pick any photo and choose **Enter values by hand**.

## 4. Review and fix

- The receipt strip says "Read on this phone" or "Read in the cloud".
- Each procedure has a short explanation, labelled "On this phone" or "Cloud".
- Try an error: type an 11-digit number in **Dentist NPI**. The field turns red ("11 digits
  entered. An NPI has exactly 10.") and **Generate PDF** is disabled until you fix it.
- Try the box 18 rule: if the receipt names Sam Avery but the patient is Jordan, a banner
  says so, and **Fix** picks the right person.

## 5. Generate and share

Tap **Generate PDF**. The next screen shows page 1 of the filled form, the boxes filled, the
steps before mailing, and a note saying what happened to the photo and whether anything
left the phone. Use **Share PDF** or **Print**.

## 6. See where the data goes

Tap the shield icon on Home. You see the on-device model's status, which features use the
phone or the cloud, and two switches:

- **Delete receipt photo after the PDF is made** (on by default).
- **Demo: act as a phone with no on-device model.** On a phone with Gemini Nano, turn it
  on and photograph a receipt to see the cloud consent flow.

## Things worth checking

- **Airplane mode** with Gemini Nano: reading and filling still work, and explanations come
  from the phone.
- **Airplane mode** without it: after "Send this photo once", the app says the phone is
  offline and the photo was not sent.
- **Restart the app:** claims and your details are still there. They are stored encrypted.
