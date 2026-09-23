package com.example.core.capability

/**
 * Strongly-typed unique identifier for system capabilities.
 * Follows the dot-notated domain.action convention (e.g. "camera.take_photo").
 */
@JvmInline
value class CapabilityId(val value: String) {
    override fun toString(): String = value

    companion object {
        // Standard Capabilities as specified in the architecture brief
        val CAMERA_TAKE_PHOTO = CapabilityId("camera.take_photo")
        val DEVICE_FLASHLIGHT = CapabilityId("device.flashlight")
        val SCREEN_CAPTURE = CapabilityId("screen.capture")
        val FILES_READ = CapabilityId("files.read")
        val FILES_WRITE = CapabilityId("files.write")
        val TERMINAL_EXECUTE = CapabilityId("terminal.execute")
        val BROWSER_OPEN = CapabilityId("browser.open")
        val BROWSER_INSPECT = CapabilityId("browser.inspect")
        val UI_MODIFY = CapabilityId("ui.modify")
        val MODEL_INVOKE = CapabilityId("model.invoke")
        val AUTOMATION_SCHEDULE = CapabilityId("automation.schedule")
        val SYSTEMUI_MODIFY = CapabilityId("systemui.modify")
    }
}
