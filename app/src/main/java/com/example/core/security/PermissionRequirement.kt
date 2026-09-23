package com.example.core.security

/**
 * Requirements that must be satisfied prior to invoking a capability.
 */
sealed interface PermissionRequirement {
    /** Standard Android runtime permission (e.g. android.permission.CAMERA) */
    data class AndroidPermission(val permission: String, val rationale: String) : PermissionRequirement

    /** System or privileged platform signature requirement (e.g. SystemUI access) */
    data class SystemPrivilege(val privilegeName: String, val minApiLevel: Int = 24) : PermissionRequirement

    /** Explicit interactive user consent per execution */
    data class UserConsent(val message: String) : PermissionRequirement

    /** Scoped filesystem permission within the workspace */
    data class WorkspaceScope(val pathPattern: String, val writeAccess: Boolean = false) : PermissionRequirement

    /** Network scope requirement */
    data class NetworkAccess(val domain: String? = null) : PermissionRequirement
}
