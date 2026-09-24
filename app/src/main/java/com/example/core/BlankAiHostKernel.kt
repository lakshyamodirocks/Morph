package com.example.core

import android.content.Context
import com.example.core.artifact.ArtifactStore
import com.example.core.artifact.DefaultArtifactStore
import com.example.core.capability.CapabilityRegistry
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.capability.StandardCapabilities
import com.example.core.context.ContextBuilder
import com.example.core.context.DefaultContextBuilder
import com.example.core.conversation.ConversationCore
import com.example.core.conversation.DefaultConversationCore
import com.example.core.event.DefaultEventBus
import com.example.core.event.EventBus
import com.example.core.event.HostEvent
import com.example.core.memory.DefaultMemoryStore
import com.example.core.memory.MemoryStore
import com.example.core.model.AICoreProvider
import com.example.core.model.CloudModelProvider
import com.example.core.model.DefaultModelRouter
import com.example.core.model.LocalModelProvider
import com.example.core.model.ModelRouter
import com.example.core.model.transport.GeminiRestTransport
import com.example.core.operation.DefaultOperationEngine
import com.example.core.operation.OperationEngine
import com.example.core.orchestrator.DefaultOrchestrator
import com.example.core.orchestrator.Orchestrator
import com.example.core.provider.BrowserIntentProvider
import com.example.core.provider.FlashlightProvider
import com.example.core.provider.MediaProjectionProvider
import com.example.core.provider.ModelCapabilityProvider
import com.example.core.provider.PrivilegedSystemUiProvider
import com.example.core.provider.WorkspaceFileProvider
import com.example.core.security.DefaultSecurityManager
import com.example.core.security.SecurityManager
import com.example.core.workflow.DefaultWorkflowEngine
import com.example.core.workflow.DefaultWorkflowPlanner
import com.example.core.workflow.WorkflowEngine
import com.example.core.workflow.WorkflowPlanner
import com.example.core.workspace.DefaultWorkspaceManager
import com.example.core.workspace.WorkspaceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Root composition container for Blank AI Host (Morph).
 * Assembles and wires all architectural subsystems using pure constructor injection.
 */
class BlankAiHostKernel(
    val context: Context? = null
) {
    val conversationCore: ConversationCore = DefaultConversationCore()
    val eventBus: EventBus = DefaultEventBus()
    val securityManager: SecurityManager = DefaultSecurityManager(context)
    val operationEngine: OperationEngine = DefaultOperationEngine(securityManager)
    val workspaceManager: WorkspaceManager = DefaultWorkspaceManager(context?.filesDir)
    val capabilityRegistry: CapabilityRegistry = DefaultCapabilityRegistry()
    val modelRouter: ModelRouter = DefaultModelRouter()
    val vaultManager: com.example.core.vault.VaultManager = com.example.core.vault.DefaultVaultManager(workspaceManager, eventBus)
    val memoryStore: MemoryStore = DefaultMemoryStore(securityManager, vaultManager, eventBus)
    val artifactStore: ArtifactStore = DefaultArtifactStore(workspaceManager)
    val contextBuilder: ContextBuilder = DefaultContextBuilder(eventBus)
    val workflowPlanner: WorkflowPlanner = DefaultWorkflowPlanner()

    val workflowEngine: WorkflowEngine = DefaultWorkflowEngine(
        capabilityRegistry = capabilityRegistry,
        securityManager = securityManager,
        modelRouter = modelRouter,
        artifactStore = artifactStore,
        eventBus = eventBus
    )

    val toolExecutionBridge: com.example.core.capability.ModelToolExecutionBridge =
        com.example.core.capability.ModelToolExecutionBridge(capabilityRegistry, securityManager, eventBus)

    val externalCommunicationManager: com.example.core.external.ExternalCommunicationManager =
        com.example.core.external.ExternalCommunicationManager(
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            artifactStore = artifactStore,
            workspaceManager = workspaceManager,
            eventBus = eventBus
        )

    val orchestrator: Orchestrator = DefaultOrchestrator(
        conversationCore = conversationCore,
        capabilityRegistry = capabilityRegistry,
        modelRouter = modelRouter,
        securityManager = securityManager,
        eventBus = eventBus,
        operationEngine = operationEngine,
        workspaceManager = workspaceManager,
        toolExecutionBridge = toolExecutionBridge
    )

    private val kernelScope = CoroutineScope(Dispatchers.Default)

    init {
        kernelScope.launch {
            // 1. Initialize persistent workspace
            workspaceManager.initializeWorkspace()

            // 2. Register model providers
            val geminiTransport = GeminiRestTransport()
            val cloudModelProvider = CloudModelProvider(
                transport = geminiTransport,
                apiKeyProvider = {
                    try {
                        com.example.BuildConfig.GEMINI_API_KEY
                    } catch (t: Throwable) {
                        null
                    }
                }
            )
            modelRouter.registerProvider(cloudModelProvider)
            modelRouter.registerProvider(LocalModelProvider())
            modelRouter.registerProvider(AICoreProvider())

            // 3. Register capability providers
            capabilityRegistry.registerProvider(ModelCapabilityProvider(modelRouter))
            capabilityRegistry.registerProvider(WorkspaceFileProvider(workspaceManager))
            capabilityRegistry.registerProvider(FlashlightProvider(context))
            capabilityRegistry.registerProvider(BrowserIntentProvider(context))
            capabilityRegistry.registerProvider(MediaProjectionProvider())
            capabilityRegistry.registerProvider(PrivilegedSystemUiProvider())

            // 4. Register all standard foundation capabilities
            for (cap in StandardCapabilities.all()) {
                capabilityRegistry.registerCapability(cap)
            }

            // 5. Emit kernel ready event
            eventBus.publish(
                HostEvent.HostStatus(
                    status = "READY",
                    message = "Blank AI Host Kernel initialized with ${StandardCapabilities.all().size} capabilities."
                )
            )
        }
    }
}
