# Trying Dental Claim Filler

These steps take about ten minutes. Use made-up details: the examples below are the
fictional Avery family the project uses everywhere.

## Install

Download `dental-claim-filler-1.0.0-debug.apk` from the
[release page](https://github.com/probert100/dental-claim-filler/releases/latest) and install it
with `adb install -r dental-claim-filler-1.0.0-debug.apk`, or open it on the phone and allow
the install. It is a debug build on purpose: it includes the demo switch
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
- Or fill them in from photos: the release page has a fictional `sample-insurance-card.png`
  and `sample-driver-license.png`. Next to **Insurance card** and **Driver's license**, tap
  **Gallery** (or **Photo**) and pick each one. The fields fill in, and a note says which
  ones and whether they were read on the phone or in the cloud. The license's number is
  printed on the sample but is never read.
- Tap **Save details**.

## 2. Import a blank claim form

The app does not include the ADA claim form. Download the blank, fillable ADA Dental Claim
Form (2019 version) PDF from a dental insurer's website, then on Your details tap
**Import** on the claim form card and pick the file.

The card shows how many of the form's fields the app recognises. If your copy names its
fields differently, tap **Match the fields in the cloud**. Only the blank form's field
names are sent.

## 3. Photograph a receipt

The release page has a fictional sample receipt, `sample-receipt.png`: Maple Street Dental,
patient Sam Avery, 11/24/2026, three procedures, $255.00. Print it or show it on another
screen. Other itemized dental receipts work too. Long, crowded tick-box forms are hard for
the on-device model: scan them close up with your camera's document mode, if it has one,
and pick the scan from the gallery (Home shows this tip). Or read them in parts from the
review screen (section 4).

On Home, tap **Photograph a receipt** (or **Choose from gallery** if you saved the image to
the phone).

- With Gemini Nano, "Reading on this phone" runs in two steps, then the review opens.
- Without it, the consent screen explains what would be sent. Tap **Send this photo once**
  to read it in the cloud, or **Enter values by hand**.

With the sample, the review should show Sam Avery as the patient, 11/24/2026, D0120, D0274
and D1110 with fees of $70.00, $65.00 and $120.00, and "Fees add up to the total".

No receipt at hand? Pick any photo and choose **Enter values by hand**.

## 4. Review and fix

- The receipt strip says "Read on this phone" or "Read in the cloud".
- Each procedure has a short explanation, labelled "On this phone" or "Cloud".
- **Turn the photo and read again** opens the photo: turn it either way, pinch or double-tap
  to zoom in (only the part in view is read), and switch on **Read in parts** for a long or
  faint receipt. The photo is then cleaned up and read a few rows at a time; the reading
  screen shows "part 2 of 3". With the sample this takes 10 to 13 seconds and gives the
  same three lines. On a tick-box receipt with a printed line for each fee, only the rows
  with a fee written on them are read, and the review asks you to check the handwritten
  fees against the photo.
- The dentist's NPI (box 54) is not read from receipts, so it starts empty and red. The
  sample prints it: type `1234567893`. Try an 11-digit number first: the field says "11
  digits entered. An NPI has exactly 10." and **Generate PDF** stays disabled until you fix
  it. Next time, the saved dentist fills it in.
- Try the box 18 rule: switch **Patient** to Jordan Avery. The receipt names Sam, so a
  banner says "Box 18 says Self, but Sam Avery is not the subscriber.", and **Fix** switches
  back to Sam.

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
