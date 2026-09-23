package com.example.core.capability

import com.example.core.provider.ProviderId
import com.example.core.security.PermissionRequirement
import com.example.core.security.RiskLevel

/**
 * Factory and standard catalog of foundation capabilities in Blank AI Host.
 */
object StandardCapabilities {

    fun all(): List<Capability> = listOf(
        modelInvoke(),
        uiModify(),
        filesRead(),
        filesWrite(),
        terminalExecute(),
        browserOpen(),
        browserInspect(),
        deviceFlashlight(),
        cameraTakePhoto(),
        screenCapture(),
        automationSchedule(),
        systemUiModify()
    )

    fun modelInvoke(): Capability = Capability(
        id = CapabilityId.MODEL_INVOKE,
        name = "Model Invocation",
        description = "Invoke an intelligence model (local, on-device AICore, or cloud) to reason, synthesize, or chat.",
        inputSchema = CapabilitySchema(
            name = "ModelInput",
            fields = listOf(
                SchemaField("prompt", SchemaDataType.STRING, "User or system prompt"),
                SchemaField("systemInstruction", SchemaDataType.STRING, "System instructions", required = false),
                SchemaField("temperature", SchemaDataType.NUMBER, "Sampling temperature", required = false)
            )
        ),
        outputSchema = CapabilitySchema.singleString("response", "Generated text or stream chunk"),
        requiredPermissions = emptyList(),
        riskLevel = RiskLevel.SAFE,
        executionMode = ExecutionMode.STREAMING,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.CLOUD_REMOTE,
        availableProviderIds = listOf(ProviderId.CLOUD_REMOTE, ProviderId.LOCAL_ONDEVICE, ProviderId.AICORE_LOCAL),
        tags = setOf("ai", "core", "language")
    )

    fun uiModify(): Capability = Capability(
        id = CapabilityId.UI_MODIFY,
        name = "UI Dynamic Mutation",
        description = "Update the host UI intermediate representation document dynamically without APK rebuild.",
        inputSchema = CapabilitySchema(
            name = "UiMutationInput",
            fields = listOf(
                SchemaField("operation", SchemaDataType.STRING, "ADD, REMOVE, UPDATE, CONFIGURE"),
                SchemaField("targetComponentId", SchemaDataType.STRING, "ID of component to mutate"),
                SchemaField("componentPayloadJson", SchemaDataType.STRING, "Declarative JSON representation")
            )
        ),
        outputSchema = CapabilitySchema.singleString("status", "Result status of UI mutation"),
        requiredPermissions = emptyList(),
        riskLevel = RiskLevel.LOW,
        executionMode = ExecutionMode.SYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.UI_COMPOSE_IR,
        tags = setOf("ui", "dynamic", "ir")
    )

    fun filesRead(): Capability = Capability(
        id = CapabilityId.FILES_READ,
        name = "Read File",
        description = "Reads content from the persistent workspace filesystem (/workspace/*).",
        inputSchema = CapabilitySchema.singleString("path", "Relative path in /workspace"),
        outputSchema = CapabilitySchema.singleString("content", "Raw text or base64 file data"),
        requiredPermissions = listOf(PermissionRequirement.WorkspaceScope("/workspace", writeAccess = false)),
        riskLevel = RiskLevel.LOW,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.WORKSPACE_FILESYSTEM,
        tags = setOf("filesystem", "workspace")
    )

    fun filesWrite(): Capability = Capability(
        id = CapabilityId.FILES_WRITE,
        name = "Write File",
        description = "Writes or overwrites content in the persistent workspace filesystem.",
        inputSchema = CapabilitySchema(
            name = "WriteFileInput",
            fields = listOf(
                SchemaField("path", SchemaDataType.STRING, "Relative path in /workspace"),
                SchemaField("content", SchemaDataType.STRING, "Content to write")
            )
        ),
        outputSchema = CapabilitySchema.singleString("bytesWritten", "Number of bytes written"),
        requiredPermissions = listOf(PermissionRequirement.WorkspaceScope("/workspace", writeAccess = true)),
        riskLevel = RiskLevel.MEDIUM,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.WORKSPACE_FILESYSTEM,
        tags = setOf("filesystem", "workspace")
    )

    fun terminalExecute(): Capability = Capability(
        id = CapabilityId.TERMINAL_EXECUTE,
        name = "Terminal Command",
        description = "Executes a sandboxed command inside the workspace runtime environment.",
        inputSchema = CapabilitySchema.singleString("command", "Sandboxed shell/script command"),
        outputSchema = CapabilitySchema.singleString("output", "Standard output and exit code"),
        requiredPermissions = listOf(PermissionRequirement.UserConsent("Execute sandboxed terminal command")),
        riskLevel = RiskLevel.HIGH,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId("provider.terminal.sandbox"),
        tags = setOf("terminal", "tools", "execution")
    )

    fun browserOpen(): Capability = Capability(
        id = CapabilityId.BROWSER_OPEN,
        name = "Open Browser",
        description = "Launches an external web URL or embedded webview target.",
        inputSchema = CapabilitySchema.singleString("url", "Target HTTP/HTTPS URL"),
        outputSchema = CapabilitySchema.singleString("result", "Launch confirmation"),
        requiredPermissions = listOf(PermissionRequirement.NetworkAccess()),
        riskLevel = RiskLevel.LOW,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.BROWSER_SYSTEM_INTENT,
        tags = setOf("web", "browser")
    )

    fun browserInspect(): Capability = Capability(
        id = CapabilityId.BROWSER_INSPECT,
        name = "Inspect Web Resource",
        description = "Fetches and analyzes webpage metadata, DOM, or text content.",
        inputSchema = CapabilitySchema.singleString("url", "Target URL to inspect"),
        outputSchema = CapabilitySchema.singleString("domText", "Sanitized extracted DOM or markdown"),
        requiredPermissions = listOf(PermissionRequirement.NetworkAccess()),
        riskLevel = RiskLevel.LOW,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.BROWSER_SYSTEM_INTENT,
        tags = setOf("web", "inspect")
    )

    fun deviceFlashlight(): Capability = Capability(
        id = CapabilityId.DEVICE_FLASHLIGHT,
        name = "Device Flashlight",
        description = "Toggles the device rear camera flash torch.",
        inputSchema = CapabilitySchema(
            name = "FlashlightInput",
            fields = listOf(
                SchemaField("enabled", SchemaDataType.BOOLEAN, "True to turn on, False to turn off")
            )
        ),
        outputSchema = CapabilitySchema.singleString("state", "New torch state"),
        requiredPermissions = listOf(PermissionRequirement.AndroidPermission("android.permission.CAMERA", "Required for hardware torch control")),
        riskLevel = RiskLevel.LOW,
        executionMode = ExecutionMode.SYNC,
        lifecycleState = CapabilityState.RESTRICTED_MISSING_PERMISSIONS,
        boundProviderId = ProviderId.FLASHLIGHT_CAMERA_MANAGER,
        tags = setOf("device", "hardware")
    )

    fun cameraTakePhoto(): Capability = Capability(
        id = CapabilityId.CAMERA_TAKE_PHOTO,
        name = "Take Photo",
        description = "Captures an image frame using the device camera.",
        inputSchema = CapabilitySchema(
            name = "PhotoInput",
            fields = listOf(
                SchemaField("lensFacing", SchemaDataType.STRING, "BACK or FRONT", required = false, defaultValue = "BACK")
            )
        ),
        outputSchema = CapabilitySchema.singleString("photoPath", "Workspace file path of captured image"),
        requiredPermissions = listOf(PermissionRequirement.AndroidPermission("android.permission.CAMERA", "Required to access camera sensor")),
        riskLevel = RiskLevel.MEDIUM,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.RESTRICTED_MISSING_PERMISSIONS,
        boundProviderId = ProviderId.CAMERA_HARDWARE,
        tags = setOf("device", "camera", "media")
    )

    fun screenCapture(): Capability = Capability(
        id = CapabilityId.SCREEN_CAPTURE,
        name = "Screen Capture",
        description = "Streams or captures frames of the current display surface.",
        inputSchema = CapabilitySchema.EMPTY,
        outputSchema = CapabilitySchema.singleString("frameData", "Base64 or image buffer"),
        requiredPermissions = listOf(PermissionRequirement.UserConsent("User must accept standard Android MediaProjection consent prompt")),
        riskLevel = RiskLevel.HIGH,
        executionMode = ExecutionMode.STREAMING,
        lifecycleState = CapabilityState.RESTRICTED_MISSING_PERMISSIONS,
        boundProviderId = ProviderId.MEDIA_PROJECTION,
        availableProviderIds = listOf(ProviderId.MEDIA_PROJECTION, ProviderId.PRIVILEGED_SCREEN),
        tags = setOf("screen", "display", "media")
    )

    fun automationSchedule(): Capability = Capability(
        id = CapabilityId.AUTOMATION_SCHEDULE,
        name = "Schedule Automation",
        description = "Schedules a trigger, cron, or background task rule in the host.",
        inputSchema = CapabilitySchema(
            name = "ScheduleInput",
            fields = listOf(
                SchemaField("ruleName", SchemaDataType.STRING, "Unique rule name"),
                SchemaField("cronOrDelayMs", SchemaDataType.STRING, "Cron expression or delay millis"),
                SchemaField("actionPayloadJson", SchemaDataType.STRING, "Capability or operation to run")
            )
        ),
        outputSchema = CapabilitySchema.singleString("taskId", "Scheduled task identifier"),
        requiredPermissions = emptyList(),
        riskLevel = RiskLevel.MEDIUM,
        executionMode = ExecutionMode.ASYNC,
        lifecycleState = CapabilityState.AVAILABLE,
        boundProviderId = ProviderId.AUTOMATION_WORK_MANAGER,
        tags = setOf("automation", "scheduler")
    )

    fun systemUiModify(): Capability = Capability(
        id = CapabilityId.SYSTEMUI_MODIFY,
        name = "System UI Modify",
        description = "Interacts with or customizes system-level UI bars or floating overlays where privileged platform hooks exist.",
        inputSchema = CapabilitySchema.singleString("parameters", "Configuration parameters"),
        outputSchema = CapabilitySchema.singleString("result", "Operation status"),
        requiredPermissions = listOf(PermissionRequirement.SystemPrivilege("android.permission.STATUS_BAR_SERVICE")),
        riskLevel = RiskLevel.CRITICAL,
        executionMode = ExecutionMode.SYNC,
        lifecycleState = CapabilityState.RESTRICTED_MISSING_PERMISSIONS,
        boundProviderId = ProviderId.SYSTEMUI_PRIVILEGED,
        tags = setOf("system", "privileged")
    )
}
