package com.example.core.security

/**
 * Result of evaluating authorization for a capability or operation.
 */
sealed interface AuthorizationDecision {
    data object Granted : AuthorizationDecision

    data class Denied(
        val reason: String,
        val violationType: ViolationType = ViolationType.SECURITY_POLICY
    ) : AuthorizationDecision {
        enum class ViolationType {
            SECURITY_POLICY,
            SANDBOX_BREACH,
            UNTRUSTED_CODE_EXECUTION,
            MISSING_HARDWARE
        }
    }

    data class RequiresUserConfirmation(
        val message: String,
        val confirmationToken: String,
        val riskLevel: RiskLevel
    ) : AuthorizationDecision

    data class MissingAndroidPermissions(
        val missingPermissions: List<String>,
        val rationale: String
    ) : AuthorizationDecision
}
