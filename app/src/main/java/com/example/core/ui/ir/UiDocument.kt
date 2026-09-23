package com.example.core.ui.ir

import java.util.UUID

/**
 * UI Intermediate Representation Document.
 * Represents dynamic host UI state that can be mutated at runtime by AI operations
 * without requiring an APK rebuild.
 */
data class UiDocument(
    val id: String = UUID.randomUUID().toString(),
    val version: Int = 1,
    val title: String = "Blank Host UI",
    val activeScreenId: String = "home",
    val screens: List<UiScreen> = emptyList(),
    val styles: UiStyles = UiStyles(),
    val theme: UiTheme = UiTheme(),
    val navigation: UiNavigation = UiNavigation(),
    val interactions: List<UiInteraction> = emptyList(),
    val animations: List<UiAnimation> = emptyList()
) {
    fun activeScreen(): UiScreen? = screens.find { it.id == activeScreenId } ?: screens.firstOrNull()

    companion object {
        /**
         * Default minimal document for the Blank AI Host.
         */
        fun defaultBlankHost(): UiDocument = UiDocument(
            id = "doc-default-blank-host",
            title = "Blank AI Host Core",
            screens = listOf(
                UiScreen(
                    id = "home",
                    title = "Kernel Shell",
                    route = "/shell",
                    components = listOf(
                        UiComponent.Container(
                            id = "root-container",
                            direction = LayoutDirection.VERTICAL,
                            paddingDp = 16,
                            children = listOf(
                                UiComponent.Badge(
                                    id = "badge-status",
                                    label = "HOST KERNEL: READY",
                                    colorHex = "#10B981"
                                ),
                                UiComponent.Text(
                                    id = "txt-title",
                                    text = "Blank AI Host",
                                    variant = TextVariant.TITLE_LARGE
                                ),
                                UiComponent.Text(
                                    id = "txt-desc",
                                    text = "Minimal autonomous host kernel. Capability registry, event bus, and workspace are active.",
                                    variant = TextVariant.BODY_MEDIUM
                                )
                            )
                        )
                    )
                )
            )
        )
    }
}
