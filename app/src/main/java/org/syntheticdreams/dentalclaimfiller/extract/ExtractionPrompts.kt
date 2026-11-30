package org.syntheticdreams.dentalclaimfiller.extract

/**
 * Prompts for the two extraction requests (HANDOFF section 6). They contain no user data;
 * the receipt goes in as the image. Kept short: the on-device limit of 4,000 tokens covers
 * the image, the prompt, the schema and the answer together.
 */
object ExtractionPrompts {
    const val HEADER =
        "This photo is a receipt from a dental office. Read the date of service, the patient " +
            "name, the dentist or practice name, address, phone and license number, and the " +
            "total charged. Copy each value as printed. Use an empty string for anything that " +
            "is not on the receipt."

    const val PROCEDURES =
        "This photo is a receipt from a dental office. Many such receipts print a list of " +
            "every procedure, and the dentist ticks or slashes the box next to the ones done " +
            "and writes the fee on that row. Return only the rows that are ticked, slashed, " +
            "circled or have a fee written on them. Do not return unmarked printed rows. For " +
            "each row give the procedure code (D and four digits), the description as printed " +
            "and the fee."

    /** One strip of a receipt read in parts. A strip may show only the letterhead or the totals. */
    const val PROCEDURES_PART =
        "This picture is one strip cut from a receipt from a dental office. A strip may show " +
            "part of the list of procedures, or only the office's details or the totals. Many " +
            "such receipts print every procedure, and the dentist ticks or slashes the box " +
            "next to the ones done and writes the fee on that row. Return only the rows in " +
            "this strip that are ticked, slashed, circled or have a fee on them. Do not return " +
            "unmarked printed rows, totals or payments. If the strip has no such rows, return " +
            "an empty list. For each row give the procedure code (D and four digits), the " +
            "description as printed and the fee."

    /** Only the rows with a fee written on them, cut out of the photo and stacked ([PricedRows]). */
    const val PROCEDURES_ROWS =
        "This picture shows rows cut out of a receipt from a dental office. Each row is one " +
            "procedure that was done: a tick box, the procedure code (D and four digits), the " +
            "description as printed, and at the end of the row the fee, written by hand on a " +
            "line. Return every row, top to bottom, with its code, its description and its " +
            "fee. Copy the fee as written; the printed lines over and under it are not part " +
            "of its digits."

    /** The cloud fallback: one request with both parts, so the photo is sent once. */
    const val FULL = HEADER + " Then list the procedures. " + PROCEDURES

    /** Your details from the front of an insurance card. */
    const val INSURANCE_CARD =
        "This photo is a dental or health insurance member ID card. Read the member's first " +
            "and last name, the member or subscriber ID, the group number and the group or " +
            "employer name. Copy each value as printed. Use an empty string for anything that " +
            "is not on the card."

    /** Your details from a driver's license. The license number is not asked for. */
    const val DRIVER_LICENSE =
        "This photo is a US driver's license or state ID card. US licenses number the name " +
            "lines: line 1 is the family (last) name and line 2 is the given (first) name. Read " +
            "the last name, the first name, the date of birth, the sex, and the home address " +
            "split into street, city, state and ZIP. Copy each value as printed. Use an empty " +
            "string for anything that is not on the card."

    /** Procedure explanations. Only the code and the description from the receipt go in. */
    fun explain(code: String, description: String): String =
        "In one plain sentence of at most 20 words, explain to a patient what this dental " +
            "procedure is. Do not give advice or prices. Procedure: $code $description"
}
