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

    @Test
    fun `a tap on a locked phone is refused when the setting is off`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = false, screenOn = true, locked = true))
            .isFalse()
    }

    @Test
    fun `a tap on a locked phone is accepted when the setting is on`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = true, screenOn = true, locked = true))
            .isTrue()
    }

    @Test
    fun `an unlocked phone with the screen on is accepted whatever the setting`() {
        assertThat(TapPolicy.screenStateAllows(screenOffReceivingEnabled = false, screenOn = true, locked = false))
            .isTrue()
    }
}
