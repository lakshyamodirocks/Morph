package com.example

import com.example.core.capability.Capability
import com.example.core.capability.CapabilityArgumentValidator
import com.example.core.capability.CapabilityId
import com.example.core.capability.CapabilityRegistry
import com.example.core.capability.CapabilitySchema
import com.example.core.capability.CapabilityState
import com.example.core.capability.CapabilityToolAdapter
import com.example.core.capability.DefaultCapabilityRegistry
import com.example.core.capability.ModelToolExecutionBridge
import com.example.core.capability.SchemaDataType
import com.example.core.capability.SchemaField
import com.example.core.capability.ToolErrorClassification
import com.example.core.event.DefaultEventBus
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelToolCall
import com.example.core.model.transport.GeminiRestTransport
import com.example.core.provider.CapabilityProvider
import com.example.core.provider.CapabilityResult
import com.example.core.provider.ExecutionContext
import com.example.core.provider.ProviderId
import com.example.core.security.DefaultSecurityManager
import com.example.core.security.RiskLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ModelToolExecutionBridgeTest {

    @Test
    fun testCapabilityToolAdapterFiltersAndMapsCorrectly() = runBlocking {
        val registry = DefaultCapabilityRegistry()

        val addressableCap = Capability(
            id = CapabilityId("workspace.write_file"),
            name = "Write File",
            description = "Writes content to a workspace file",
            inputSchema = CapabilitySchema(
                name = "WriteFileInput",
                fields = listOf(
                    SchemaField("path", SchemaDataType.STRING, "File path", required = true),
                    SchemaField("content", SchemaDataType.STRING, "File text content", required = true)
                )
            ),
            riskLevel = RiskLevel.MEDIUM,
            isModelAddressable = true,
            lifecycleState = CapabilityState.AVAILABLE
        )

        val internalCap = Capability(
            id = CapabilityId("system.internal_memory_dump"),
            name = "Internal Dump",
            description = "Internal debug dump",
            riskLevel = RiskLevel.HIGH,
            isModelAddressable = false, // Must NOT be exposed to models
            lifecycleState = CapabilityState.AVAILABLE
        )

        val deprecatedCap = Capability(
            id = CapabilityId("legacy.old_tool"),
            name = "Legacy Tool",
            description = "Old tool",
            isModelAddressable = true,
            lifecycleState = CapabilityState.DISABLED // Must NOT be exposed
        )

        registry.registerCapability(addressableCap)
        registry.registerCapability(internalCap)
        registry.registerCapability(deprecatedCap)

        val tools = CapabilityToolAdapter.toModelTools(registry)

        assertEquals(1, tools.size)
        val tool = tools.first()
        assertEquals("workspace_write_file", tool.name)
        assertEquals(CapabilityId("workspace.write_file"), tool.capabilityId)
        assertEquals(RiskLevel.MEDIUM, tool.riskLevel)
        assertTrue(tool.parametersJsonSchema.contains("\"path\""))
        assertTrue(tool.parametersJsonSchema.contains("\"content\""))
    }

    @Test
    fun testCapabilityArgumentValidator() {
        val cap = Capability(
            id = CapabilityId("test.cap"),
            name = "Test Cap",
            description = "Test Description",
            inputSchema = CapabilitySchema(
                name = "TestInput",
                fields = listOf(
                    SchemaField("target", SchemaDataType.STRING, "Target name", required = true),
                    SchemaField("count", SchemaDataType.INTEGER, "Target count", required = false)
                )
            )
        )

        // Valid JSON
        val validResult = CapabilityArgumentValidator.validate(cap, """{"target": "note.txt", "count": 5}""")
        assertTrue(validResult is CapabilityArgumentValidator.ValidationResult.Valid)
        val map = (validResult as CapabilityArgumentValidator.ValidationResult.Valid).parsedMap
        assertEquals("note.txt", map["target"])
        assertEquals(5L, map["count"])

        // Malformed JSON syntax
        val malformedResult = CapabilityArgumentValidator.validate(cap, """{target: "note.txt" invalid""")
        assertTrue(malformedResult is CapabilityArgumentValidator.ValidationResult.Invalid)
        assertEquals(ToolErrorClassification.INVALID_ARGUMENTS, (malformedResult as CapabilityArgumentValidator.ValidationResult.Invalid).classification)

        // Missing required parameter
        val missingResult = CapabilityArgumentValidator.validate(cap, """{"count": 3}""")
        assertTrue(missingResult is CapabilityArgumentValidator.ValidationResult.Invalid)
        assertTrue((missingResult as CapabilityArgumentValidator.ValidationResult.Invalid).reason.contains("target"))
    }

    @Test
    fun testModelToolExecutionBridgeEnforcesSecurity() = runBlocking {
        val registry = DefaultCapabilityRegistry()
        val securityManager = DefaultSecurityManager()
        val eventBus = DefaultEventBus()
        val bridge = ModelToolExecutionBridge(registry, securityManager, eventBus)

        // Register a HIGH risk capability
        val dangerousCap = Capability(
            id = CapabilityId("system.modify_settings"),
            name = "Modify Settings",
            description = "Modifies device settings",
            inputSchema = CapabilitySchema(
                name = "ModifySettingsInput",
                fields = listOf(
                    SchemaField("key", SchemaDataType.STRING, "Setting key", required = true)
                )
            ),
            riskLevel = RiskLevel.HIGH,
            isModelAddressable = true
        )
        registry.registerCapability(dangerousCap)

        var providerInvoked = false
        val mockProvider = object : CapabilityProvider {
            override val providerId: ProviderId = ProviderId("test.provider")
            override val name: String = "Test Provider"
            override val description: String = "Test Provider Description"
            override val supportedCapabilities: Set<CapabilityId> = setOf(dangerousCap.id)
            override fun isAvailable(context: ExecutionContext): Boolean = true
            override suspend fun execute(
                capabilityId: CapabilityId,
                input: Map<String, Any?>,
                context: ExecutionContext
            ): CapabilityResult {
                providerInvoked = true
                return CapabilityResult.Success(rawText = "Executed successfully")
            }
        }
        registry.registerProvider(mockProvider)

        val toolCall = ModelToolCall(
            callId = "call-1",
            functionName = "system_modify_settings",
            argumentsJson = """{"key": "screen_brightness"}"""
        )

        // Call without confirmation token -> MODEL != AUTHORITY, MUST require authorization
        val unconfirmedResult = bridge.executeToolCall(
            toolCall = toolCall,
            caller = "model_agent",
            providedTokens = emptySet()
        )

        assertFalse(unconfirmedResult.success)
        assertEquals(ToolErrorClassification.AUTHORIZATION_REQUIRED, unconfirmedResult.errorClassification)
        assertFalse(providerInvoked)

        // Call with explicit user confirmation token -> should be authorized and executed
        val token = securityManager.issueConfirmationToken("Execute ${dangerousCap.name}")
        val confirmedResult = bridge.executeToolCall(
            toolCall = toolCall,
            caller = "model_agent",
            providedTokens = setOf(token)
        )

        assertTrue(confirmedResult.success)
        assertTrue(providerInvoked)
        assertEquals("Executed successfully", confirmedResult.rawOutput)
    }

    @Test
    fun testGeminiTransportBuildRequestBodyIncludesTools() {
        val transport = GeminiRestTransport()
        val tools = listOf(
            com.example.core.model.ModelToolDeclaration(
                name = "create_note",
                description = "Creates a note",
                parametersJsonSchema = """{"type":"OBJECT","properties":{"title":{"type":"STRING"}},"required":["title"]}""",
                capabilityId = CapabilityId("create.note"),
                riskLevel = RiskLevel.LOW
            )
        )

        val req = ModelRequest(
            prompt = "Please create a note for me",
            tools = tools
        )

        val body = transport.buildRequestBodyJson(req)
        assertTrue(body.has("tools"))
        val toolsArr = body.getJSONArray("tools")
        assertEquals(1, toolsArr.length())
        val toolObj = toolsArr.getJSONObject(0)
        assertTrue(toolObj.has("functionDeclarations"))
        val fnDec = toolObj.getJSONArray("functionDeclarations").getJSONObject(0)
        assertEquals("create_note", fnDec.getString("name"))
    }

    @Test
    fun testGeminiTransportParseSsePayloadExtractsFunctionCall() {
        val transport = GeminiRestTransport()
        val sseChunk = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "functionCall": {
                          "name": "workspace_write_file",
                          "args": {
                            "path": "hello.txt",
                            "content": "world"
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val chunks = transport.parseSsePayload(sseChunk)
        assertEquals(1, chunks.size)
        val chunk = chunks.first()
        assertTrue(chunk is ModelResponseChunk.ToolCall)
        val toolCall = (chunk as ModelResponseChunk.ToolCall).toolCall
        assertEquals("workspace_write_file", toolCall.functionName)
        assertTrue(toolCall.argumentsJson.contains("\"hello.txt\""))
        assertTrue(toolCall.argumentsJson.contains("\"world\""))
    }
}
