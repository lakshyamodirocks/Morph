# Android Host Context & Execution Model

## Android Lifecycle Integration

Blank AI Host operates within Android app lifecycle parameters:
- **Foreground / UI Context**: Jetpack Compose renders the host shell and dynamic UI intermediate representations.
- **Service & Background Context**: Asynchronous long-running capabilities (such as automations or model streaming) run via Kotlin Coroutines bound to appropriate Android lifecycle scopes or foreground services when extended.
- **Security Context**: Android runtime permissions are requested dynamically via standard Android Contracts (`ActivityResultContracts.RequestPermission`). Privileged providers detect capability availability based on device build tags, API levels, and system permissions.
- **Sandboxed File Access**: Workspace data resides in `context.filesDir/workspace` guaranteeing privacy, encryption at rest, and isolation from other apps without broad storage permissions.
