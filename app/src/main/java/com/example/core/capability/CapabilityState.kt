package com.example.core.capability

/**
 * Execution modes determining how a capability runs.
 */
enum class ExecutionMode {
    SYNC,
    ASYNC,
    STREAMING,
    BACKGROUND
}

/**
 * Dynamic lifecycle state of a capability within the host environment.
 */
enum class CapabilityState {
    /** Registered in system, ready for immediate invocation */
    AVAILABLE,
    /** Registered, but requires user/Android runtime permissions to execute */
    RESTRICTED_MISSING_PERMISSIONS,
    /** Disabled by user or security policy */
    DISABLED,
    /** Capability is currently executing an operation */
    EXECUTING,
    /** Missing an underlying hardware feature or provider */
    UNAVAILABLE_HARDWARE
}
