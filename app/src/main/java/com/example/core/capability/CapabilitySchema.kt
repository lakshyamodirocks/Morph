package com.example.core.capability

/**
 * Data types supported by capability schemas.
 */
enum class SchemaDataType {
    STRING,
    INTEGER,
    NUMBER,
    BOOLEAN,
    OBJECT,
    ARRAY
}

/**
 * Field specification within a capability schema.
 */
data class SchemaField(
    val name: String,
    val type: SchemaDataType,
    val description: String,
    val required: Boolean = true,
    val defaultValue: String? = null
)

/**
 * Schema definition describing inputs or outputs for a Capability.
 */
data class CapabilitySchema(
    val name: String,
    val fields: List<SchemaField> = emptyList(),
    val description: String = ""
) {
    companion object {
        val EMPTY = CapabilitySchema("Empty", emptyList(), "No payload required")

        fun singleString(name: String, description: String): CapabilitySchema =
            CapabilitySchema(
                name = name,
                fields = listOf(
                    SchemaField(name = name, type = SchemaDataType.STRING, description = description)
                )
            )
    }
}
