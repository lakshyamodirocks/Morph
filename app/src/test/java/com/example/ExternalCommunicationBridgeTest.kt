package com.example

import com.example.core.artifact.DefaultArtifactStore
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.event.DefaultEventBus
import com.example.core.external.ExternalCommunicationManager
import com.example.core.external.ExternalResultEnvelope
import com.example.core.external.ExternalTaskEnvelope
import com.example.core.external.ExternalTaskStatus
import com.example.core.model.fleet.InstalledLocalModel
import com.example.core.model.fleet.LocalModelStatus
import com.example.core.model.LocalModelProvider
import com.example.core.security.DefaultSecurityManager
import com.example.core.workspace.DefaultWorkspaceManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalCommunicationBridgeTest {

    @Test
    fun testExternalTaskEnvelopeSerializationRoundTrip() {
        val original = ExternalTaskEnvelope(
            requestId = "req-123",
            conversationId = "conv-456",
            projectId = "proj-789",
            taskId = "task-abc",
            source = "ChatGPT-Plus-Agent",
            intent = "CREATE_PROJECT_NOTE",
            instruction = "Morph communication bridge test.",
            contextReferences = listOf("ref-1", "ref-2"),
            artifactReferences = listOf("art-1"),
            constraints = listOf("max-tokens-500"),
            authorizationScope = "STANDARD",
            requestedOutputFormat = "JSON",
            priority = 1,
            correlationId = "corr-xyz"
        )

        val json = original.toJson()
        val parsed = ExternalTaskEnvelope.fromJson(json)

        assertEquals(original.requestId, parsed.requestId)
        assertEquals(original.conversationId, parsed.conversationId)
        assertEquals(original.projectId, parsed.projectId)
        assertEquals(original.taskId, parsed.taskId)
        assertEquals(original.source, parsed.source)
        assertEquals(original.intent, parsed.intent)
        assertEquals(original.instruction, parsed.instruction)
        assertEquals(original.contextReferences, parsed.contextReferences)
        assertEquals(original.artifactReferences, parsed.artifactReferences)
        assertEquals(original.constraints, parsed.constraints)
        assertEquals(original.authorizationScope, parsed.authorizationScope)
        assertEquals(original.priority, parsed.priority)
        assertEquals(original.correlationId, parsed.correlationId)
    }

    @Test
    fun testAuthenticationRejection() = runBlocking {
        val tempDir = Files.createTempDirectory("morph-ext-test-auth").toFile()
        val workspaceManager = DefaultWorkspaceManager(tempDir)
        val artifactStore = DefaultArtifactStore(workspaceManager)
        val eventBus = DefaultEventBus()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val securityManager = DefaultSecurityManager()

        val manager = ExternalCommunicationManager(
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            artifactStore = artifactStore,
            workspaceManager = workspaceManager,
            eventBus = eventBus,
            sharedSecretProvider = { "secret-key-12345" }
        )

        val envelope = ExternalTaskEnvelope(
            intent = "CREATE_PROJECT_NOTE",
            instruction = "Unauthorized instruction"
        )

        // Missing or invalid secret
        val result = manager.submitTask(envelope, providedAuthSecret = "wrong-secret")
        assertEquals(ExternalTaskStatus.FAILED, result.status)
        assertTrue(result.resultSummary.contains("Authentication failed"))
        assertTrue(result.errors.contains("UNAUTHORIZED_ACCESS"))
    }

    @Test
    fun testSection39IdealFirstAutomationTestScenario() = runBlocking {
        // Safe end-to-end verification of the Morph External AI Communication loop:
        // 1. External AI asks Morph to create a project note containing: "Morph communication bridge test."
        // 2. Morph accepts, validates, creates artifact, stores note, returns structured result.
        // 3. External AI reads result and tells Morph to append: "communication confirmed."
        // 4. Morph correlates the task, reads the referenced artifact, performs append, returns updated result.

        val tempDir = Files.createTempDirectory("morph-ext-test-sec39").toFile()
        val workspaceManager = DefaultWorkspaceManager(tempDir)
        val artifactStore = DefaultArtifactStore(workspaceManager)
        val eventBus = DefaultEventBus()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val securityManager = DefaultSecurityManager()

        val secret = "bridge-auth-secret"
        val manager = ExternalCommunicationManager(
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            artifactStore = artifactStore,
            workspaceManager = workspaceManager,
            eventBus = eventBus,
            sharedSecretProvider = { secret }
        )

        // Step 1: External AI sends CREATE_PROJECT_NOTE
        val request1 = ExternalTaskEnvelope(
            requestId = "req-001",
            taskId = "task-note-1",
            source = "External-AI-Assistant",
            intent = "CREATE_PROJECT_NOTE",
            instruction = "Morph communication bridge test.",
            correlationId = "corr-turn-1"
        )

        val result1 = manager.submitTask(request1, providedAuthSecret = secret)

        assertEquals(ExternalTaskStatus.COMPLETED, result1.status)
        assertTrue(result1.resultSummary.contains("Created project note"))
        assertEquals(1, result1.artifacts.size)
        val createdArtifactUri = result1.artifacts.first()
        assertNotNull(createdArtifactUri)

        // Step 2: External AI references created artifact and sends APPEND_PROJECT_NOTE
        val request2 = ExternalTaskEnvelope(
            requestId = "req-002",
            taskId = "task-note-2",
            source = "External-AI-Assistant",
            intent = "APPEND_PROJECT_NOTE",
            instruction = "communication confirmed.",
            artifactReferences = listOf(createdArtifactUri),
            correlationId = "corr-turn-2"
        )

        val result2 = manager.submitTask(request2, providedAuthSecret = secret)

        assertEquals(ExternalTaskStatus.COMPLETED, result2.status)
        assertTrue(result2.resultSummary.contains("Appended to project note"))

        // Verify artifact content in store
        val storedArtifact = artifactStore.getArtifactByUri(createdArtifactUri) ?: artifactStore.getArtifact(createdArtifactUri)
        assertNotNull(storedArtifact)
        val text = storedArtifact!!.content
        assertTrue(text.contains("Morph communication bridge test."))
        assertTrue(text.contains("communication confirmed."))
    }

    @Test
    fun testCorrelationDeduplication() = runBlocking {
        val tempDir = Files.createTempDirectory("morph-ext-test-dedup").toFile()
        val workspaceManager = DefaultWorkspaceManager(tempDir)
        val artifactStore = DefaultArtifactStore(workspaceManager)
        val eventBus = DefaultEventBus()
        val capabilityRegistry = DefaultCapabilityRegistry()
        val securityManager = DefaultSecurityManager()

        val secret = "bridge-auth-secret"
        val manager = ExternalCommunicationManager(
            capabilityRegistry = capabilityRegistry,
            securityManager = securityManager,
            artifactStore = artifactStore,
            workspaceManager = workspaceManager,
            eventBus = eventBus,
            sharedSecretProvider = { secret }
        )

        val taskEnvelope = ExternalTaskEnvelope(
            requestId = "req-dup-1",
            taskId = "task-dup-1",
            intent = "CREATE_PROJECT_NOTE",
            instruction = "Idempotent note creation.",
            correlationId = "unique-client-correlation-999"
        )

        val firstResult = manager.submitTask(taskEnvelope, providedAuthSecret = secret)
        assertEquals(ExternalTaskStatus.COMPLETED, firstResult.status)

        // Resubmit identical task with same correlationId
        val duplicateEnvelope = taskEnvelope.copy(requestId = "req-dup-2")
        val duplicateResult = manager.submitTask(duplicateEnvelope, providedAuthSecret = secret)

        assertTrue(duplicateResult.resultSummary.contains("[DUPLICATE_REQUEST_SKIPPED]"))
    }

    @Test
    fun testLocalModelInstallationTruthfulness() {
        // Verify Section 37 truthful representation without faking weights
        val localProvider = LocalModelProvider()
        assertFalse("Local model provider should not be available before weights are ready", localProvider.isAvailable)

        val installedModel = InstalledLocalModel(
            modelId = "gemma-2b-it-q4",
            version = "2.0.0",
            status = LocalModelStatus.CONFIGURATION_REQUIRED,
            health = "Awaiting GGUF weights in /workspace/models"
        )

        localProvider.registerInstalledModel(installedModel)

        assertEquals(1, localProvider.installedModels.size)
        val registered = localProvider.installedModels.first()
        assertEquals("gemma-2b-it-q4", registered.modelId)
        assertEquals(LocalModelStatus.CONFIGURATION_REQUIRED, registered.status)
        assertFalse("Provider must remain unavailable while CONFIGURATION_REQUIRED", localProvider.isAvailable)
    }
}
