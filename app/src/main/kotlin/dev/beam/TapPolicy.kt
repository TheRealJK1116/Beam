package dev.beam

/**
 * Decides whether a tap may start a receive, given the device state at the moment of the tap.
 *
 * Kept free of Android types so the rule can be tested directly. The caller reads the screen
 * state from PowerManager.isInteractive and the lock from KeyguardManager.isDeviceLocked. Both
 * are cheap enough for the HCE binder thread.
 */
object TapPolicy {

    /**
     * With screen-off receiving switched off, a tap is refused unless the screen is on and the
     * phone is unlocked. The setting covers both cases: a locked phone with the screen lit is
     * refused too, because the user asked for the setting to control receiving on a locked phone.
     *
     * The HCE service stays reachable while locked (`requireDeviceUnlock="false"`), so this rule
     * is what decides. Turning the setting on lets a locked phone take a tap.
     */
    fun screenStateAllows(
        screenOffReceivingEnabled: Boolean,
        screenOn: Boolean,
        locked: Boolean = false,
    ): Boolean = (screenOn && !locked) || screenOffReceivingEnabled
}
