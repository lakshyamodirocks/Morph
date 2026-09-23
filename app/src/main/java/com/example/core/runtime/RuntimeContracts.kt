package com.example.core.runtime

/**
 * Types of sandboxed execution runtimes supported by the host.
 */
enum class RuntimeType {
    WEB,
    SCRIPTING,
    NATIVE
}

enum class RuntimeLifecycleState {
    UNINITIALIZED,
    READY,
    RUNNING,
    PAUSED,
    TERMINATED,
    ERROR
}

/**
 * Sandbox security policy enforced for an execution runtime.
 */
data class SandboxPolicy(
    val allowNetwork: Boolean = false,
    val allowWorkspaceWrite: Boolean = false,
    val memoryLimitBytes: Long = 64 * 1024 * 1024,
    val executionTimeoutMs: Long = 10_000
)

data class RuntimeExecutionResult(
    val exitCode: Int,
    val standardOutput: String,
    val standardError: String = "",
    val executionDurationMs: Long = 0
)

/**
 * Isolated runtime contract.
 */
interface ExecutionRuntime {
    val runtimeId: String
    val type: RuntimeType
    val state: RuntimeLifecycleState
    val policy: SandboxPolicy

    suspend fun initialize(): Boolean
    suspend fun executeScript(script: String, environment: Map<String, String> = emptyMap()): RuntimeExecutionResult
    suspend fun terminate()
}
