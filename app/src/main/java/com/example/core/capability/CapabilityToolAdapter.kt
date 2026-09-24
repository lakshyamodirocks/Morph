package com.example.core.capability

import com.example.core.model.ModelToolDeclaration
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adapter converting CapabilityRegistry definitions into provider-neutral ModelToolDeclaration contracts.
 * Enforces the invariant: CapabilityRegistry is the authority; models see only addressable, available tools.
 */
object CapabilityToolAdapter {

    /**
     * Converts a dot-notated CapabilityId into a function name suitable for model tools.
     * E.g. "files.read" -> "files_read"
     */
    fun toFunctionName(capabilityId: CapabilityId): String {
        return capabilityId.value.replace('.', '_')
    }

    /**
     * Resolves a function name back into a CapabilityId.
     * Handles exact match, converted underscore/dot formats, and scanning registry capabilities.
     */
    fun resolveCapabilityId(functionName: String, registry: CapabilityRegistry? = null): CapabilityId {
        // Check direct match in registry first
        val direct = CapabilityId(functionName)
        if (registry?.getCapability(direct) != null) return direct

        // Check if any registered capability's function name matches
        registry?.capabilities?.value?.values?.find { toFunctionName(it.id) == functionName }?.let {
            return it.id
        }

        // Check converted format
        val dotFormat = CapabilityId(functionName.replace('_', '.'))
        if (registry?.getCapability(dotFormat) != null) return dotFormat

        return dotFormat
    }

    /**
     * Converts a Capability into a provider-neutral ModelToolDeclaration.
     */
    fun toModelToolDeclaration(capability: Capability): ModelToolDeclaration {
        val functionName = toFunctionName(capability.id)
        val schemaJson = schemaToJsonSchema(capability.inputSchema)

        return ModelToolDeclaration(
            name = functionName,
            description = capability.description,
            parametersJsonSchema = schemaJson,
            capabilityId = capability.id,
            riskLevel = capability.riskLevel,
            requiresUserAuthorization = (capability.riskLevel == com.example.core.security.RiskLevel.HIGH ||
                    capability.riskLevel == com.example.core.security.RiskLevel.CRITICAL),
            isAvailable = (capability.lifecycleState == CapabilityState.AVAILABLE),
            executionMode = capability.executionMode
        )
    }

    /**
     * Filters and exports model-addressable tools from a CapabilityRegistry.
     * Excludes unavailable, disabled, or unaddressable capabilities.
     */
    fun toModelTools(
        registry: CapabilityRegistry,
        allowedCapabilities: Set<CapabilityId>? = null,
        requireAvailable: Boolean = true
    ): List<ModelToolDeclaration> {
        val allCapabilities = registry.capabilities.value.values

        return allCapabilities
            .filter { cap ->
                cap.isModelAddressable &&
                (allowedCapabilities == null || allowedCapabilities.contains(cap.id)) &&
                (!requireAvailable || cap.lifecycleState == CapabilityState.AVAILABLE)
            }
            .map { toModelToolDeclaration(it) }
    }

    /**
     * Converts a CapabilitySchema to an OpenAPI / JSON Schema compliant JSON string.
     */
    fun schemaToJsonSchema(schema: CapabilitySchema): String {
        val root = JSONObject()
        root.put("type", "OBJECT")

        val properties = JSONObject()
        val requiredArray = JSONArray()

        for (field in schema.fields) {
            val fieldObj = JSONObject()
            fieldObj.put("type", field.type.name)
            fieldObj.put("description", field.description)
            if (field.defaultValue != null) {
                fieldObj.put("default", field.defaultValue)
            }
            properties.put(field.name, fieldObj)

            if (field.required) {
                requiredArray.put(field.name)
            }
        }

        root.put("properties", properties)
        if (requiredArray.length() > 0) {
            root.put("required", requiredArray)
        }

        return root.toString()
    }
}
