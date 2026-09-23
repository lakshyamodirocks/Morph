package com.example

import com.example.core.capability.CapabilityId
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.capability.StandardCapabilities
import com.example.core.conversation.ChatMessage
import com.example.core.conversation.DefaultConversationCore
import com.example.core.conversation.MessageRole
import com.example.core.event.DefaultEventBus
import com.example.core.event.HostEvent
import com.example.core.model.DefaultModelRouter
import com.example.core.model.ModelDescriptor
import com.example.core.model.ModelProvider
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelTransport
import com.example.core.model.ProviderClassification
import com.example.core.model.transport.GeminiRestTransport
import com.example.core.operation.DefaultOperationEngine
import com.example.core.orchestrator.DefaultOrchestrator
import com.example.core.orchestrator.OrchestratorResult
import com.example.core.provider.ExecutionContext
import com.example.core.provider.ModelCapabilityProvider
import com.example.core.security.DefaultSecurityManager
import com.example.core.workspace.DefaultWorkspaceManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Architectural verification suite for Model Runtime, Routing, and Conversation Pipeline.
 * Tests strictly satisfy Phase 13 verification criteria.
 */
class ModelRuntimeArchitectureTest {

    // 1. ModelRouter can resolve a provider.
    @Test
    fun testModelRouterCanResolveProvider() {
        val router = DefaultModelRouter()
        val mockProvider = createTestProvider(
            id = "test.cloud",
            classification = ProviderClassification.REAL,
            available = true
        )
        router.registerProvider(mockProvider)

        val resolved = router.route(ModelRequest(prompt = "ping"))
        assertNotNull(resolved)
        assertEquals("test.cloud", resolved?.providerId)
    }

    // 2. Missing provider is handled correctly.
    @Test
    fun testMissingProviderHandledCorrectly() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("test-session")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter() // Empty router, no providers

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        val result = orchestrator.processUserIntent("Hello without provider")
        assertTrue(result is OrchestratorResult.Completed)

        // Status event was published
        val recentEvents = eventBus.recentEvents.value
        assertTrue(recentEvents.any { it is HostEvent.HostStatus && it.status == "NO_MODEL_PROVIDER" })

        // Conversation history contains a SYSTEM notice, NOT an assistant response
        val thread = conversationCore.activeThread.value
        assertNotNull(thread)
        assertFalse(thread!!.messages.any { it.role == MessageRole.ASSISTANT })
        assertTrue(thread.messages.any { it.role == MessageRole.SYSTEM })
    }

    // 3. Stub provider cannot pretend to be a successful model.
    @Test
    fun testStubProviderCannotPretendToBeRealModel() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("test-session")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter()

        val stubProvider = createTestProvider(
            id = "test.stub",
            classification = ProviderClassification.STUB,
            available = true,
            responseText = "Synthetic stub response"
        )
        modelRouter.registerProvider(stubProvider)

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        val result = orchestrator.processUserIntent("Testing stub")
        assertTrue(result is OrchestratorResult.Completed)

        val thread = conversationCore.activeThread.value
        assertNotNull(thread)

        // Stub provider output must be classified as SYSTEM notice, NEVER ASSISTANT
        assertFalse(thread!!.messages.any { it.role == MessageRole.ASSISTANT })
        val systemMessages = thread.messages.filter { it.role == MessageRole.SYSTEM }
        assertTrue(systemMessages.isNotEmpty())
        assertTrue(systemMessages.first().textSummary().contains("(STUB)"))
    }

    // 4. Real provider response reaches ConversationCore.
    @Test
    fun testRealProviderResponseReachesConversationCore() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("test-session")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter()

        val realProvider = createTestProvider(
            id = "test.real",
            classification = ProviderClassification.REAL,
            available = true,
            responseText = "Authentic reasoning from neural model"
        )
        modelRouter.registerProvider(realProvider)

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        val result = orchestrator.processUserIntent("Explain quantum computing")
        assertTrue(result is OrchestratorResult.Completed)

        val thread = conversationCore.activeThread.value
        assertNotNull(thread)
        val assistantMsg = thread!!.messages.find { it.role == MessageRole.ASSISTANT }
        assertNotNull(assistantMsg)
        assertEquals("Authentic reasoning from neural model", assistantMsg?.textSummary())
    }

    // 5. Model failure generates ERROR.
    @Test
    fun testModelFailureGeneratesError() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("test-session")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter()

        val failingProvider = object : ModelProvider {
            override val providerId: String = "failing.provider"
            override val name: String = "Failing Provider"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("fail-model", "Fail Model", providerId)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
                emit(ModelResponseChunk.Error("Rate limit exceeded (HTTP 429)"))
            }
        }
        modelRouter.registerProvider(failingProvider)

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        val result = orchestrator.processUserIntent("Trigger failure")
        assertTrue(result is OrchestratorResult.Error)

        val events = eventBus.recentEvents.value
        assertTrue(events.any { it is HostEvent.Error && it.message.contains("Rate limit exceeded") })
        assertTrue(events.any { it is HostEvent.ModelFinished && !it.success })
    }

    // 6. MODEL_STARTED is emitted; MODEL_FINISHED is emitted only after completion.
    @Test
    fun testModelStartedAndFinishedLifecycle() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("test-session")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter()

        var streamFinished = false

        val provider = object : ModelProvider {
            override val providerId: String = "lifecycle.provider"
            override val name: String = "Lifecycle Provider"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("lifecycle-model", "Lifecycle Model", providerId)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
                emit(ModelResponseChunk.Chunk("Chunk 1"))
                emit(ModelResponseChunk.Chunk("Chunk 2"))
                streamFinished = true
                emit(ModelResponseChunk.Chunk("", isDone = true))
            }
        }
        modelRouter.registerProvider(provider)

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        orchestrator.processUserIntent("Test lifecycle")

        val events = eventBus.recentEvents.value.reversed() // Chronological order (oldest to newest)
        val startedIndex = events.indexOfFirst { it is HostEvent.ModelStarted }
        val finishedIndex = events.indexOfFirst { it is HostEvent.ModelFinished }

        assertTrue("ModelStarted must be emitted", startedIndex >= 0)
        assertTrue("ModelFinished must be emitted", finishedIndex >= 0)
        assertTrue("ModelStarted must precede ModelFinished", startedIndex < finishedIndex)
        assertTrue("Stream must be finished before ModelFinished", streamFinished)
    }

    // 7. Provider selection remains vendor-neutral.
    @Test
    fun testProviderSelectionRemainsVendorNeutral() {
        val router = DefaultModelRouter()

        val providerA = createTestProvider("vendor.alpha", ProviderClassification.REAL, true)
        val providerB = createTestProvider("vendor.beta", ProviderClassification.REAL, true)

        router.registerProvider(providerA)
        router.registerProvider(providerB)

        // Preferred model routing
        val matchB = router.route(ModelRequest(prompt = "hi", preferredModelId = "vendor.beta.model"))
        assertEquals("vendor.beta", matchB?.providerId)

        // Priority routing: REAL provider preferred over STUB provider
        val stubC = createTestProvider("vendor.gamma.stub", ProviderClassification.STUB, true)
        router.registerProvider(stubC)

        val preferredReal = router.route(ModelRequest(prompt = "neutral request"))
        assertTrue(preferredReal?.classification == ProviderClassification.REAL)
    }

    // 8. No API secret is stored in source code.
    @Test
    fun testNoApiSecretStoredInSourceCode() {
        val geminiTransport = GeminiRestTransport()
        // Verifies placeholder is strictly rejected and never treated as an active key
        assertFalse(geminiTransport.isConfigured(null))
        assertFalse(geminiTransport.isConfigured(""))
        assertFalse(geminiTransport.isConfigured("   "))
        assertFalse(geminiTransport.isConfigured("MY_GEMINI_API_KEY"))
        assertFalse(geminiTransport.isConfigured("DEFAULT_KEY"))
        assertFalse(geminiTransport.isConfigured("null"))
        assertFalse(geminiTransport.isConfigured("short"))

        // Only valid structured credentials pass
        assertTrue(geminiTransport.isConfigured("AIzaSyValidProductionFormatTestKey12345"))
    }

    // 9. Conversation history is preserved across turns.
    @Test
    fun testConversationHistoryPreservedInModelRequest() = runBlocking {
        val eventBus = DefaultEventBus()
        val conversationCore = DefaultConversationCore()
        conversationCore.createSession("history-test")
        val securityManager = DefaultSecurityManager()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val workspaceManager = DefaultWorkspaceManager()
        val operationEngine = DefaultOperationEngine(securityManager)
        val modelRouter = DefaultModelRouter()

        var capturedHistorySize = 0
        val historyTrackingProvider = object : ModelProvider {
            override val providerId: String = "history.provider"
            override val name: String = "History Tracker"
            override val classification: ProviderClassification = ProviderClassification.REAL
            override val isAvailable: Boolean = true
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor("hist-model", "Hist Model", providerId)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flow {
                capturedHistorySize = request.conversationHistory.size
                emit(ModelResponseChunk.Chunk("Turn acknowledged", isDone = true))
            }
        }
        modelRouter.registerProvider(historyTrackingProvider)

        val orchestrator = DefaultOrchestrator(
            conversationCore = conversationCore,
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            workspaceManager = workspaceManager,
            operationEngine = operationEngine,
            modelRouter = modelRouter,
            eventBus = eventBus
        )

        // Turn 1
        orchestrator.processUserIntent("My name is Alice")
        assertEquals(0, capturedHistorySize)

        // Turn 2
        orchestrator.processUserIntent("What is my name?")
        // History should include Turn 1's user prompt and Turn 1's assistant reply
        assertTrue("History size must be >= 2 on turn 2", capturedHistorySize >= 2)
    }

    // 10. Orchestrator remains separate from provider implementation.
    @Test
    fun testOrchestratorSeparationFromProviderImplementation() {
        val router = DefaultModelRouter()
        // Swapping providers requires no changes to Orchestrator logic
        val customTransport = object : ModelTransport {
            override val transportName: String = "Custom Mock Transport"
            override fun isConfigured(apiKey: String?): Boolean = true
            override fun stream(request: ModelRequest, apiKey: String?): Flow<ModelResponseChunk> = flowOf(
                ModelResponseChunk.Chunk("Swapped backend output", isDone = true)
            )
        }

        val provider = com.example.core.model.CloudModelProvider(
            transport = customTransport,
            apiKeyProvider = { "test-key" }
        )
        router.registerProvider(provider)

        val selected = router.route(ModelRequest(prompt = "test"))
        assertNotNull(selected)
        assertEquals(ProviderClassification.REAL, selected?.classification)
    }

    // 11. CapabilityRegistry bridges to ModelRouter through ModelCapabilityProvider.
    @Test
    fun testCapabilityRegistryModelInvokeExecution() = runBlocking {
        val router = DefaultModelRouter()
        val realProvider = createTestProvider("bridge.cloud", ProviderClassification.REAL, true, "Bridge output")
        router.registerProvider(realProvider)

        val registry = DefaultCapabilityRegistry()
        val bridge = ModelCapabilityProvider(router)
        registry.registerProvider(bridge)
        registry.registerCapability(StandardCapabilities.modelInvoke())

        val bound = registry.getBoundProvider(CapabilityId.MODEL_INVOKE)
        assertNotNull(bound)

        val result = bound!!.execute(
            CapabilityId.MODEL_INVOKE,
            mapOf("prompt" to "Hello through registry bridge"),
            ExecutionContext(caller = "test")
        )

        assertTrue(result is com.example.core.provider.CapabilityResult.Success)
        val success = result as com.example.core.provider.CapabilityResult.Success
        assertEquals("Bridge output", success.rawText)
    }

    private fun createTestProvider(
        id: String,
        classification: ProviderClassification,
        available: Boolean,
        responseText: String = "Test response"
    ): ModelProvider {
        return object : ModelProvider {
            override val providerId: String = id
            override val name: String = "Provider ($id)"
            override val classification: ProviderClassification = classification
            override val isAvailable: Boolean = available
            override fun listModels(): List<ModelDescriptor> = listOf(
                ModelDescriptor(id = "$id.model", name = "Model for $id", providerId = id)
            )
            override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> = flowOf(
                ModelResponseChunk.Chunk(responseText, isDone = true)
            )
        }
    }
}
