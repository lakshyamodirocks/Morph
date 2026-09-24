package com.example.core.capability

import org.json.JSONArray
import org.json.JSONObject

/**
 * Standard classification of tool execution errors.
 */
enum class ToolErrorClassification {
    INVALID_TOOL,
    INVALID_ARGUMENTS,
    CAPABILITY_UNAVAILABLE,
    AUTHORIZATION_REQUIRED,
    AUTHORIZATION_DENIED,
    PERMISSION_DENIED,
    TIMEOUT,
    CANCELLED,
    PROVIDER_ERROR,
    EXECUTION_ERROR,
    SAFETY_LIMIT_EXCEEDED
}

/**
 * Structured, provider-neutral execution result returned from a model tool call.
 */
data class ToolExecutionResult(
    val toolCallId: String,
    val capabilityId: CapabilityId,
    val success: Boolean,
    val structuredOutput: Map<String, Any?> = emptyMap(),
    val rawOutput: String = "",
    val errorClassification: ToolErrorClassification? = null,
    val errorMessage: String? = null,
    val executionDurationMs: Long = 0,
    val authorizationStatus: String = "GRANTED"
) {
    fun toResultJson(): String {
        val root = JSONObject()
        root.put("toolCallId", toolCallId)
        root.put("capabilityId", capabilityId.value)
        root.put("success", success)
        if (errorMessage != null) {
            root.put("error", errorMessage)
            root.put("errorClassification", errorClassification?.name ?: "EXECUTION_ERROR")
        }
        if (rawOutput.isNotEmpty()) {
            root.put("output", rawOutput)
        }
        if (structuredOutput.isNotEmpty()) {
            root.put("data", JSONObject(structuredOutput))
        }
        return root.toString()
    }

    companion object {
        fun failure(
            toolCallId: String,
            capabilityId: CapabilityId,
            errorClassification: ToolErrorClassification,
            message: String,
            durationMs: Long = 0
        ): ToolExecutionResult = ToolExecutionResult(
            toolCallId = toolCallId,
            capabilityId = capabilityId,
            success = false,
            errorClassification = errorClassification,
            errorMessage = message,
            executionDurationMs = durationMs
        )
    }
}

/**
 * Validates tool-call arguments against a Capability's input schema.
 * Rejects malformed JSON, missing required fields, or invalid types.
 * Invariant: Never crashes the runtime on malformed model outputs.
 */
object CapabilityArgumentValidator {

    sealed interface ValidationResult {
        data class Valid(val parsedMap: Map<String, Any?>) : ValidationResult
        data class Invalid(val reason: String, val classification: ToolErrorClassification = ToolErrorClassification.INVALID_ARGUMENTS) : ValidationResult
    }

    fun validate(capability: Capability, argumentsJson: String?): ValidationResult {
        val schema = capability.inputSchema
        val parsedMap = mutableMapOf<String, Any?>()

        // 1. If empty schema is expected
        if (schema.fields.isEmpty()) {
            return ValidationResult.Valid(emptyMap())
        }

        // 2. Parse arguments JSON safely
        val jsonObject = try {
            if (argumentsJson.isNullOrBlank()) {
                JSONObject()
            } else {
                JSONObject(argumentsJson.trim())
            }
        } catch (t: Throwable) {
            return ValidationResult.Invalid("Malformed JSON in tool arguments: ${t.message}")
        }

        // 3. Verify each declared field
        for (field in schema.fields) {
            if (!jsonObject.has(field.name)) {
                if (field.required) {
                    if (field.defaultValue != null) {
                        parsedMap[field.name] = field.defaultValue
                    } else {
                        return ValidationResult.Invalid("Missing required argument '${field.name}' for capability ${capability.id.value}")
                    }
                }
                continue
            }

            val rawVal = jsonObject.get(field.name)
            if (rawVal == JSONObject.NULL) {
                if (field.required) {
                    return ValidationResult.Invalid("Argument '${field.name}' cannot be null")
                }
                parsedMap[field.name] = null
                continue
            }

            // Type check
            when (field.type) {
                SchemaDataType.STRING -> {
                    if (rawVal !is String && rawVal !is Number && rawVal !is Boolean) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type STRING")
                    }
                    parsedMap[field.name] = rawVal.toString()
                }
                SchemaDataType.INTEGER -> {
                    if (rawVal !is Int && rawVal !is Long && (rawVal !is Number || rawVal.toDouble() != rawVal.toLong().toDouble())) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type INTEGER")
                    }
                    parsedMap[field.name] = (rawVal as Number).toLong()
                }
                SchemaDataType.NUMBER -> {
                    if (rawVal !is Number) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type NUMBER")
                    }
                    parsedMap[field.name] = rawVal.toDouble()
                }
                SchemaDataType.BOOLEAN -> {
                    if (rawVal !is Boolean) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type BOOLEAN")
                    }
                    parsedMap[field.name] = rawVal
                }
                SchemaDataType.OBJECT -> {
                    if (rawVal !is JSONObject) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type OBJECT")
                    }
                    parsedMap[field.name] = rawVal
                }
                SchemaDataType.ARRAY -> {
                    if (rawVal !is JSONArray) {
                        return ValidationResult.Invalid("Argument '${field.name}' must be of type ARRAY")
                    }
                    parsedMap[field.name] = rawVal
                }
            }
        }

        // Also copy any extra non-conflicting arguments passed by model
        val keys = jsonObject.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!parsedMap.containsKey(key)) {
                parsedMap[key] = jsonObject.opt(key)
            }
        }

        return ValidationResult.Valid(parsedMap)
    }
}
