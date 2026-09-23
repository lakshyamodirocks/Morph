package com.example.core.ui.ir

/**
 * Intermediate theme representation.
 */
data class UiTheme(
    val primaryColorHex: String = "#6366F1",
    val secondaryColorHex: String = "#8B5CF6",
    val backgroundColorHex: String = "#0F172A",
    val surfaceColorHex: String = "#1E293B",
    val onSurfaceColorHex: String = "#F8FAFC",
    val cornerRadiusDp: Int = 12,
    val isDark: Boolean = true
)

/**
 * Styling dictionary mapping component IDs or classNames to style attributes.
 */
data class UiStyles(
    val stylesMap: Map<String, Map<String, String>> = emptyMap()
)

/**
 * Navigation specification for UI documents.
 */
data class UiNavigation(
    val initialRoute: String = "/home",
    val routes: List<String> = listOf("/home"),
    val enableBottomNav: Boolean = false
)

/**
 * Declarative user interaction hook.
 */
data class UiInteraction(
    val id: String,
    val triggerComponentId: String,
    val eventType: String = "onClick",
    val actionType: String = "invokeCapability",
    val targetCapabilityId: String? = null,
    val parameters: Map<String, String> = emptyMap()
)

/**
 * Declarative animation specification.
 */
data class UiAnimation(
    val id: String,
    val targetComponentId: String,
    val animationType: String = "fadeIn",
    val durationMs: Int = 300
)
