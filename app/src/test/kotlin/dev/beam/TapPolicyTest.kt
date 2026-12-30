package dev.beam

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TapPolicyTest {

    @Test
    fun `a tap is accepted with the screen on whatever the setting`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = false, screenOn = true)).isTrue()
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = true, screenOn = true)).isTrue()
    }

    @Test
    fun `a tap is accepted with the screen off when the setting is on`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = true, screenOn = false)).isTrue()
    }

    @Test
    fun `a tap is refused with the screen off when the setting is off`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = false, screenOn = false)).isFalse()
    }
}
