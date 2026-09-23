package com.example

import com.example.core.BlankAiHostKernel
import com.example.core.capability.Capability
import com.example.core.capability.CapabilityId
import com.example.core.capability.CapabilityState
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.capability.ExecutionMode
import com.example.core.capability.StandardCapabilities
import com.example.core.conversation.ChatMessage
import com.example.core.conversation.DefaultConversationCore
import com.example.core.event.DefaultEventBus
import com.example.core.event.HostEvent
import com.example.core.model.DefaultModelRouter
import com.example.core.model.ModelDescriptor
import com.example.core.model.ModelProvider
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ProviderClassification
import com.example.core.operation.Actor
import com.example.core.operation.DefaultOperationEngine
import com.example.core.operation.Operation
import com.example.core.operation.OperationResult
import com.example.core.operation.OperationType
import com.example.core.orchestrator.DefaultOrchestrator
import com.example.core.orchestrator.OrchestratorResult
import com.example.core.provider.CapabilityProvider
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.provider.ProviderId
import com.example.core.security.AuthorizationDecision
import com.example.core.security.DefaultSecurityManager
import com.example.core.security.RiskLevel
import com.example.core.ui.ir.ButtonVariant
import com.example.core.ui.ir.LayoutDirection
import com.example.core.ui.ir.UiComponent
import com.example.core.ui.ir.UiDocument
import com.example.core.ui.ir.UiScreen
import com.example.core.workspace.DefaultWorkspaceManager
import com.example.core.workspace.WorkspaceDirectories
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlankAiHostCoreArchitectureTest {

    @Test
    fun testCapabilityRegistryRegistrationAndProviderBinding() = runBlocking {
        val registry = DefaultCapabilityRegistry()

        val mockCapability = Capability(
            id = CapabilityId("test.capability"),
            name = "Test Cap",
            description = "A test capability",
            riskLevel = RiskLevel.LOW,
            executionMode = ExecutionMode.SYNC
        )

        val testProvider = object : CapabilityProvider {
            override val providerId: ProviderId = ProviderId("provider.test.primary")
            override val name: String = "Test Provider"
            override val description: String = "Test"
            override val supportedCapabilities: Set<CapabilityId> = setOf(CapabilityId("test.capability"))
            override fun isAvailable(context: ExecutionContext): Boolean = true
            override suspend fun execute(capabilityId: CapabilityId, input: Map<String, Any?>, context: ExecutionContext): CapabilityResult {
                return CapabilityResult.Success(rawText = "executed")
            }
        }

        registry.registerProvider(testProvider)
        registry.registerCapability(mockCapability)

        val retrieved = registry.getCapability(CapabilityId("test.capability"))
        assertNotNull(retrieved)
        assertEquals("Test Cap", retrieved?.name)

        // Bound provider should be resolved automatically
        val bound = registry.getBoundProvider(CapabilityId("test.capability"))
        assertNotNull(bound)
        assertEquals(ProviderId("provider.test.primary"), bound?.providerId)
    }

    @Test
    fun testSwappableProvidersForSameCapability() = runBlocking {
        val registry = DefaultCapabilityRegistry()
        val capId = CapabilityId.MODEL_INVOKE

        val cloudProvider = object : CapabilityProvider {
            override val providerId: ProviderId = ProviderId.CLOUD_REMOTE
            override val name: String = "Cloud Provider"
            override val description: String = "Cloud"
            override val supportedCapabilities: Set<CapabilityId> = setOf(capId)
            override fun isAvailable(context: ExecutionContext): Boolean = true
            override suspend fun execute(capabilityId: CapabilityId, input: Map<String, Any?>, context: ExecutionContext): CapabilityResult =
                CapabilityResult.Success(rawText = "Cloud response")
        }

        val localProvider = object : CapabilityProvider {
            override val providerId: ProviderId = ProviderId.LOCAL_ONDEVICE
            override val name: String = "Local Provider"
            override val description: String = "Local"
            override val supportedCapabilities: Set<CapabilityId> = setOf(capId)
            override fun isAvailable(context: ExecutionContext): Boolean = true
            override suspend fun execute(capabilityId: CapabilityId, input: Map<String, Any?>, context: ExecutionContext): CapabilityResult =
                CapabilityResult.Success(rawText = "Local response")
        }

        registry.registerProvider(cloudProvider)
        registry.registerProvider(localProvider)
        registry.registerCapability(StandardCapabilities.modelInvoke())

        // Candidates should contain both
        val candidates = registry.findCandidatesForCapability(capId)
        assertEquals(2, candidates.size)

        // Swap bound provider to local
        registry.bindProvider(capId, ProviderId.LOCAL_ONDEVICE)
        assertEquals(ProviderId.LOCAL_ONDEVICE, registry.getBoundProvider(capId)?.providerId)
    }

    @Test
    fun testSecurityManagerAuthorizationGating() {
        val securityManager = DefaultSecurityManager()

        // High risk capability
        val highRiskCap = Capability(
            id = CapabilityId.TERMINAL_EXECUTE,
            name = "Terminal Execute",
            description = "High risk command",
            riskLevel = RiskLevel.HIGH
        )

        // Unauthenticated execution should be gated with RequiresUserConfirmation
        val decision = securityManager.checkCapabilityAuthorization(highRiskCap, caller = "test")
        assertTrue(decision is AuthorizationDecision.RequiresUserConfirmation)

        val token = (decision as AuthorizationDecision.RequiresUserConfirmation).confirmationToken

        // Authenticated execution with issued token should be Granted
        val grantedDecision = securityManager.checkCapabilityAuthorization(
            highRiskCap,
            caller = "test",
            providedTokens = setOf(token)
        )
        assertTrue(grantedDecision is AuthorizationDecision.Granted)
    }

    @Test
    fun testOperationEngineExecutionAndUndoRollback() = runBlocking {
        val securityManager = DefaultSecurityManager()
        val operationEngine = DefaultOperationEngine(securityManager)

        var mockFileContent = "Initial Content"

        val op = Operation(
            actor = Actor.AGENT,
            type = OperationType.UPDATE,
            targetEntity = "/workspace/configs/settings.json",
            reason = "Modify config",
            beforeState = "Initial Content",
            afterState = "Updated Content"
        )

        // Execute operation
        val result = operationEngine.execute(op) {
            mockFileContent = "Updated Content"
            true
        }

        assertTrue(result is OperationResult.Success)
        assertEquals("Updated Content", mockFileContent)
        assertEquals(1, operationEngine.history.value.size)
        assertEquals(1, operationEngine.undoStack.value.size)

        // Revert / Undo operation
        val undoResult = operationEngine.undo { previousOp ->
            mockFileContent = previousOp.beforeState as String
            true
        }

        assertTrue(undoResult is OperationResult.Success)
        assertEquals("Initial Content", mockFileContent)
        assertEquals(0, operationEngine.undoStack.value.size)
    }

    @Test
    fun testWorkspaceFilesystemPersistence() = runBlocking {
        val workspace = DefaultWorkspaceManager()
        workspace.initializeWorkspace()

        // Verify root directories exist
        val root = workspace.workspaceRoot.value
        assertEquals("/workspace", root.path)
        assertTrue(root.children.any { it.path == WorkspaceDirectories.PROJECTS })
        assertTrue(root.children.any { it.path == WorkspaceDirectories.MODELS })
        assertTrue(root.children.any { it.path == WorkspaceDirectories.AGENTS })

        // Write and read file
        val file = workspace.writeFile("/workspace/projects/main.kt", "fun main() {}")
        assertEquals("/workspace/projects/main.kt", file.path)

        val content = workspace.readFile("/workspace/projects/main.kt")
        assertEquals("fun main() {}", content)

        // Snapshot
        val snapshotId = workspace.createSnapshot("test-snapshot")
        assertTrue(snapshotId.startsWith("snapshot-"))
    }

    @Test
    fun testEventBusPublishAndSubscribe() = runBlocking {
        val eventBus = DefaultEventBus()

        eventBus.publish(HostEvent.UserMessage("Hello Host", "session-1"))
        eventBus.publish(HostEvent.ToolRequested("camera.take_photo", "call-1", emptyMap()))

        val recent = eventBus.recentEvents.value
        assertEquals(2, recent.size)
        assertTrue(recent.any { it is HostEvent.UserMessage })
        assertTrue(recent.any { it is HostEvent.ToolRequested })
    }

    @Test
    fun testModelRouterSwappableResolution() {
        val router = DefaultModelRouter()

        val mockCloud = object : ModelProvider {
            override val providerId: String = "mock.cloud"
            override val name: String = "Cloud"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("cloud-model", "Cloud Model", providerId, isLocal = false)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> =
                flowOf(ModelResponseChunk.Chunk("Cloud response", isDone = true))
        }

        val mockLocal = object : ModelProvider {
            override val providerId: String = "mock.local"
            override val name: String = "Local"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("local-nano", "Local Nano", providerId, isLocal = true)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> =
                flowOf(ModelResponseChunk.Chunk("Local response", isDone = true))
        }

        router.registerProvider(mockCloud)
        router.registerProvider(mockLocal)

        // When offline required, routes to local
        val localMatch = router.route(ModelRequest(prompt = "hi", requireOffline = true))
        assertEquals("mock.local", localMatch?.providerId)

        // By default, routes to available
        val standardMatch = router.route(ModelRequest(prompt = "hi"))
        assertNotNull(standardMatch)
    }

    @Test
    fun testUiIntermediateRepresentationDocumentStructure() {
        val doc = UiDocument(
            id = "custom-ir",
            title = "Dynamic Dashboard",
            screens = listOf(
                UiScreen(
                    id = "screen-1",
                    title = "Overview",
                    route = "/overview",
                    components = listOf(
                        UiComponent.Container(
                            id = "c-1",
                            direction = LayoutDirection.VERTICAL,
                            children = listOf(
                                UiComponent.Text(id = "t-1", text = "Welcome to IR"),
                                UiComponent.Button(id = "b-1", label = "Action", actionId = "click_action")
                            )
                        )
                    )
                )
            )
        )

        assertEquals(1, doc.screens.size)
        val screen = doc.activeScreen()
        assertNotNull(screen)
        assertEquals(1, screen?.components?.size)
        val container = screen?.components?.first() as UiComponent.Container
        assertEquals(2, container.children.size)
    }

    @Test
    fun testBlankAiHostKernelIntegration() = runBlocking {
        val kernel = BlankAiHostKernel()

        // Verify conversation session initialized
        val session = kernel.conversationCore.activeSession.value
        assertNotNull(session)

        // Register a test model provider with REAL classification
        val testRealProvider = object : ModelProvider {
            override val providerId: String = "provider.test.real"
            override val name: String = "Test Real Provider"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("test-model", "Test Model", providerId)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> =
                flowOf(ModelResponseChunk.Chunk("Blank AI Host: Real model response received.", isDone = true))
        }
        kernel.modelRouter.registerProvider(testRealProvider)

        // Process message through orchestrator
        val result = kernel.orchestrator.processUserIntent("Hello Blank Host")
        assertTrue(result is OrchestratorResult.Completed)

        val completed = result as OrchestratorResult.Completed
        assertTrue(completed.responseText.contains("Blank AI Host"))

        // Verify conversation updated
        val thread = kernel.conversationCore.activeThread.value
        assertNotNull(thread)
        assertTrue(thread?.messages?.any { it.role.name == "USER" } == true)
        assertTrue(thread?.messages?.any { it.role.name == "ASSISTANT" } == true)
    }
}
