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

    /** The cloud fallback: one request with both parts, so the photo is sent once. */
    const val FULL = HEADER + " Then list the procedures. " + PROCEDURES

    /** Procedure explanations. Only the code and the description from the receipt go in. */
    fun explain(code: String, description: String): String =
        "In one plain sentence of at most 20 words, explain to a patient what this dental " +
            "procedure is. Do not give advice or prices. Procedure: $code $description"
}
