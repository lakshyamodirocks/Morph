package com.example.core.operation

import com.example.core.security.AuthorizationDecision
import com.example.core.security.SecurityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Result of an operation execution.
 */
sealed interface OperationResult {
    data class Success(val operation: Operation, val message: String) : OperationResult
    data class Rejected(val reason: String, val decision: AuthorizationDecision) : OperationResult
    data class Failed(val operation: Operation, val error: String, val throwable: Throwable? = null) : OperationResult
}

/**
 * Operation Engine contract providing execution, audit, and undo/rollback.
 */
interface OperationEngine {
    val history: StateFlow<List<Operation>>
    val undoStack: StateFlow<List<Operation>>

    suspend fun execute(
        operation: Operation,
        tokens: Set<String> = emptySet(),
        applyAction: suspend (Operation) -> Boolean
    ): OperationResult

    suspend fun undo(
        revertAction: suspend (Operation) -> Boolean
    ): OperationResult
}

/**
 * Default implementation of OperationEngine with thread safety and audit history.
 */
class DefaultOperationEngine(
    private val securityManager: SecurityManager
) : OperationEngine {

    private val mutex = Mutex()

    private val _history = MutableStateFlow<List<Operation>>(emptyList())
    override val history: StateFlow<List<Operation>> = _history.asStateFlow()

    private val _undoStack = MutableStateFlow<List<Operation>>(emptyList())
    override val undoStack: StateFlow<List<Operation>> = _undoStack.asStateFlow()

    override suspend fun execute(
        operation: Operation,
        tokens: Set<String>,
        applyAction: suspend (Operation) -> Boolean
    ): OperationResult = mutex.withLock {
        // 1. Authorization check
        val decision = securityManager.checkOperationAuthorization(operation, tokens)
        if (decision !is AuthorizationDecision.Granted) {
            return OperationResult.Rejected(
                reason = "Operation rejected by SecurityManager: $decision",
                decision = decision
            )
        }

        // 2. Perform the action
        return try {
            val success = applyAction(operation)
            if (success) {
                _history.value = listOf(operation) + _history.value
                _undoStack.value = listOf(operation) + _undoStack.value
                OperationResult.Success(operation, "Operation ${operation.type} on ${operation.targetEntity} succeeded.")
            } else {
                OperationResult.Failed(operation, "Action failed to apply")
            }
        } catch (t: Throwable) {
            OperationResult.Failed(operation, t.message ?: "Unknown error", t)
        }
    }

    override suspend fun undo(revertAction: suspend (Operation) -> Boolean): OperationResult = mutex.withLock {
        val stack = _undoStack.value
        if (stack.isEmpty()) {
            return OperationResult.Rejected(
                reason = "Undo stack is empty",
                decision = AuthorizationDecision.Denied("No operations to undo")
            )
        }

        val lastOp = stack.first()
        return try {
            val success = revertAction(lastOp)
            if (success) {
                _undoStack.value = stack.drop(1)
                val undoOp = lastOp.copy(
                    type = OperationType.UPDATE,
                    reason = "Undo of ${lastOp.id}: ${lastOp.reason}",
                    beforeState = lastOp.afterState,
                    afterState = lastOp.beforeState
                )
                _history.value = listOf(undoOp) + _history.value
                OperationResult.Success(undoOp, "Undone ${lastOp.type} on ${lastOp.targetEntity}")
            } else {
                OperationResult.Failed(lastOp, "Failed to revert operation")
            }
        } catch (t: Throwable) {
            OperationResult.Failed(lastOp, t.message ?: "Revert failed", t)
        }
    }
}
