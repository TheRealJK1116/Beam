package dev.beam.core.session

import dev.beam.core.model.TransferError
import java.util.Base64

/**
 * The text form of a session token, for a code shown on one phone's screen and scanned by the
 * other. It carries exactly the bytes [SessionTokenCodec] produces for NFC, so there is still
 * one format to get right; this only changes how the bytes are carried.
 */
object SessionTokenText {

    const val PREFIX = "beam:"

    fun encode(token: SessionToken): String =
        PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(SessionTokenCodec.encode(token))

    fun decode(text: String): Result<SessionToken> {
        val body = text.trim().takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
            ?: return Result.failure(
                SessionTokenCodec.TokenException(TransferError.MalformedToken("That is not a Beam code")),
            )
        val bytes = try {
            Base64.getUrlDecoder().decode(body)
        } catch (e: IllegalArgumentException) {
            return Result.failure(
                SessionTokenCodec.TokenException(TransferError.MalformedToken("That Beam code is damaged")),
            )
        }
        return SessionTokenCodec.decode(bytes)
    }
}
