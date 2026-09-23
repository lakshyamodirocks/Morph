package com.example.core.state

import com.example.core.capability.Capability
import com.example.core.conversation.ChatMessage
import com.example.core.event.HostEvent
import com.example.core.operation.Operation
import com.example.core.orchestrator.ExecutionPlan
import com.example.core.security.SecurityAuditEntry
import com.example.core.ui.ir.UiDocument
import com.example.core.workspace.WorkspaceNode

enum class KernelStatus {
    INITIALIZING,
    READY,
    ORCHESTRATING,
    AUTHORIZATION_PENDING,
    ERROR
}

data class HostUiState(
    val kernelStatus: KernelStatus = KernelStatus.INITIALIZING,
    val statusMessage: String = "Kernel initializing...",
    val activeWorkspacePath: String = "/workspace",
    val registeredCapabilities: List<Capability> = emptyList(),
    val liveEvents: List<HostEvent> = emptyList(),
    val operationsHistory: List<Operation> = emptyList(),
    val securityAuditEntries: List<SecurityAuditEntry> = emptyList(),
    val conversationMessages: List<ChatMessage> = emptyList(),
    val currentPlan: ExecutionPlan? = null,
    val uiDocument: UiDocument = UiDocument.defaultBlankHost(),
    val pendingConfirmationMessage: String? = null,
    val pendingConfirmationToken: String? = null,
    val workspaceRootNode: WorkspaceNode.Directory? = null,
    val selectedInspectorTab: InspectorTab = InspectorTab.NONE,

    // Morph Model Fleet & Agentic Workflow Diagnostics
    val activeModel: String? = null,
    val modelLocation: String? = null,
    val modelCapabilities: List<String> = emptyList(),
    val currentWorkflow: String? = null,
    val currentWorkflowStep: String? = null,
    val contextItemCount: Int = 0,
    val selectedProvider: String? = null,
    val fallbackStatus: String = "None",
    val offlineStatus: Boolean = false
)

enum class InspectorTab {
    NONE,
    FLEET_DIAGNOSTICS,
    CAPABILITIES,
    WORKSPACE,
    EVENT_BUS,
    DYNAMIC_UI,
    AUDIT_LOG
}
