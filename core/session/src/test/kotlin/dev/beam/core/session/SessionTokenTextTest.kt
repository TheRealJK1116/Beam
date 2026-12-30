package dev.beam.core.session

import com.google.common.truth.Truth.assertThat
import dev.beam.core.model.DeviceInfo
import dev.beam.core.model.TransportId
import org.junit.Test

class SessionTokenTextTest {

    private val token = SessionToken(
        version = SessionToken.PROTOCOL_VERSION,
        nonce = ByteArray(16) { it.toByte() },
        secret = ByteArray(32) { (it * 7).toByte() },
        transports = listOf(TransportId.WIFI_DIRECT),
        device = DeviceInfo(stableId = "abc123", displayName = "Pixel 9"),
        autoAcceptHint = false,
    )

    @Test
    fun `round trips a token through text`() {
        val decoded = SessionTokenText.decode(SessionTokenText.encode(token)).getOrThrow()
        assertThat(decoded).isEqualTo(token)
    }

    @Test
    fun `the text is URL-safe and starts with the prefix`() {
        val text = SessionTokenText.encode(token)
        assertThat(text).startsWith(SessionTokenText.PREFIX)
        assertThat(text).doesNotMatch(".*[+/=].*")
    }

    @Test
    fun `text without the prefix is refused`() {
        assertThat(SessionTokenText.decode("https://example.com").isFailure).isTrue()
    }

    @Test
    fun `a damaged code is refused rather than thrown`() {
        assertThat(SessionTokenText.decode("beam:!!!not-base64").isFailure).isTrue()
    }
}
