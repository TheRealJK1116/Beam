package dev.beam

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QrPolicyTest {

    @Test
    fun `a phone with no NFC is always QR-only`() {
        assertThat(QrPolicy.qrOnly(chosen = false, hasNfc = false)).isTrue()
        assertThat(QrPolicy.qrOnly(chosen = true, hasNfc = false)).isTrue()
    }

    @Test
    fun `a phone with NFC is QR-only only when the user chose it`() {
        assertThat(QrPolicy.qrOnly(chosen = false, hasNfc = true)).isFalse()
        assertThat(QrPolicy.qrOnly(chosen = true, hasNfc = true)).isTrue()
    }
}
