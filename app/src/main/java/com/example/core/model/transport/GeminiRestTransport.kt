package com.example.core.model.transport

import com.example.core.conversation.MessageRole
import com.example.core.model.ModelRequest
import com.example.core.model.ModelResponseChunk
import com.example.core.model.ModelTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.util.concurrent.TimeUnit

/**
 * Production-ready REST transport connecting to Google Generative Language API.
 * Uses Server-Sent Events (SSE) streaming with OkHttp.
 *
 * Implements strict credential validation:
 * Does NOT execute network calls if the placeholder value 'MY_GEMINI_API_KEY' is detected.
 */
class GeminiRestTransport(
    private val client: OkHttpClient = defaultClient(),
    private val modelName: String = "gemini-3.5-flash"
) : ModelTransport {

    override val transportName: String = "Google Gemini REST Transport ($modelName)"

    override fun isConfigured(apiKey: String?): Boolean {
        if (apiKey.isNullOrBlank()) return false
        val trimmed = apiKey.trim()
        return trimmed != "MY_GEMINI_API_KEY" &&
               trimmed != "DEFAULT_KEY" &&
               trimmed != "null" &&
               trimmed.length >= 8
    }

    override fun stream(request: ModelRequest, apiKey: String?): Flow<ModelResponseChunk> = flow {
        if (!isConfigured(apiKey)) {
            emit(
                ModelResponseChunk.Error(
                    "Cloud model credentials not configured. Please add GEMINI_API_KEY in the AI Studio Secrets panel."
                )
            )
            return@flow
        }

        val jsonBody = buildRequestBodyJson(request)
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val httpRequestBody = jsonBody.toString().toRequestBody(mediaType)

        val endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:streamGenerateContent?alt=sse&key=${apiKey?.trim()}"

        val httpRequest = Request.Builder()
            .url(endpointUrl)
            .post(httpRequestBody)
            .header("Content-Type", "application/json")
            .build()

        try {
            val response = client.newCall(httpRequest).execute()
            if (!response.isSuccessful) {
                val errorBody = response.body?.string() ?: "No error body"
                emit(ModelResponseChunk.Error("Gemini API Error (HTTP ${response.code}): $errorBody"))
                return@flow
            }

            val responseBody = response.body
            if (responseBody == null) {
                emit(ModelResponseChunk.Error("Gemini API returned empty response body"))
                return@flow
            }

            BufferedReader(responseBody.charStream()).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val currentLine = line?.trim() ?: continue
                    if (!currentLine.startsWith("data:")) continue

                    val jsonPayload = currentLine.removePrefix("data:").trim()
                    if (jsonPayload.isEmpty() || jsonPayload == "[DONE]") continue

                    try {
                        val chunks = parseSsePayload(jsonPayload)
                        for (c in chunks) {
                            emit(c)
                        }
                    } catch (e: Exception) {
                        // Skip malformed chunk in SSE stream without terminating connection
                    }
                }
            }

            emit(ModelResponseChunk.Chunk(text = "", isDone = true))

        } catch (t: Throwable) {
            emit(ModelResponseChunk.Error("Network error calling Gemini API: ${t.message}", t))
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Parses a single SSE JSON payload into ModelResponseChunk items.
     * Handles both text content and structured functionCall objects.
     */
    fun parseSsePayload(jsonPayload: String): List<ModelResponseChunk> {
        val results = mutableListOf<ModelResponseChunk>()
        val parsed = JSONObject(jsonPayload)
        val candidates = parsed.optJSONArray("candidates")
        if (candidates != null && candidates.length() > 0) {
            val candidate = candidates.getJSONObject(0)
            val content = candidate.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    val text = part.optString("text", "")
                    if (text.isNotEmpty()) {
                        results.add(ModelResponseChunk.Chunk(text = text))
                    }
                    val functionCall = part.optJSONObject("functionCall")
                    if (functionCall != null) {
                        val fnName = functionCall.optString("name", "")
                        val argsObj = functionCall.optJSONObject("args") ?: JSONObject()
                        if (fnName.isNotEmpty()) {
                            results.add(
                                ModelResponseChunk.ToolCall(
                                    toolCall = com.example.core.model.ModelToolCall(
                                        callId = "call-${java.util.UUID.randomUUID().toString().take(8)}",
                                        functionName = fnName,
                                        argumentsJson = argsObj.toString()
                                    ),
                                    isDone = true
                                )
                            )
                        }
                    }
                }
            }
        }
        return results
    }

    fun buildRequestBodyJson(request: ModelRequest): JSONObject {
        val root = JSONObject()
        val contentsArray = JSONArray()

        // Include last turns of conversation history for multi-turn reasoning
        val recentHistory = request.conversationHistory.takeLast(10)
        for (msg in recentHistory) {
            when (msg.role) {
                MessageRole.USER -> {
                    val text = msg.textSummary()
                    if (text.isNotBlank()) {
                        val contentObj = JSONObject()
                        contentObj.put("role", "user")
                        val partsArray = JSONArray()
                        partsArray.put(JSONObject().put("text", text))
                        contentObj.put("parts", partsArray)
                        contentsArray.put(contentObj)
                    }
                }
                MessageRole.ASSISTANT -> {
                    val contentObj = JSONObject()
                    contentObj.put("role", "model")
                    val partsArray = JSONArray()
                    for (c in msg.contents) {
                        when (c) {
                            is com.example.core.conversation.MessageContent.Text -> {
                                if (c.text.isNotBlank()) {
                                    partsArray.put(JSONObject().put("text", c.text))
                                }
                            }
                            is com.example.core.conversation.MessageContent.ToolCall -> {
                                val funcCall = JSONObject()
                                funcCall.put("name", c.capabilityId.replace('.', '_'))
                                try {
                                    funcCall.put("args", JSONObject(c.argumentsJson))
                                } catch (e: Exception) {
                                    funcCall.put("args", JSONObject())
                                }
                                partsArray.put(JSONObject().put("functionCall", funcCall))
                            }
                            else -> Unit
                        }
                    }
                    if (partsArray.length() > 0) {
                        contentObj.put("parts", partsArray)
                        contentsArray.put(contentObj)
                    }
                }
                MessageRole.TOOL -> {
                    val contentObj = JSONObject()
                    contentObj.put("role", "tool")
                    val partsArray = JSONArray()
                    for (c in msg.contents) {
                        if (c is com.example.core.conversation.MessageContent.ToolResult) {
                            val funcResp = JSONObject()
                            funcResp.put("name", c.capabilityId.replace('.', '_'))
                            val respObj = JSONObject()
                            respObj.put("output", c.resultJson)
                            funcResp.put("response", respObj)
                            partsArray.put(JSONObject().put("functionResponse", funcResp))
                        }
                    }
                    if (partsArray.length() > 0) {
                        contentObj.put("parts", partsArray)
                        contentsArray.put(contentObj)
                    }
                }
                else -> Unit
            }
        }

        // Add current user prompt if not empty
        if (request.prompt.isNotBlank()) {
            val currentContent = JSONObject()
            currentContent.put("role", "user")
            val currentParts = JSONArray()
            currentParts.put(JSONObject().put("text", request.prompt))
            currentContent.put("parts", currentParts)
            contentsArray.put(currentContent)
        }

        root.put("contents", contentsArray)

        // System instruction
        if (!request.systemInstruction.isNullOrBlank()) {
            val systemObj = JSONObject()
            val sysParts = JSONArray()
            sysParts.put(JSONObject().put("text", request.systemInstruction))
            systemObj.put("parts", sysParts)
            root.put("systemInstruction", systemObj)
        }

        // Tools (Function Declarations)
        if (request.tools.isNotEmpty()) {
            val toolsArray = JSONArray()
            val toolObj = JSONObject()
            val funcDeclarations = JSONArray()
            for (tool in request.tools) {
                val funcObj = JSONObject()
                funcObj.put("name", tool.name)
                funcObj.put("description", tool.description)
                try {
                    funcObj.put("parameters", JSONObject(tool.parametersJsonSchema))
                } catch (e: Exception) {
                    funcObj.put("parameters", JSONObject().put("type", "OBJECT"))
                }
                funcDeclarations.put(funcObj)
            }
            toolObj.put("functionDeclarations", funcDeclarations)
            toolsArray.put(toolObj)
            root.put("tools", toolsArray)
        }

        // Generation config
        val genConfig = JSONObject()
        genConfig.put("temperature", request.parameters.temperature)
        request.parameters.maxOutputTokens?.let { genConfig.put("maxOutputTokens", it) }
        request.parameters.topP?.let { genConfig.put("topP", it) }
        request.parameters.topK?.let { genConfig.put("topK", it) }
        root.put("generationConfig", genConfig)

        return root
    }

    companion object {
        fun defaultClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }
    }
}
