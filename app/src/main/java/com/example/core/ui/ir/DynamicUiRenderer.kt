package com.example.core.ui.ir

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Jetpack Compose Renderer for the UI Intermediate Representation (IR).
 * Enables dynamic UI mutation at runtime without APK recompilation.
 */
@Composable
fun DynamicUiRenderer(
    document: UiDocument,
    modifier: Modifier = Modifier,
    onAction: (String) -> Unit = {}
) {
    val activeScreen = document.activeScreen()

    if (activeScreen == null) {
        Box(modifier = modifier.padding(16.dp)) {
            Text("No active screen in UI Document", color = MaterialTheme.colorScheme.error)
        }
        return
    }

    Column(modifier = modifier) {
        for (comp in activeScreen.components) {
            RenderUiComponent(component = comp, onAction = onAction)
        }
    }
}

@Composable
fun RenderUiComponent(
    component: UiComponent,
    modifier: Modifier = Modifier,
    onAction: (String) -> Unit
) {
    when (component) {
        is UiComponent.Container -> {
            if (component.direction == LayoutDirection.VERTICAL) {
                Column(
                    modifier = modifier
                        .fillMaxWidth()
                        .padding(component.paddingDp.dp)
                        .testTag("container_${component.id}"),
                    verticalArrangement = Arrangement.spacedBy(component.spacingDp.dp)
                ) {
                    for (child in component.children) {
                        RenderUiComponent(component = child, onAction = onAction)
                    }
                }
            } else {
                Row(
                    modifier = modifier
                        .fillMaxWidth()
                        .padding(component.paddingDp.dp)
                        .testTag("container_${component.id}"),
                    horizontalArrangement = Arrangement.spacedBy(component.spacingDp.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (child in component.children) {
                        RenderUiComponent(component = child, onAction = onAction)
                    }
                }
            }
        }

        is UiComponent.Text -> {
            val (fontSize, fontWeight, fontFamily) = when (component.variant) {
                TextVariant.TITLE_LARGE -> Triple(22.sp, FontWeight.Bold, FontFamily.Default)
                TextVariant.TITLE_MEDIUM -> Triple(18.sp, FontWeight.SemiBold, FontFamily.Default)
                TextVariant.BODY_LARGE -> Triple(16.sp, FontWeight.Normal, FontFamily.Default)
                TextVariant.BODY_MEDIUM -> Triple(14.sp, FontWeight.Normal, FontFamily.Default)
                TextVariant.BODY_SMALL -> Triple(12.sp, FontWeight.Normal, FontFamily.Default)
                TextVariant.CODE -> Triple(13.sp, FontWeight.Medium, FontFamily.Monospace)
            }

            val parsedColor = component.colorHex?.let { parseHexColor(it) }
                ?: MaterialTheme.colorScheme.onSurface

            Text(
                text = component.text,
                fontSize = fontSize,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                color = parsedColor,
                modifier = modifier.testTag("text_${component.id}")
            )
        }

        is UiComponent.Card -> {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = component.elevationDp.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("card_${component.id}")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (component.title != null) {
                        Text(
                            text = component.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    component.content?.let {
                        RenderUiComponent(component = it, onAction = onAction)
                    }
                }
            }
        }

        is UiComponent.Button -> {
            when (component.variant) {
                ButtonVariant.FILLED -> {
                    Button(
                        onClick = { onAction(component.actionId) },
                        enabled = component.enabled,
                        modifier = modifier.testTag("btn_${component.id}")
                    ) {
                        Text(component.label)
                    }
                }
                ButtonVariant.OUTLINED -> {
                    OutlinedButton(
                        onClick = { onAction(component.actionId) },
                        enabled = component.enabled,
                        modifier = modifier.testTag("btn_${component.id}")
                    ) {
                        Text(component.label)
                    }
                }
                ButtonVariant.TEXT -> {
                    TextButton(
                        onClick = { onAction(component.actionId) },
                        enabled = component.enabled,
                        modifier = modifier.testTag("btn_${component.id}")
                    ) {
                        Text(component.label)
                    }
                }
            }
        }

        is UiComponent.Input -> {
            OutlinedTextField(
                value = component.currentValue,
                onValueChange = {},
                label = { Text(component.label) },
                placeholder = { Text(component.placeholder) },
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("input_${component.id}")
            )
        }

        is UiComponent.Badge -> {
            val badgeColor = parseHexColor(component.colorHex)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = badgeColor.copy(alpha = 0.15f),
                modifier = modifier.testTag("badge_${component.id}")
            ) {
                Text(
                    text = component.label,
                    color = badgeColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        is UiComponent.Spacer -> {
            Spacer(modifier = modifier.height(component.heightDp.dp))
        }

        is UiComponent.Divider -> {
            HorizontalDivider(
                modifier = modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }
    }
}

private fun parseHexColor(hex: String): Color {
    return try {
        val clean = hex.removePrefix("#")
        val colorInt = when (clean.length) {
            6 -> 0xFF000000.toInt() or clean.toLong(16).toInt()
            8 -> clean.toLong(16).toInt()
            else -> 0xFF6366F1.toInt()
        }
        Color(colorInt)
    } catch (_: Exception) {
        Color(0xFF6366F1)
    }
}
