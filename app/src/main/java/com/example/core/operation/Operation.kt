package com.example.core.operation

import java.util.UUID

/**
 * Atomic operation representing an audited, reversible state modification.
 */
data class Operation(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val actor: Actor,
    val type: OperationType,
    val targetEntity: String,
    val reason: String,
    val beforeState: Any? = null,
    val afterState: Any? = null,
    val permissionContext: String? = null,
    val metadata: Map<String, String> = emptyMap()
)
