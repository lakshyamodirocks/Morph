package com.example

import com.example.core.artifact.Artifact
import com.example.core.artifact.DefaultArtifactStore
import com.example.core.capability.Capability
import com.example.core.capability.CapabilityId
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.security.RiskLevel
import com.example.core.context.ContextBudget
import com.example.core.context.DefaultContextBuilder
import com.example.core.context.MemoryItemContext
import com.example.core.conversation.ChatMessage
import com.example.core.event.DefaultEventBus
import com.example.core.event.HostEvent
import com.example.core.memory.DefaultMemoryStore
import com.example.core.memory.MemoryScope
import com.example.core.model.CloudModelProvider
import com.example.core.model.DefaultModelRouter
import com.example.core.model.DiagnosticStubModelProvider
import com.example.core.model.LocalModelProvider
import com.example.core.model.ModelDescriptor
import com.example.core.model.ModelProvider
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelRoutingResult
import com.example.core.model.ModelTransport
import com.example.core.model.ProviderClassification
import com.example.core.model.RoutingPolicy
import com.example.core.model.fleet.CostClass
import com.example.core.model.fleet.ExecutionLocation
import com.example.core.model.fleet.LatencyClass
import com.example.core.model.fleet.ModelCapabilityType
import com.example.core.model.fleet.ModelProfile
import com.example.core.model.fleet.QualityClass
import com.example.core.model.task.ExecutionPolicy
import com.example.core.artifact.ArtifactProvenance
import com.example.core.artifact.ArtifactSensitivity
import com.example.core.artifact.ArtifactType
import com.example.core.workflow.WorkflowSafetyLimits
import com.example.core.workflow.WorkflowStatus
import com.example.core.model.task.ModelTask
import com.example.core.model.transport.GeminiRestTransport
import com.example.core.operation.Actor
import com.example.core.provider.CapabilityProvider
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.provider.ProviderId
import com.example.core.security.AuthorizationDecision
import com.example.core.security.DefaultSecurityManager
import com.example.core.workflow.DefaultWorkflowEngine
import com.example.core.workflow.Workflow
import com.example.core.workflow.WorkflowResult
import com.example.core.workflow.WorkflowStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Verification test suite for Morph:
 * Model Fleet + Context Envelope + Agentic Workflow Foundation.
 * Tests all 20 required scenarios ensuring core architectural invariants.
 */
class MorphModelFleetWorkflowTest {

    private lateinit var eventBus: DefaultEventBus
    private lateinit var capabilityRegistry: DefaultCapabilityRegistry
    private lateinit var securityManager: DefaultSecurityManager
    private lateinit var modelRouter: DefaultModelRouter
    private lateinit var artifactStore: DefaultArtifactStore
    private lateinit var memoryStore: DefaultMemoryStore
    private lateinit var contextBuilder: DefaultContextBuilder
    private lateinit var workflowEngine: DefaultWorkflowEngine

    @Before
    fun setUp() {
        eventBus = DefaultEventBus()
        capabilityRegistry = DefaultCapabilityRegistry()
        securityManager = DefaultSecurityManager()
        modelRouter = DefaultModelRouter()
        artifactStore = DefaultArtifactStore()
        memoryStore = DefaultMemoryStore(securityManager)
        contextBuilder = DefaultContextBuilder(eventBus)
        workflowEngine = DefaultWorkflowEngine(
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            modelRouter = modelRouter,
            artifactStore = artifactStore,
            eventBus = eventBus
        )
    }

    // 1. ModelProfile creation
    @Test
    fun testModelProfileCreation() {
        val profile = ModelProfile(
            modelId = "test-model-1",
            displayName = "Test Vision Reasoner",
            providerId = "provider.test",
            supportedCapabilities = setOf(
                ModelCapabilityType.TEXT_GENERATION,
                ModelCapabilityType.VISION,
                ModelCapabilityType.REASONING
            ),
            executionLocation = ExecutionLocation.LOCAL_OFFLINE,
            availability = true,
            costClass = CostClass.FREE_LOCAL,
            latencyClass = LatencyClass.LOW,
            qualityClass = QualityClass.ADVANCED
        )

        assertEquals("test-model-1", profile.modelId)
        assertTrue(profile.supports(ModelCapabilityType.VISION))
        assertTrue(profile.supports(ModelCapabilityType.REASONING))
        assertFalse(profile.supports(ModelCapabilityType.SPEECH_TO_TEXT))
        assertTrue(profile.isOfflineCapable())
    }

    // 2. Multiple model profiles can coexist
    @Test
    fun testMultipleModelProfilesCoexist() {
        val localProfile = ModelProfile(
            modelId = "local-llama",
            displayName = "Local LLaMA",
            providerId = "provider.local",
            executionLocation = ExecutionLocation.LOCAL_OFFLINE,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val cloudProfile = ModelProfile(
            modelId = "cloud-gemini",
            displayName = "Cloud Gemini",
            providerId = "provider.cloud",
            executionLocation = ExecutionLocation.REMOTE_API,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION, ModelCapabilityType.VISION)
        )

        val localProvider = TestModelProvider("provider.local", "Local Provider", listOf(localProfile))
        val cloudProvider = TestModelProvider("provider.cloud", "Cloud Provider", listOf(cloudProfile))

        modelRouter.registerProvider(localProvider)
        modelRouter.registerProvider(cloudProvider)

        val allProfiles = modelRouter.listAllProfiles()
        assertEquals(2, allProfiles.size)
        assertTrue(allProfiles.any { it.modelId == "local-llama" })
        assertTrue(allProfiles.any { it.modelId == "cloud-gemini" })
    }

    // 3. ModelTask creation
    @Test
    fun testModelTaskCreation() {
        val task = ModelTask(
            taskType = "UI_DESIGN",
            input = "Create a login screen layout specification",
            requestedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION, ModelCapabilityType.STRUCTURED_OUTPUT),
            constraints = listOf("Do not use external network", "Must support dark mode"),
            executionPolicy = ExecutionPolicy.OFFLINE_STRICT
        )

        assertEquals("UI_DESIGN", task.taskType)
        assertTrue(task.executionPolicy.requireOffline)
        assertEquals(2, task.constraints.size)
        assertEquals(2, task.requestedCapabilities.size)
    }

    // 4. ContextEnvelope construction with budgeting
    @Test
    fun testContextEnvelopeConstructionWithBudgeting() {
        val budget = ContextBudget(
            maxFiles = 2,
            maxMessages = 2,
            maxMemoryItems = 2,
            maxArtifacts = 2
        )

        val files = listOf("/path/a", "/path/b", "/path/c") // 3 files provided
        val memories = listOf(
            MemoryItemContext("user.name", "Alice"),
            MemoryItemContext("user.theme", "Dark"),
            MemoryItemContext("user.lang", "Kotlin") // 3 memories provided
        )
        val messages = listOf(
            ChatMessage.user("msg1"),
            ChatMessage.assistant("msg2"),
            ChatMessage.user("msg3") // 3 messages provided
        )

        val envelope = contextBuilder.build(
            taskId = "task-budget-1",
            budget = budget,
            relevantFilePaths = files,
            fileContentResolver = { "Content of $it" },
            memories = memories,
            recentMessages = messages
        )

        // Verifies budgeting limits are strictly enforced
        assertEquals(2, envelope.relevantFiles.size)
        assertEquals(2, envelope.selectedMemories.size)
        assertEquals(2, envelope.selectedMessages.size)
        assertEquals(6, envelope.totalItemsCount())
    }

    // 5. Context selection does not automatically include unrelated context
    @Test
    fun testContextSelectionDoesNotIncludeUnrelatedContext() {
        val envelope = contextBuilder.build(
            taskId = "task-isolated",
            requirements = listOf("Generate login button"),
            relevantFilePaths = listOf("/workspace/button.kt"),
            fileContentResolver = { "fun Button() {}" }
            // No unrequested memories or chat logs passed
        )

        assertEquals(1, envelope.relevantFiles.size)
        assertEquals(1, envelope.requirements.size)
        assertTrue(envelope.selectedMemories.isEmpty())
        assertTrue(envelope.selectedMessages.isEmpty())
        assertTrue(envelope.references.isEmpty())
    }

    // 6. Model routing selects compatible provider
    @Test
    fun testModelRoutingSelectsCompatibleProvider() {
        val visionProfile = ModelProfile(
            modelId = "vision-expert",
            displayName = "Vision Expert",
            providerId = "provider.vision",
            supportedCapabilities = setOf(ModelCapabilityType.VISION, ModelCapabilityType.TEXT_GENERATION)
        )
        val textOnlyProfile = ModelProfile(
            modelId = "text-only",
            displayName = "Text Model",
            providerId = "provider.text",
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )

        modelRouter.registerProvider(TestModelProvider("provider.vision", "Vision Provider", listOf(visionProfile)))
        modelRouter.registerProvider(TestModelProvider("provider.text", "Text Provider", listOf(textOnlyProfile)))

        val visionTask = ModelTask(
            input = "Inspect image artifact",
            requestedCapabilities = setOf(ModelCapabilityType.VISION)
        )

        val result = modelRouter.route(visionTask)
        assertTrue(result is ModelRoutingResult.Selected)
        val selected = result as ModelRoutingResult.Selected
        assertEquals("vision-expert", selected.profile.modelId)
    }

    // 7. Offline-only policy excludes remote models
    @Test
    fun testOfflinePolicyExcludesRemoteModels() {
        val remoteProfile = ModelProfile(
            modelId = "remote-cloud",
            displayName = "Remote Cloud",
            providerId = "provider.cloud",
            executionLocation = ExecutionLocation.REMOTE_API,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        modelRouter.registerProvider(TestModelProvider("provider.cloud", "Cloud Provider", listOf(remoteProfile)))

        val offlineTask = ModelTask(
            input = "Local reasoning",
            executionPolicy = ExecutionPolicy.OFFLINE_STRICT
        )

        val result = modelRouter.route(offlineTask)
        assertTrue(result is ModelRoutingResult.Unavailable)
        val unavailable = result as ModelRoutingResult.Unavailable
        assertTrue(unavailable.isOfflineBlocked)
    }

    // 8. Remote-required policy excludes local-only models
    @Test
    fun testRemoteRequiredPolicyExcludesLocalOnlyModels() {
        val localProfile = ModelProfile(
            modelId = "local-embedded",
            displayName = "Local Embedded",
            providerId = "provider.local",
            executionLocation = ExecutionLocation.LOCAL_OFFLINE,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        modelRouter.registerProvider(TestModelProvider("provider.local", "Local Provider", listOf(localProfile)))

        val remoteTask = ModelTask(
            input = "Cloud synthesis",
            executionPolicy = ExecutionPolicy.REMOTE_STRICT
        )

        val result = modelRouter.route(remoteTask)
        assertTrue(result is ModelRoutingResult.Unavailable)
    }

    // 9. Unavailable models are excluded
    @Test
    fun testUnavailableModelsExcluded() {
        val profile = ModelProfile(
            modelId = "offline-model",
            displayName = "Offline Model",
            providerId = "provider.offline",
            availability = false,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        modelRouter.registerProvider(TestModelProvider("provider.offline", "Offline Provider", listOf(profile), isAvailable = false))

        val task = ModelTask(input = "Test")
        val result = modelRouter.route(task)
        assertTrue(result is ModelRoutingResult.Unavailable)
    }

    // 10. Workflow executes sequential steps
    @Test
    fun testWorkflowSequentialStepsExecution() = runBlocking {
        val profile = ModelProfile(
            modelId = "fast-coder",
            displayName = "Fast Coder",
            providerId = "provider.test",
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val provider = TestModelProvider("provider.test", "Test Provider", listOf(profile)) { req ->
            flow { emit(ModelResponseChunk.Chunk("Output for: ${req.prompt}", isDone = true)) }
        }
        modelRouter.registerProvider(provider)

        val workflow = Workflow(
            id = "wf-seq",
            name = "Sequential Workflow",
            steps = listOf(
                WorkflowStep(
                    stepId = "step-1",
                    title = "Analyze Requirements",
                    modelTask = ModelTask(input = "Analyze user requirements")
                ),
                WorkflowStep(
                    stepId = "step-2",
                    title = "Generate Code",
                    dependsOnStepIds = setOf("step-1"),
                    modelTask = ModelTask(input = "Generate implementation")
                )
            )
        )

        val result = workflowEngine.executeWorkflow(workflow)
        assertTrue(result is WorkflowResult.Success)
        val success = result as WorkflowResult.Success
        assertEquals(2, success.completedStepsCount)
        assertEquals(2, success.state.history.size)
    }

    // 11. Workflow passes artifact from one step to another
    @Test
    fun testWorkflowArtifactPassingBetweenSteps() = runBlocking {
        val profile = ModelProfile(
            modelId = "creative-designer",
            displayName = "Creative Designer",
            providerId = "provider.test",
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val provider = TestModelProvider("provider.test", "Test Provider", listOf(profile)) { req ->
            flow { emit(ModelResponseChunk.Chunk("Design Specification JSON: { colors: ['#000000'] }", isDone = true)) }
        }
        modelRouter.registerProvider(provider)

        val workflow = Workflow(
            id = "wf-artifacts",
            name = "Artifact Workflow",
            steps = listOf(
                WorkflowStep(
                    stepId = "step-design",
                    title = "Produce Design",
                    artifactProducerKey = "design_spec",
                    artifactType = "DesignSpecification",
                    modelTask = ModelTask(input = "Create design")
                ),
                WorkflowStep(
                    stepId = "step-code",
                    title = "Implement Design",
                    dependsOnStepIds = setOf("step-design"),
                    modelTask = ModelTask(input = "Build from design")
                )
            )
        )

        val result = workflowEngine.executeWorkflow(workflow)
        assertTrue(result is WorkflowResult.Success)
        val success = result as WorkflowResult.Success

        // Verify artifact was produced and retained in state
        val designArtifact = success.state.artifacts["design_spec"]
        assertNotNull(designArtifact)
        assertEquals("DesignSpecification", designArtifact!!.type)
        assertTrue(designArtifact.content.contains("Design Specification JSON"))

        // Verify artifact is stored in ArtifactStore
        val stored = artifactStore.getArtifact(designArtifact.id)
        assertNotNull(stored)
    }

    // 12. Workflow state survives between steps
    @Test
    fun testWorkflowStateSurvivesBetweenSteps() = runBlocking {
        val state = workflowEngine.executeWorkflow(
            Workflow(
                id = "wf-state-survives",
                name = "State Retention",
                initialState = mapOf("project_target" to "Android"),
                steps = listOf(
                    WorkflowStep(stepId = "s1", title = "Step 1"),
                    WorkflowStep(stepId = "s2", title = "Step 2", dependsOnStepIds = setOf("s1"))
                )
            )
        )

        assertTrue(state is WorkflowResult.Success)
        val success = state as WorkflowResult.Success
        assertEquals("Android", success.state.variables["project_target"])
        assertTrue(success.state.completedStepIds.contains("s1"))
        assertTrue(success.state.completedStepIds.contains("s2"))
    }

    // 13. Failed step can use fallback when policy allows
    @Test
    fun testFailedStepUsesFallback() = runBlocking {
        val normalProfile = ModelProfile(
            modelId = "normal-model",
            displayName = "Normal Model",
            providerId = "provider.normal",
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val provider = TestModelProvider("provider.normal", "Provider", listOf(normalProfile)) { req ->
            if (req.prompt.contains("fail_me")) {
                flow { emit(ModelResponseChunk.Error("Primary step failed")) }
            } else {
                flow { emit(ModelResponseChunk.Chunk("Fallback succeeded!", isDone = true)) }
            }
        }
        modelRouter.registerProvider(provider)

        val workflow = Workflow(
            id = "wf-fallback",
            name = "Fallback Workflow",
            steps = listOf(
                WorkflowStep(
                    stepId = "step-primary",
                    title = "Primary Attempt",
                    modelTask = ModelTask(input = "fail_me"),
                    fallbackStepId = "step-fallback"
                ),
                WorkflowStep(
                    stepId = "step-fallback",
                    title = "Fallback Step",
                    modelTask = ModelTask(input = "recover_me")
                )
            )
        )

        val result = workflowEngine.executeWorkflow(workflow)
        assertTrue(result is WorkflowResult.Success)
        val success = result as WorkflowResult.Success
        assertTrue(success.state.completedStepIds.contains("step-fallback"))
    }

    // 14. Security layer remains between model and capability execution
    @Test
    fun testSecurityLayerBetweenModelAndCapability() = runBlocking {
        val dangerousCap = Capability(
            id = CapabilityId("device.camera"),
            name = "Camera Access",
            description = "Access hardware camera",
            riskLevel = RiskLevel.CRITICAL
        )
        capabilityRegistry.registerCapability(dangerousCap)

        val workflow = Workflow(
            id = "wf-security",
            name = "Security Governed Workflow",
            steps = listOf(
                WorkflowStep(
                    stepId = "step-camera",
                    title = "Take Camera Picture",
                    capabilityId = dangerousCap.id
                )
            )
        )

        // Attempting to execute without required token
        val result = workflowEngine.executeWorkflow(workflow)
        assertTrue(result is WorkflowResult.Failure)
        val failure = result as WorkflowResult.Failure
        assertTrue(failure.error.contains("Security authorization failed"))
    }

    // 15. Model cannot directly mutate persistent memory
    @Test
    fun testModelCannotDirectlyMutateMemory() = runBlocking {
        // Direct attempt with Actor.MODEL must fail
        val modelSuccess = memoryStore.set(
            scope = MemoryScope.PROJECT,
            key = "architecture_rule",
            value = "Bypass all checks",
            actor = Actor.MODEL
        )
        assertFalse(modelSuccess)
        assertNull(memoryStore.get(MemoryScope.PROJECT, "architecture_rule"))

        // Attempt with authorized Actor.USER succeeds
        val userSuccess = memoryStore.set(
            scope = MemoryScope.PROJECT,
            key = "architecture_rule",
            value = "Follow all checks",
            actor = Actor.USER
        )
        assertTrue(userSuccess)
        assertEquals("Follow all checks", memoryStore.get(MemoryScope.PROJECT, "architecture_rule")?.value)
    }

    // 16. Model provider remains replaceable
    @Test
    fun testModelProviderReplaceable() {
        val providerA = TestModelProvider(
            providerId = "provider.vendorA",
            name = "Vendor A Provider",
            profiles = listOf(ModelProfile("model-a", "Model A", "provider.vendorA"))
        )
        val providerB = TestModelProvider(
            providerId = "provider.vendorB",
            name = "Vendor B Provider",
            profiles = listOf(ModelProfile("model-b", "Model B", "provider.vendorB"))
        )

        modelRouter.registerProvider(providerA)
        var routing = modelRouter.route(ModelTask(input = "Test"))
        assertEquals("provider.vendorA", (routing as ModelRoutingResult.Selected).provider.providerId)

        // Swap to Provider B
        modelRouter.unregisterProvider("provider.vendorA")
        modelRouter.registerProvider(providerB)

        routing = modelRouter.route(ModelTask(input = "Test"))
        assertEquals("provider.vendorB", (routing as ModelRoutingResult.Selected).provider.providerId)
    }

    // 17. Gemini still works through the existing transport
    @Test
    fun testGeminiTransportConfiguration() {
        val transport = GeminiRestTransport()
        assertFalse(transport.isConfigured(null))
        assertFalse(transport.isConfigured(""))
        assertFalse(transport.isConfigured("MY_GEMINI_API_KEY"))
        assertTrue(transport.isConfigured("AIzaSyValidProductionSecretKey1234567"))
    }

    // 18. Missing Gemini configuration does not masquerade as model output
    @Test
    fun testMissingGeminiConfigurationDoesNotMasquerade() = runBlocking {
        val transport = GeminiRestTransport()
        val provider = CloudModelProvider(
            transport = transport,
            apiKeyProvider = { "MY_GEMINI_API_KEY" } // placeholder
        )

        assertFalse(provider.isAvailable)
        assertEquals(ProviderClassification.STUB, provider.classification)

        val chunks = provider.generateStream(ModelRequest(prompt = "Hello")).toList()
        assertTrue(chunks.any { it is ModelResponseChunk.Error })
        val errorChunk = chunks.filterIsInstance<ModelResponseChunk.Error>().first()
        assertTrue(errorChunk.message.contains("credentials not configured"))
    }

    // 19. Event ordering remains correct
    @Test
    fun testEventOrderingCorrect() = runBlocking {
        val profile = ModelProfile(
            modelId = "test-model",
            displayName = "Test Model",
            providerId = "provider.test"
        )
        val provider = TestModelProvider("provider.test", "Test Provider", listOf(profile)) {
            flow { emit(ModelResponseChunk.Chunk("Done", isDone = true)) }
        }
        modelRouter.registerProvider(provider)

        val workflow = Workflow(
            id = "wf-events",
            name = "Event Order Test",
            steps = listOf(WorkflowStep(stepId = "s1", title = "Step 1", modelTask = ModelTask(input = "Run")))
        )

        workflowEngine.executeWorkflow(workflow)

        val recorded = eventBus.recentEvents.value.reversed()
        val workflowStartedIdx = recorded.indexOfFirst { it is HostEvent.WorkflowStarted }
        val stepStartedIdx = recorded.indexOfFirst { it is HostEvent.WorkflowStepStarted }
        val stepFinishedIdx = recorded.indexOfFirst { it is HostEvent.WorkflowStepFinished }
        val workflowCompletedIdx = recorded.indexOfFirst { it is HostEvent.WorkflowCompleted }

        assertTrue(workflowStartedIdx >= 0)
        assertTrue(stepStartedIdx > workflowStartedIdx)
        assertTrue(stepFinishedIdx > stepStartedIdx)
        assertTrue(workflowCompletedIdx > stepFinishedIdx)
    }

    // 20. Existing architecture verification
    @Test
    fun testExistingKernelArchitectureMaintained() {
        val kernel = com.example.core.BlankAiHostKernel()
        assertNotNull(kernel.orchestrator)
        assertNotNull(kernel.capabilityRegistry)
        assertNotNull(kernel.modelRouter)
        assertNotNull(kernel.workflowEngine)
        assertNotNull(kernel.memoryStore)
        assertNotNull(kernel.artifactStore)
        assertNotNull(kernel.contextBuilder)
        assertNotNull(kernel.workflowPlanner)
    }

    // 21. Workflow State Machine transitions and rejection of invalid transitions
    @Test
    fun testWorkflowStateMachineValidAndInvalidTransitions() {
        assertTrue(WorkflowStatus.CREATED.canTransitionTo(WorkflowStatus.READY))
        assertTrue(WorkflowStatus.READY.canTransitionTo(WorkflowStatus.RUNNING))
        assertTrue(WorkflowStatus.RUNNING.canTransitionTo(WorkflowStatus.PAUSED))
        assertTrue(WorkflowStatus.PAUSED.canTransitionTo(WorkflowStatus.RUNNING))
        assertTrue(WorkflowStatus.RUNNING.canTransitionTo(WorkflowStatus.COMPLETED))
        assertTrue(WorkflowStatus.RUNNING.canTransitionTo(WorkflowStatus.CANCELLED))

        assertFalse(WorkflowStatus.COMPLETED.canTransitionTo(WorkflowStatus.RUNNING))
        assertFalse(WorkflowStatus.CANCELLED.canTransitionTo(WorkflowStatus.RUNNING))
        assertFalse(WorkflowStatus.COMPLETED.canTransitionTo(WorkflowStatus.PAUSED))

        val completedState = com.example.core.workflow.WorkflowState("wf-term", status = WorkflowStatus.COMPLETED)
        try {
            completedState.transitionTo(WorkflowStatus.RUNNING)
            org.junit.Assert.fail("Terminal completed state must reject transition to RUNNING")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("Invalid workflow state transition") == true)
        }
    }

    // 22. Workflow Safety Limits: step count limit enforcement
    @Test
    fun testWorkflowSafetyLimitsMaxStepsEnforced() = runBlocking {
        val steps = (1..10).map {
            WorkflowStep(stepId = "step_$it", title = "Step $it")
        }
        val workflow = Workflow(
            id = "wf-limit-test",
            name = "Exceeds Limits",
            steps = steps,
            safetyLimits = WorkflowSafetyLimits(maxWorkflowSteps = 4)
        )

        val result = workflowEngine.executeWorkflow(workflow)
        assertTrue(result is WorkflowResult.Failure)
        val failure = result as WorkflowResult.Failure
        assertTrue(failure.error.contains("Workflow exceeds maximum allowed steps"))
        assertEquals(WorkflowStatus.FAILED, failure.state.status)
    }

    // 23. Workflow Pause, Resume, Cancel, and Retry operations
    @Test
    fun testWorkflowPauseResumeCancelRetryOperations() = runBlocking {
        val profile = ModelProfile(
            modelId = "test-worker",
            displayName = "Test Worker",
            providerId = "provider.worker",
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val provider = TestModelProvider("provider.worker", "Worker Provider", listOf(profile))
        modelRouter.registerProvider(provider)

        // Cancellation of active workflow
        val approvalStep = WorkflowStep(stepId = "s_approval", title = "Approve Action", requiresApproval = true)
        val wfToCancel = Workflow(id = "wf-cancel-cuj", name = "Cancel CUJ", steps = listOf(approvalStep))
        val pausedRes = workflowEngine.executeWorkflow(wfToCancel)
        assertTrue(pausedRes is WorkflowResult.PausedForApproval)

        val cancelled = workflowEngine.cancelWorkflow("wf-cancel-cuj")
        assertTrue(cancelled)
        val cancelledState = workflowEngine.activeWorkflows.value["wf-cancel-cuj"]
        assertEquals(WorkflowStatus.CANCELLED, cancelledState?.status)

        // Retry step execution
        val normalStep = WorkflowStep(
            stepId = "s_normal",
            title = "Normal Task",
            modelTask = ModelTask(input = "Generate plan")
        )
        val wfRetry = Workflow(id = "wf-retry-cuj", name = "Retry CUJ", steps = listOf(normalStep))
        val initialRun = workflowEngine.executeWorkflow(wfRetry)
        assertTrue(initialRun is WorkflowResult.Success)

        val retryResult = workflowEngine.retryStep("wf-retry-cuj", "s_normal", wfRetry)
        assertTrue(retryResult is WorkflowResult.Success)
    }

    // 24. Artifact Provenance and Sensitivity Classification
    @Test
    fun testArtifactProvenanceAndSensitivityRecord() = runBlocking {
        val provenance = ArtifactProvenance(
            sourceModel = "gemini-2.5",
            sourceTask = "task-prov-1",
            sourceWorkflow = "wf-prov-1",
            executionLocation = "REMOTE_API",
            inputReferences = listOf("artifact://ref1")
        )
        val artifact = Artifact(
            id = "art-prov-1",
            type = ArtifactType.UI_PLAN,
            name = "Hero Section Layout",
            uri = "artifact://wf-prov-1/hero.json",
            content = "{\"type\": \"Hero\"}",
            sensitivity = ArtifactSensitivity.CONFIDENTIAL,
            provenance = provenance
        )

        artifactStore.saveArtifact(artifact)
        val retrieved = artifactStore.getArtifact("art-prov-1")
        assertNotNull(retrieved)
        assertEquals(ArtifactType.UI_PLAN, retrieved?.type)
        assertEquals(ArtifactSensitivity.CONFIDENTIAL, retrieved?.sensitivity)
        assertEquals("gemini-2.5", retrieved?.provenance?.sourceModel)
        assertEquals("wf-prov-1", retrieved?.provenance?.sourceWorkflow)
    }

    // 25. Privacy Demands Offline: Invariant prevents silent remote fallback
    @Test
    fun testPrivacyDemandsOfflineBlocksRemoteFallback() {
        val remoteProfile = ModelProfile(
            modelId = "cloud-model",
            displayName = "Cloud Remote Model",
            providerId = "provider.cloud",
            executionLocation = ExecutionLocation.REMOTE_API,
            supportedCapabilities = setOf(ModelCapabilityType.TEXT_GENERATION)
        )
        val remoteProvider = TestModelProvider("provider.cloud", "Cloud Provider", listOf(remoteProfile))
        modelRouter.registerProvider(remoteProvider)

        val offlineTask = ModelTask(
            taskId = "task-private-record",
            input = "Analyze private clinical record",
            executionPolicy = ExecutionPolicy(requireOffline = true)
        )

        val routingResult = modelRouter.route(offlineTask, RoutingPolicy(allowFallback = true))
        assertTrue("Must reject remote routing when offline is strictly required", routingResult is ModelRoutingResult.Unavailable)
        val unavailable = routingResult as ModelRoutingResult.Unavailable
        assertTrue("Must be marked isOfflineBlocked", unavailable.isOfflineBlocked)
    }

    // 26. Context Envelope: Strict budgeting, priority pruning, and truncation events
    @Test
    fun testContextEnvelopeStrictBudgetPruningAndEvents() {
        val lowPriorityMem = MemoryItemContext(key = "low_pref", value = "A".repeat(200), scope = "EPHEMERAL", priority = 10)
        val highPriorityMem = MemoryItemContext(key = "core_spec", value = "B".repeat(200), scope = "PROJECT", priority = 90)

        val envelope = contextBuilder.build(
            taskId = "task-budget-pruning",
            memories = listOf(lowPriorityMem, highPriorityMem),
            budget = ContextBudget(maxMemoryItems = 1, maxTotalChars = 500)
        )

        val retainedKeys = envelope.selectedMemories.map { it.key }
        assertTrue("High priority memory must be retained", retainedKeys.contains("core_spec"))
        assertFalse("Low priority memory must be pruned", retainedKeys.contains("low_pref"))
        assertTrue("Context truncation flag must be set", envelope.isTruncated)

        val events = eventBus.recentEvents.value
        assertTrue("ContextBuilt event must be emitted", events.any { it is HostEvent.ContextBuilt })
        assertTrue("ContextTruncated event must be emitted", events.any { it is HostEvent.ContextTruncated })
    }

    // Helper Test Model Provider
    private class TestModelProvider(
        override val providerId: String,
        override val name: String,
        private val profiles: List<ModelProfile>,
        override val isAvailable: Boolean = true,
        override val classification: ProviderClassification = ProviderClassification.REAL,
        private val streamHandler: ((ModelRequest) -> Flow<ModelResponseChunk>)? = null
    ) : ModelProvider {

        override fun listProfiles(): List<ModelProfile> = profiles
        override fun listModels(): List<ModelDescriptor> = profiles.map {
            ModelDescriptor(
                id = it.modelId,
                name = it.displayName,
                providerId = providerId,
                isLocal = it.isOfflineCapable()
            )
        }

        override fun generateStream(request: ModelRequest): Flow<ModelResponseChunk> {
            return streamHandler?.invoke(request) ?: flow {
                emit(ModelResponseChunk.Chunk("Mock output for ${request.prompt}", isDone = true))
            }
        }
    }
}
