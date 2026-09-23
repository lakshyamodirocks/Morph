# Blank AI Host Capability Directory

## Capability Definition Standard

Every capability must have:
- `id`: Unique dot-notated identifier (e.g., `camera.take_photo`, `device.flashlight`, `screen.capture`, `files.read`, `files.write`, `terminal.execute`, `browser.open`, `browser.inspect`, `ui.modify`, `model.invoke`, `automation.schedule`, `systemui.modify`)
- `name`: Human-readable name
- `description`: Plain text functional description
- `inputSchema`: Structured schema defining accepted parameters
- `outputSchema`: Structured schema defining returned values
- `requiredPermissions`: List of Android/System permissions and scopes
- `riskLevel`: Risk classification (`SAFE`, `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`)
- `executionMode`: (`SYNC`, `ASYNC`, `STREAMING`, `BACKGROUND`)
- `lifecycleState`: (`UNREGISTERED`, `AVAILABLE`, `RESTRICTED_MISSING_PERMISSIONS`, `DISABLED`, `EXECUTING`)
- `provider`: Reference to currently bound provider

## Initial Standard Capabilities Registry

| Capability ID | Risk Level | Execution Mode | Required Permissions |
|---|---|---|---|
| `model.invoke` | SAFE / LOW | STREAMING | None (or INTERNET for cloud) |
| `ui.modify` | LOW | SYNC | None |
| `files.read` | LOW | ASYNC | None (Workspace) / Storage |
| `files.write` | MEDIUM | ASYNC | None (Workspace) / Storage |
| `browser.open` | LOW | ASYNC | INTERNET |
| `browser.inspect` | LOW | ASYNC | INTERNET |
| `device.flashlight` | LOW | SYNC | CAMERA (Hardware control) |
| `camera.take_photo` | MEDIUM | ASYNC | CAMERA |
| `screen.capture` | HIGH | STREAMING | MediaProjection token / Privileged |
| `automation.schedule`| MEDIUM | ASYNC | POST_NOTIFICATIONS / Alarm |
| `terminal.execute` | HIGH | ASYNC | Workspace sandbox token |
| `systemui.modify` | CRITICAL | SYNC | Privileged / System privilege |
