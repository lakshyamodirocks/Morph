package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.BlankAiHostKernel
import com.example.core.event.HostEvent
import com.example.core.orchestrator.OrchestratorResult
import com.example.core.state.HostUiState
import com.example.core.state.InspectorTab
import com.example.core.state.KernelStatus
import com.example.core.workflow.WorkflowStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel bridging BlankAiHostKernel to Jetpack Compose UI.
 */
class HostViewModel(
    val kernel: BlankAiHostKernel
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        HostUiState(
            kernelStatus = KernelStatus.READY,
            statusMessage = "Blank AI Host Kernel active. Awaiting orchestrator prompt."
        )
    )
    val uiState: StateFlow<HostUiState> = _uiState.asStateFlow()

    init {
        // Initialize fleet diagnostics
        val activeProvider = kernel.modelRouter.listAllProviders().firstOrNull { it.isAvailable }
        val profile = activeProvider?.listProfiles()?.firstOrNull()
        _uiState.update { current ->
            current.copy(
                activeModel = profile?.displayName ?: "No Model Connected",
                modelLocation = profile?.executionLocation?.name ?: "UNKNOWN",
                modelCapabilities = profile?.supportedCapabilities?.map { it.name } ?: emptyList(),
                selectedProvider = activeProvider?.name ?: "None"
            )
        }

        // Collect conversation messages
        viewModelScope.launch {
            kernel.conversationCore.activeThread.collect { thread ->
                _uiState.update { it.copy(conversationMessages = thread?.messages ?: emptyList()) }
            }
        }

        // Collect registered capabilities
        viewModelScope.launch {
            kernel.capabilityRegistry.capabilities.collect { caps ->
                _uiState.update { it.copy(registeredCapabilities = caps.values.toList()) }
            }
        }

        // Collect live events
        viewModelScope.launch {
            kernel.eventBus.recentEvents.collect { events ->
                _uiState.update { it.copy(liveEvents = events) }
            }
        }

        // Collect model fleet & workflow events
        viewModelScope.launch {
            kernel.eventBus.events.collect { event ->
                when (event) {
                    is HostEvent.ModelSelected -> {
                        _uiState.update { current ->
                            current.copy(
                                activeModel = event.modelId,
                                selectedProvider = event.providerId,
                                fallbackStatus = if (event.isFallback) "Fallback Active" else "Primary"
                            )
                        }
                    }
                    is HostEvent.ContextBuilt -> {
                        _uiState.update { it.copy(contextItemCount = event.itemsCount) }
                    }
                    is HostEvent.WorkflowStepStarted -> {
                        _uiState.update { it.copy(currentWorkflowStep = event.title) }
                    }
                    is HostEvent.WorkflowCompleted -> {
                        _uiState.update { it.copy(currentWorkflowStep = "Completed") }
                    }
                    else -> Unit
                }
            }
        }

        // Collect active workflows
        viewModelScope.launch {
            kernel.workflowEngine.activeWorkflows.collect { workflows ->
                val active = workflows.values.firstOrNull { it.status == WorkflowStatus.RUNNING || it.status == WorkflowStatus.PAUSED_FOR_APPROVAL }
                _uiState.update { current ->
                    current.copy(
                        currentWorkflow = active?.workflowId,
                        currentWorkflowStep = active?.currentStepId ?: current.currentWorkflowStep
                    )
                }
            }
        }

        // Collect operation history
        viewModelScope.launch {
            kernel.operationEngine.history.collect { ops ->
                _uiState.update { it.copy(operationsHistory = ops) }
            }
        }

        // Collect security audits
        viewModelScope.launch {
            kernel.securityManager.auditHistory.collect { audits ->
                _uiState.update { it.copy(securityAuditEntries = audits) }
            }
        }

        // Collect workspace tree
        viewModelScope.launch {
            kernel.workspaceManager.workspaceRoot.collect { root ->
                _uiState.update { it.copy(workspaceRootNode = root) }
            }
        }

        // Collect current plan
        viewModelScope.launch {
            kernel.orchestrator.currentPlan.collect { plan ->
                _uiState.update { it.copy(currentPlan = plan) }
            }
        }
    }

    fun submitPrompt(prompt: String) {
        if (prompt.isBlank()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    kernelStatus = KernelStatus.ORCHESTRATING,
                    statusMessage = "Orchestrator resolving intent..."
                )
            }

            when (val result = kernel.orchestrator.processUserIntent(prompt)) {
                is OrchestratorResult.Completed -> {
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.READY,
                            statusMessage = "Instruction completed (${result.executedStepsCount} step(s) executed)."
                        )
                    }
                }
                is OrchestratorResult.AuthorizationRequired -> {
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.AUTHORIZATION_PENDING,
                            statusMessage = "User authorization required for elevated risk operation.",
                            pendingConfirmationMessage = result.message,
                            pendingConfirmationToken = result.confirmationToken
                        )
                    }
                }
                is OrchestratorResult.Error -> {
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.ERROR,
                            statusMessage = "Execution error: ${result.message}"
                        )
                    }
                }
            }
        }
    }

    fun authorizePendingToken() {
        val token = _uiState.value.pendingConfirmationToken ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    kernelStatus = KernelStatus.ORCHESTRATING,
                    statusMessage = "Executing authorized step...",
                    pendingConfirmationMessage = null,
                    pendingConfirmationToken = null
                )
            }

            // Retry with authorized token
            val lastPrompt = _uiState.value.conversationMessages
                .lastOrNull { it.role.name == "USER" }
                ?.textSummary() ?: ""

            when (val result = kernel.orchestrator.processUserIntent(lastPrompt, setOf(token))) {
                is OrchestratorResult.Completed -> {
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.READY,
                            statusMessage = "Authorized execution completed."
                        )
                    }
                }
                is OrchestratorResult.Error -> {
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.ERROR,
                            statusMessage = "Execution error: ${result.message}"
                        )
                    }
                }
                is OrchestratorResult.AuthorizationRequired -> {
                    // Still requires additional authorization
                    _uiState.update {
                        it.copy(
                            kernelStatus = KernelStatus.AUTHORIZATION_PENDING,
                            statusMessage = "Additional authorization required.",
                            pendingConfirmationMessage = result.message,
                            pendingConfirmationToken = result.confirmationToken
                        )
                    }
                }
            }
        }
    }

    fun dismissAuthorization() {
        _uiState.update {
            it.copy(
                kernelStatus = KernelStatus.READY,
                statusMessage = "Operation cancelled by user.",
                pendingConfirmationMessage = null,
                pendingConfirmationToken = null
            )
        }
    }

    fun selectInspectorTab(tab: InspectorTab) {
        _uiState.update {
            it.copy(selectedInspectorTab = if (it.selectedInspectorTab == tab) InspectorTab.NONE else tab)
        }
    }
}
