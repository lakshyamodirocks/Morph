package com.example.core.provider

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import com.example.core.capability.CapabilityId
import com.example.core.workspace.WorkspaceManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Provider for reading and writing files inside the persistent /workspace hierarchy.
 */
class WorkspaceFileProvider(
    private val workspaceManager: WorkspaceManager
) : CapabilityProvider {
    override val providerId: ProviderId = ProviderId.WORKSPACE_FILESYSTEM
    override val name: String = "Workspace Filesystem Provider"
    override val description: String = "Provides sandboxed file read/write operations within /workspace"
    override val supportedCapabilities: Set<CapabilityId> = setOf(
        CapabilityId.FILES_READ,
        CapabilityId.FILES_WRITE
    )

    override fun isAvailable(context: ExecutionContext): Boolean = true

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        return when (capabilityId) {
            CapabilityId.FILES_READ -> {
                val path = input["path"] as? String ?: return CapabilityResult.Failure("Missing 'path' parameter")
                val content = workspaceManager.readFile(path)
                if (content != null) {
                    CapabilityResult.Success(mapOf("content" to content), rawText = content)
                } else {
                    CapabilityResult.Failure("File not found at path: $path")
                }
            }
            CapabilityId.FILES_WRITE -> {
                val path = input["path"] as? String ?: return CapabilityResult.Failure("Missing 'path' parameter")
                val content = input["content"] as? String ?: ""
                val file = workspaceManager.writeFile(path, content)
                CapabilityResult.Success(
                    mapOf("path" to file.path, "bytesWritten" to file.sizeBytes),
                    rawText = "Wrote ${file.sizeBytes} bytes to ${file.path}"
                )
            }
            else -> CapabilityResult.Failure("Unsupported capability: $capabilityId")
        }
    }
}

/**
 * Provider for toggling the device rear camera flash torch.
 */
class FlashlightProvider(
    private val context: Context? = null
) : CapabilityProvider {
    override val providerId: ProviderId = ProviderId.FLASHLIGHT_CAMERA_MANAGER
    override val name: String = "CameraManager Torch Provider"
    override val description: String = "Controls device hardware flashlight via Android CameraManager"
    override val supportedCapabilities: Set<CapabilityId> = setOf(CapabilityId.DEVICE_FLASHLIGHT)

    private var isTorchOn = false

    override fun isAvailable(context: ExecutionContext): Boolean {
        if (this.context == null) return false
        val cameraManager = this.context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        return try {
            cameraManager.cameraIdList.any { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        val targetState = input["enabled"] as? Boolean ?: !isTorchOn
        val cameraManager = this.context?.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return CapabilityResult.Failure("CameraManager not available on this device context")

        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return CapabilityResult.Failure("No camera with flash unit found")

            cameraManager.setTorchMode(cameraId, targetState)
            isTorchOn = targetState
            CapabilityResult.Success(
                mapOf("torchState" to if (isTorchOn) "ON" else "OFF"),
                rawText = "Flashlight torch set to: ${if (isTorchOn) "ON" else "OFF"}"
            )
        } catch (t: Throwable) {
            CapabilityResult.Failure("Failed to toggle flashlight: ${t.message}", t)
        }
    }
}

/**
 * Provider for opening web URLs via Android Intent.
 */
class BrowserIntentProvider(
    private val context: Context? = null
) : CapabilityProvider {
    override val providerId: ProviderId = ProviderId.BROWSER_SYSTEM_INTENT
    override val name: String = "Browser Intent Provider"
    override val description: String = "Opens web resources via system browser or custom tabs"
    override val supportedCapabilities: Set<CapabilityId> = setOf(
        CapabilityId.BROWSER_OPEN,
        CapabilityId.BROWSER_INSPECT
    )

    override fun isAvailable(context: ExecutionContext): Boolean = true

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        val url = input["url"] as? String ?: return CapabilityResult.Failure("Missing 'url' parameter")
        return when (capabilityId) {
            CapabilityId.BROWSER_OPEN -> {
                if (this.context != null) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        this.context.startActivity(intent)
                        CapabilityResult.Success(mapOf("launched" to true, "url" to url), "Opened $url")
                    } catch (t: Throwable) {
                        CapabilityResult.Failure("Failed to launch browser: ${t.message}", t)
                    }
                } else {
                    CapabilityResult.Success(mapOf("simulated" to true, "url" to url), "Prepared URL $url")
                }
            }
            CapabilityId.BROWSER_INSPECT -> {
                CapabilityResult.Success(
                    mapOf("url" to url, "status" to "INSPECTED"),
                    "Resource inspection placeholder for $url"
                )
            }
            else -> CapabilityResult.Failure("Unsupported capability: $capabilityId")
        }
    }
}

/**
 * Provider contract for standard Android MediaProjection screen capture.
 */
class MediaProjectionProvider : CapabilityProvider {
    override val providerId: ProviderId = ProviderId.MEDIA_PROJECTION
    override val name: String = "MediaProjection Screen Provider"
    override val description: String = "Standard Android MediaProjection screen recording/capture harness"
    override val supportedCapabilities: Set<CapabilityId> = setOf(CapabilityId.SCREEN_CAPTURE)

    override fun isAvailable(context: ExecutionContext): Boolean = true

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        // MediaProjection requires user intent confirmation token from Activity
        return CapabilityResult.Failure(
            "MediaProjection requires interactive token from MediaProjectionManager.startActivityForResult"
        )
    }

    override fun stream(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): Flow<CapabilityResult> = flow {
        emit(CapabilityResult.Failure("Screen capture stream requires active MediaProjection token"))
    }
}

/**
 * Provider contract for privileged system UI / ROM integrations.
 */
class PrivilegedSystemUiProvider : CapabilityProvider {
    override val providerId: ProviderId = ProviderId.SYSTEMUI_PRIVILEGED
    override val name: String = "Privileged System UI Provider"
    override val description: String = "Clean interface for system-privileged or custom-ROM SystemUI hooks"
    override val supportedCapabilities: Set<CapabilityId> = setOf(CapabilityId.SYSTEMUI_MODIFY)

    override fun isAvailable(context: ExecutionContext): Boolean = false // Gated until elevated build environment

    override suspend fun execute(
        capabilityId: CapabilityId,
        input: Map<String, Any?>,
        context: ExecutionContext
    ): CapabilityResult {
        // Honest compliance: SystemUI modification must NOT be implemented through exploits or undocumented bypasses
        return CapabilityResult.Failure(
            "SystemUI modification is restricted: Device lacks system platform signature and elevated ROM privileges"
        )
    }
}
