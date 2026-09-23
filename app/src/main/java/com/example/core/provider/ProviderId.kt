package com.example.core.provider

/**
 * Identifier for a Capability Provider.
 */
@JvmInline
value class ProviderId(val value: String) {
    override fun toString(): String = value

    companion object {
        // Model Providers
        val AICORE_LOCAL = ProviderId("provider.model.aicore")
        val LOCAL_ONDEVICE = ProviderId("provider.model.local")
        val CLOUD_REMOTE = ProviderId("provider.model.cloud")

        // Screen Capture Providers
        val MEDIA_PROJECTION = ProviderId("provider.screen.media_projection")
        val PRIVILEGED_SCREEN = ProviderId("provider.screen.privileged")

        // Storage Providers
        val WORKSPACE_FILESYSTEM = ProviderId("provider.files.workspace")
        val STORAGE_ACCESS_FRAMEWORK = ProviderId("provider.files.saf")

        // Hardware & Device Providers
        val CAMERA_HARDWARE = ProviderId("provider.camera.hardware")
        val FLASHLIGHT_CAMERA_MANAGER = ProviderId("provider.device.flashlight")
        val BROWSER_SYSTEM_INTENT = ProviderId("provider.browser.intent")

        // UI & System Providers
        val UI_COMPOSE_IR = ProviderId("provider.ui.ir")
        val SYSTEMUI_PRIVILEGED = ProviderId("provider.systemui.privileged")
        val AUTOMATION_WORK_MANAGER = ProviderId("provider.automation.workmanager")
    }
}
