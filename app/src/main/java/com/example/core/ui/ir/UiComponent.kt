package com.example.core.ui.ir

enum class LayoutDirection {
    VERTICAL,
    HORIZONTAL
}

enum class TextVariant {
    TITLE_LARGE,
    TITLE_MEDIUM,
    BODY_LARGE,
    BODY_MEDIUM,
    BODY_SMALL,
    CODE
}

enum class ButtonVariant {
    FILLED,
    OUTLINED,
    TEXT
}

/**
 * Polymorphic UI Component Intermediate Representation.
 */
sealed interface UiComponent {
    val id: String

    data class Container(
        override val id: String,
        val direction: LayoutDirection = LayoutDirection.VERTICAL,
        val paddingDp: Int = 8,
        val spacingDp: Int = 8,
        val children: List<UiComponent> = emptyList()
    ) : UiComponent

    data class Text(
        override val id: String,
        val text: String,
        val variant: TextVariant = TextVariant.BODY_MEDIUM,
        val colorHex: String? = null
    ) : UiComponent

    data class Card(
        override val id: String,
        val title: String? = null,
        val content: UiComponent? = null,
        val elevationDp: Int = 2
    ) : UiComponent

    data class Button(
        override val id: String,
        val label: String,
        val actionId: String,
        val variant: ButtonVariant = ButtonVariant.FILLED,
        val enabled: Boolean = true
    ) : UiComponent

    data class Input(
        override val id: String,
        val label: String,
        val placeholder: String = "",
        val currentValue: String = "",
        val inputType: String = "text"
    ) : UiComponent

    data class Badge(
        override val id: String,
        val label: String,
        val colorHex: String = "#3B82F6"
    ) : UiComponent

    data class Spacer(
        override val id: String,
        val heightDp: Int = 16
    ) : UiComponent

    data class Divider(
        override val id: String
    ) : UiComponent
}

/**
 * Screen within a UiDocument.
 */
data class UiScreen(
    val id: String,
    val title: String,
    val route: String,
    val components: List<UiComponent> = emptyList()
)
