package dev.beam

/**
 * Whether beaming uses QR codes only.
 *
 * On when the user has chosen it, and always on for a phone with no NFC, because there a tap
 * cannot happen at all. Kept free of Android types so the rule can be tested directly.
 */
object QrPolicy {
    fun qrOnly(chosen: Boolean, hasNfc: Boolean): Boolean = chosen || !hasNfc
}
