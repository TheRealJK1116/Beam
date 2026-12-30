package dev.beam

/**
 * Decides whether a tap may start a receive, given the screen state at the moment of the tap.
 *
 * Kept free of Android types so the rule can be tested directly. The caller reads the screen
 * state from PowerManager.isInteractive, which is cheap enough for the HCE binder thread.
 */
object TapPolicy {

    /**
     * With screen-off receiving switched off, a tap is refused unless the screen is on. A
     * locked phone with its screen still lit is allowed, because a person can see the prompt.
     */
    fun screenStateAllows(screenOffReceivingEnabled: Boolean, screenOn: Boolean): Boolean =
        screenOn || screenOffReceivingEnabled
}
