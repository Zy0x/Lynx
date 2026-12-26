package com.noir.lynx.receiver

/**
 * Non-exported receiver for internal Lynx charging actions.
 */
class LynxInternalPowerReceiver : LynxPowerReceiver() {
    override val allowCustomActions: Boolean = true
}
