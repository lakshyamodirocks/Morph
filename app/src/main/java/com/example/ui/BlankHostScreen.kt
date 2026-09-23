package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.capability.Capability
import com.example.core.conversation.ChatMessage
import com.example.core.conversation.MessageRole
import com.example.core.event.HostEvent
import com.example.core.security.RiskLevel
import com.example.core.state.HostUiState
import com.example.core.state.InspectorTab
import com.example.core.state.KernelStatus
import com.example.core.ui.ir.DynamicUiRenderer
import com.example.core.workspace.WorkspaceNode
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate800
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BlankHostScreen(
    viewModel: HostViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    var promptInput by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            HostTopBar(uiState = uiState)
        },
        bottomBar = {
            HostBottomBar(
                selectedTab = uiState.selectedInspectorTab,
                onSelectTab = { viewModel.selectInspectorTab(it) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Main canvas area: conversation / host activity or minimal blank state
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (uiState.conversationMessages.isEmpty()) {
                    MinimalBlankCanvas(
                        uiState = uiState,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    ConversationActivityList(
                        messages = uiState.conversationMessages,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Architecture Inspector Panel (when expanded)
            AnimatedVisibility(visible = uiState.selectedInspectorTab != InspectorTab.NONE) {
                InspectorPanel(
                    uiState = uiState,
                    onClose = { viewModel.selectInspectorTab(InspectorTab.NONE) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                )
            }

            // Input Bar
            HostInputBar(
                input = promptInput,
                onInputChange = { promptInput = it },
                onSend = {
                    val prompt = promptInput
                    promptInput = ""
                    viewModel.submitPrompt(prompt)
                },
                isBusy = uiState.kernelStatus == KernelStatus.ORCHESTRATING,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }

    // Security confirmation dialog
    if (uiState.kernelStatus == KernelStatus.AUTHORIZATION_PENDING && uiState.pendingConfirmationMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAuthorization() },
            icon = {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = "Security Alert",
                    tint = Amber400
                )
            },
            title = {
                Text(
                    text = "Authorization Required",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = uiState.pendingConfirmationMessage ?: "",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Constitution Invariant: High and Critical risk operations cannot be executed without explicit authorization token.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.authorizePendingToken() },
                    colors = ButtonDefaults.buttonColors(containerColor = Amber400, contentColor = Slate950)
                ) {
                    Text("Authorize Step")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.dismissAuthorization() }) {
                    Text("Decline")
                }
            }
        )
    }
}

@Composable
private fun HostTopBar(uiState: HostUiState) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Status indicator pulse dot
                val statusColor = when (uiState.kernelStatus) {
                    KernelStatus.READY -> Emerald400
                    KernelStatus.ORCHESTRATING -> Indigo400
                    KernelStatus.AUTHORIZATION_PENDING -> Amber400
                    KernelStatus.ERROR -> Rose400
                    KernelStatus.INITIALIZING -> Cyan400
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "BLANK AI HOST",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "KERNEL: ${uiState.kernelStatus.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Workspace pill
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.testTag("workspace_status_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.activeWorkspacePath,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalBlankCanvas(
    uiState: HostUiState,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Futuristic geometric emblem
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Slate900)
                .border(1.dp, Slate800, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Terminal,
                contentDescription = "Blank AI Host Core",
                tint = Indigo400,
                modifier = Modifier.size(36.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Blank AI Host",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Minimal autonomous host kernel.",
            style = MaterialTheme.typography.bodyMedium,
            color = Slate400
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Architectural foundation badges
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ArchitectureBadge(label = "${uiState.registeredCapabilities.size} Capabilities", color = Indigo400)
            ArchitectureBadge(label = "Pluggable Providers", color = Cyan400)
            ArchitectureBadge(label = "Dynamic UI IR", color = Emerald400)
            ArchitectureBadge(label = "Audit Engine", color = Amber400)
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = uiState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = Slate400
        )
    }
}

@Composable
private fun ArchitectureBadge(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color.copy(alpha = 0.12f),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ConversationActivityList(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("conversation_list"),
        reverseLayout = true
    ) {
        items(messages.reversed(), key = { it.id }) { msg ->
            MessageItem(message = msg)
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MessageItem(message: ChatMessage) {
    when (message.role) {
        MessageRole.USER -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "USER",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Indigo400,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.testTag("message_card_${message.id}")
                ) {
                    Text(
                        text = message.textSummary(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        MessageRole.ASSISTANT -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "ASSISTANT (MODEL OUTPUT)",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Emerald400,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.testTag("message_card_${message.id}")
                ) {
                    Text(
                        text = message.textSummary(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        MessageRole.SYSTEM -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "SYSTEM NOTICE",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = Amber400,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Slate900,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Slate800),
                    modifier = Modifier.testTag("message_card_${message.id}")
                ) {
                    Text(
                        text = message.textSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Slate400,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
        MessageRole.TOOL -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "TOOL RESULT",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Cyan400,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Slate950,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Slate800),
                    modifier = Modifier.testTag("message_card_${message.id}")
                ) {
                    Text(
                        text = message.textSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Cyan400,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HostInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    isBusy: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            placeholder = {
                Text(
                    text = "Instruct orchestrator (e.g. 'files.read', 'flashlight')...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Slate400
                )
            },
            enabled = !isBusy,
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Indigo400,
                unfocusedBorderColor = Slate800,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("host_input_field")
        )

        Spacer(modifier = Modifier.width(8.dp))

        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(48.dp)
                    .padding(8.dp),
                strokeWidth = 3.dp,
                color = Indigo400
            )
        } else {
            IconButton(
                onClick = onSend,
                enabled = input.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (input.isNotBlank()) Indigo400 else Slate800)
                    .testTag("submit_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send Instruction",
                    tint = if (input.isNotBlank()) Slate950 else Slate400
                )
            }
        }
    }
}

@Composable
private fun HostBottomBar(
    selectedTab: InspectorTab,
    onSelectTab: (InspectorTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "INSPECT:",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = Slate400,
                modifier = Modifier.padding(end = 4.dp)
            )

            InspectorPill(
                label = "Fleet & Diagnostics",
                isSelected = selectedTab == InspectorTab.FLEET_DIAGNOSTICS,
                onClick = { onSelectTab(InspectorTab.FLEET_DIAGNOSTICS) },
                testTag = "tab_fleet_diagnostics"
            )

            InspectorPill(
                label = "Capabilities",
                isSelected = selectedTab == InspectorTab.CAPABILITIES,
                onClick = { onSelectTab(InspectorTab.CAPABILITIES) },
                testTag = "tab_capabilities"
            )

            InspectorPill(
                label = "Workspace",
                isSelected = selectedTab == InspectorTab.WORKSPACE,
                onClick = { onSelectTab(InspectorTab.WORKSPACE) },
                testTag = "tab_workspace"
            )

            InspectorPill(
                label = "Event Bus",
                isSelected = selectedTab == InspectorTab.EVENT_BUS,
                onClick = { onSelectTab(InspectorTab.EVENT_BUS) },
                testTag = "tab_events"
            )

            InspectorPill(
                label = "Dynamic UI IR",
                isSelected = selectedTab == InspectorTab.DYNAMIC_UI,
                onClick = { onSelectTab(InspectorTab.DYNAMIC_UI) },
                testTag = "tab_dynamic_ui"
            )

            InspectorPill(
                label = "Audit & Ops",
                isSelected = selectedTab == InspectorTab.AUDIT_LOG,
                onClick = { onSelectTab(InspectorTab.AUDIT_LOG) },
                testTag = "tab_audit"
            )
        }
    }
}

@Composable
private fun InspectorPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) Indigo400 else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (isSelected) Slate950 else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun InspectorPanel(
    uiState: HostUiState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Slate900),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ARCHITECTURE INSPECTOR: ${uiState.selectedInspectorTab.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = Indigo400
                )
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Inspector",
                        tint = Slate400
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = Slate800
            )

            when (uiState.selectedInspectorTab) {
                InspectorTab.FLEET_DIAGNOSTICS -> {
                    FleetDiagnosticsInspector(uiState = uiState)
                }
                InspectorTab.CAPABILITIES -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(uiState.registeredCapabilities, key = { it.id.value }) { cap ->
                            CapabilityInspectorItem(capability = cap)
                            HorizontalDivider(color = Slate800, modifier = Modifier.padding(vertical = 6.dp))
                        }
                    }
                }
                InspectorTab.WORKSPACE -> {
                    val root = uiState.workspaceRootNode
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (root != null) {
                            items(root.children, key = { it.path }) { child ->
                                WorkspaceNodeItem(node = child)
                                HorizontalDivider(color = Slate800, modifier = Modifier.padding(vertical = 4.dp))
                            }
                        } else {
                            item {
                                Text("Workspace initializing...", color = Slate400)
                            }
                        }
                    }
                }
                InspectorTab.EVENT_BUS -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(uiState.liveEvents, key = { it.eventId }) { event ->
                            EventBusItem(event = event)
                            HorizontalDivider(color = Slate800, modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
                InspectorTab.DYNAMIC_UI -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = "Preview of Host UI Intermediate Representation rendered via DynamicUiRenderer:",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate400,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            DynamicUiRenderer(
                                document = uiState.uiDocument,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Slate950, RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            )
                        }
                    }
                }
                InspectorTab.AUDIT_LOG -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = "Security & Operation Engine Audit Trail:",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate400,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                        items(uiState.securityAuditEntries, key = { it.id }) { audit ->
                            Text(
                                text = "[${audit.decision}] ${audit.target} (Risk: ${audit.riskLevel}) — ${audit.rationale}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (audit.decision == "GRANTED") Emerald400 else Amber400
                            )
                            HorizontalDivider(color = Slate800, modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
                InspectorTab.NONE -> Unit
            }
        }
    }
}

@Composable
private fun CapabilityInspectorItem(capability: Capability) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = capability.id.value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )

            val riskColor = when (capability.riskLevel) {
                RiskLevel.SAFE -> Emerald400
                RiskLevel.LOW -> Cyan400
                RiskLevel.MEDIUM -> Amber400
                RiskLevel.HIGH -> Rose400
                RiskLevel.CRITICAL -> Rose400
            }
            Text(
                text = capability.riskLevel.name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = riskColor,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = capability.description,
            style = MaterialTheme.typography.bodySmall,
            color = Slate400
        )
        Text(
            text = "Provider: ${capability.boundProviderId?.value ?: "Unbound"} | Mode: ${capability.executionMode}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = Indigo400
        )
    }
}

@Composable
private fun WorkspaceNodeItem(node: WorkspaceNode) {
    Column {
        Text(
            text = node.path,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = Cyan400
        )
        if (node is WorkspaceNode.Directory) {
            Text(
                text = "${node.children.size} child node(s)",
                style = MaterialTheme.typography.labelSmall,
                color = Slate400
            )
        } else if (node is WorkspaceNode.File) {
            Text(
                text = "${node.sizeBytes} bytes | ${node.mimeType}",
                style = MaterialTheme.typography.labelSmall,
                color = Slate400
            )
        }
    }
}

@Composable
private fun EventBusItem(event: HostEvent) {
    val timeStr = remember(event.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.timestamp))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = event::class.simpleName ?: "Event",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = Emerald400
        )
        Text(
            text = timeStr,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = Slate400
        )
    }
}

@Composable
private fun FleetDiagnosticsInspector(
    uiState: HostUiState,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "MORPH MODEL FLEET & WORKFLOW TELEMETRY",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Cyan400,
                fontFamily = FontFamily.Monospace
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Slate950)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DiagnosticRow(label = "ACTIVE MODEL", value = uiState.activeModel ?: "None", highlight = true)
                    DiagnosticRow(label = "LOCATION", value = uiState.modelLocation ?: "UNKNOWN")
                    DiagnosticRow(label = "SELECTED PROVIDER", value = uiState.selectedProvider ?: "None")
                    DiagnosticRow(label = "OFFLINE STATUS", value = if (uiState.offlineStatus) "OFFLINE ONLY" else "ONLINE AVAILABLE")
                    DiagnosticRow(label = "FALLBACK STATUS", value = uiState.fallbackStatus)
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Slate950)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DiagnosticRow(label = "CURRENT WORKFLOW", value = uiState.currentWorkflow ?: "Idle")
                    DiagnosticRow(label = "CURRENT STEP", value = uiState.currentWorkflowStep ?: "Awaiting Intent")
                    DiagnosticRow(label = "CONTEXT ITEMS", value = "${uiState.contextItemCount} item(s)")
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Slate950)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "CAPABILITIES",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = Slate400
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.modelCapabilities.isNotEmpty()) uiState.modelCapabilities.joinToString(", ") else "TEXT_GENERATION",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Indigo400
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = Slate400
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = if (highlight) Cyan400 else MaterialTheme.colorScheme.onSurface
        )
    }
}

