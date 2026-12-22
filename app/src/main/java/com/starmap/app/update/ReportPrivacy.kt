package com.starmap.app.update

/**
 * Keeps the user's position out of reports. Nothing should log coordinates in the
 * first place; this also catches logs written by older versions, and error messages
 * that quote a request.
 */
object ReportPrivacy {
    private const val REMOVED = "[location removed]"

    /** A number labelled as a coordinate, however few decimals it has. */
    private val labelled =
        Regex("""\b(lat|latitude|lon|lng|long|longitude)(\s*[=:/]\s*|\s+)[-−+]?\d{1,3}(?:[.,]\d+)?""", RegexOption.IGNORE_CASE)

    /**
     * Any other number precise enough to place someone: three or more decimals, or four
     * or more after a decimal comma. Dotted numbers such as versions and IP addresses
     * are left alone. This can remove a harmless number too, which is fine.
     */
    private val precise = Regex("""(?<![\d.])[-−+]?\d{1,3}(?:\.\d{3,}|,\d{4,})(?![\d.]\d|\d)""")

    fun removeLocation(text: String): String =
        precise.replace(labelled.replace(text) { "${it.groupValues[1]}=$REMOVED" }, REMOVED)
}
