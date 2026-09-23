package com.example.core.security

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.example.core.capability.Capability
import com.example.core.operation.Operation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Interface governing capability authorization, risk assessment, and permission verification.
 */
interface SecurityManager {
    val auditHistory: StateFlow<List<SecurityAuditEntry>>

    fun checkCapabilityAuthorization(
        capability: Capability,
        caller: String,
        providedTokens: Set<String> = emptySet()
    ): AuthorizationDecision

    fun checkOperationAuthorization(
        operation: Operation,
        providedTokens: Set<String> = emptySet()
    ): AuthorizationDecision

    fun issueConfirmationToken(purpose: String): String
}

data class SecurityAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val target: String,
    val caller: String,
    val riskLevel: RiskLevel,
    val decision: String,
    val rationale: String
)

/**
 * Default implementation of SecurityManager adhering to Android sandbox constraints.
 */
class DefaultSecurityManager(
    private val context: Context? = null
) : SecurityManager {

    private val _auditHistory = MutableStateFlow<List<SecurityAuditEntry>>(emptyList())
    override val auditHistory: StateFlow<List<SecurityAuditEntry>> = _auditHistory.asStateFlow()

    private val activeTokens = mutableSetOf<String>()

    override fun issueConfirmationToken(purpose: String): String {
        val token = "auth-token-${UUID.randomUUID()}"
        activeTokens.add(token)
        return token
    }

    override fun checkCapabilityAuthorization(
        capability: Capability,
        caller: String,
        providedTokens: Set<String>
    ): AuthorizationDecision {
        // 1. Check required Android permissions
        val missingAndroidPerms = mutableListOf<String>()
        var rationale = ""

        if (context != null) {
            for (req in capability.requiredPermissions) {
                if (req is PermissionRequirement.AndroidPermission) {
                    val status = ContextCompat.checkSelfPermission(context, req.permission)
                    if (status != PackageManager.PERMISSION_GRANTED) {
                        missingAndroidPerms.add(req.permission)
                        rationale = req.rationale
                    }
                }
            }
        }

        if (missingAndroidPerms.isNotEmpty()) {
            recordAudit(
                target = capability.id.value,
                caller = caller,
                risk = capability.riskLevel,
                decision = "MISSING_ANDROID_PERMISSIONS",
                rationale = "Missing permissions: ${missingAndroidPerms.joinToString()}"
            )
            return AuthorizationDecision.MissingAndroidPermissions(missingAndroidPerms, rationale)
        }

        // 2. High or Critical Risk requires explicit user confirmation token
        if (capability.riskLevel == RiskLevel.HIGH || capability.riskLevel == RiskLevel.CRITICAL) {
            val hasValidToken = providedTokens.any { activeTokens.contains(it) }
            if (!hasValidToken) {
                val token = issueConfirmationToken("Execute ${capability.name}")
                recordAudit(
                    target = capability.id.value,
                    caller = caller,
                    risk = capability.riskLevel,
                    decision = "REQUIRES_USER_CONFIRMATION",
                    rationale = "Elevated risk level ${capability.riskLevel} requires explicit confirmation"
                )
                return AuthorizationDecision.RequiresUserConfirmation(
                    message = "Executing '${capability.name}' carries ${capability.riskLevel} risk: ${capability.description}",
                    confirmationToken = token,
                    riskLevel = capability.riskLevel
                )
            }
        }

        recordAudit(
            target = capability.id.value,
            caller = caller,
            risk = capability.riskLevel,
            decision = "GRANTED",
            rationale = "All permission requirements satisfied"
        )
        return AuthorizationDecision.Granted
    }

    override fun checkOperationAuthorization(
        operation: Operation,
        providedTokens: Set<String>
    ): AuthorizationDecision {
        val risk = when (operation.type.name) {
            "REMOVE", "EXECUTE" -> RiskLevel.HIGH
            "UPDATE", "MOVE", "CREATE" -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        if (risk >= RiskLevel.HIGH) {
            val hasValidToken = providedTokens.any { activeTokens.contains(it) }
            if (!hasValidToken) {
                val token = issueConfirmationToken("Operation: ${operation.type} on ${operation.targetEntity}")
                recordAudit(
                    target = operation.targetEntity,
                    caller = operation.actor.name,
                    risk = risk,
                    decision = "REQUIRES_USER_CONFIRMATION",
                    rationale = "Destructive operation ${operation.type} on ${operation.targetEntity}"
                )
                return AuthorizationDecision.RequiresUserConfirmation(
                    message = "Destructive operation '${operation.type}' on '${operation.targetEntity}' requires confirmation.",
                    confirmationToken = token,
                    riskLevel = risk
                )
            }
        }

        recordAudit(
            target = operation.targetEntity,
            caller = operation.actor.name,
            risk = risk,
            decision = "GRANTED",
            rationale = "Operation authorized"
        )
        return AuthorizationDecision.Granted
    }

    private fun recordAudit(
        target: String,
        caller: String,
        risk: RiskLevel,
        decision: String,
        rationale: String
    ) {
        val entry = SecurityAuditEntry(
            target = target,
            caller = caller,
            riskLevel = risk,
            decision = decision,
            rationale = rationale
        )
        _auditHistory.value = (listOf(entry) + _auditHistory.value).take(100)
    }
}
