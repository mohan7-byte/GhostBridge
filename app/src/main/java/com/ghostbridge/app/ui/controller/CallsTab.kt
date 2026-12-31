package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostbridge.app.data.model.BridgeCallState
import com.ghostbridge.app.data.model.BridgeStateUpdatePayload
import com.ghostbridge.app.data.model.CallActionType
import com.ghostbridge.app.data.model.CallLogEntry
import com.ghostbridge.app.data.model.CallLogType
import com.ghostbridge.app.data.model.CallStatePayload
import com.ghostbridge.app.data.model.CallStatus
import com.ghostbridge.app.data.model.ContactEntry
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CallsSubTab(val label: String) {
    RECENT("Recent Calls"),
    CONTACTS("Contacts"),
    DIALPAD("Keypad")
}

@Composable
fun CallsTab(
    isConnected: Boolean,
    bridgeEnabled: Boolean,
    bridgeState: BridgeStateUpdatePayload,
    contacts: List<ContactEntry>,
    callLog: List<CallLogEntry>,
    onOpenBridgeSettings: () -> Unit,
    onHangupBridge: () -> Unit,
    onSearchContacts: (String) -> Unit,
    onLoadCallLog: () -> Unit,
    onDial: (String) -> Unit
) {
    var subTab by rememberSaveable { mutableStateOf(CallsSubTab.RECENT) }
    var dialNumber by rememberSaveable { mutableStateOf("") }
    var contactQuery by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(subTab, isConnected) {
        if (!isConnected) return@LaunchedEffect
        when (subTab) {
            CallsSubTab.CONTACTS -> onSearchContacts(contactQuery)
            CallsSubTab.RECENT -> onLoadCallLog()
            CallsSubTab.DIALPAD -> Unit
        }
    }

    LaunchedEffect(contactQuery) {
        if (subTab == CallsSubTab.CONTACTS && isConnected) {
            delay(300L)
            onSearchContacts(contactQuery)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row (matches Image 4 & 5!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Calls",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = GhostColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = onOpenBridgeSettings,
                shape = RoundedCornerShape(50),
                color = if (bridgeEnabled) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = if (bridgeEnabled) GhostColors.Primary else GhostColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (bridgeEnabled) "Bridge ON" else "Bridge Settings",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bridgeEnabled) GhostColors.OnPrimaryContainer else GhostColors.TextPrimary
                    )
                }
            }
        }

        // Live Conference Bridge Status Banner
        if (bridgeState.state != BridgeCallState.IDLE) {
            val isError = bridgeState.state == BridgeCallState.FAILED
            val isLive = bridgeState.state == BridgeCallState.BRIDGED
            val bg = when {
                isError -> GhostColors.Danger.copy(alpha = 0.16f)
                isLive -> GhostColors.SecondaryContainer
                else -> GhostColors.PrimaryContainer
            }
            val fg = when {
                isError -> GhostColors.Danger
                isLive -> GhostColors.Secondary
                else -> GhostColors.Primary
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = bg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (bridgeState.state) {
                                BridgeCallState.DIALING_CONTROLLER -> "Calling Samsung..."
                                BridgeCallState.CONTROLLER_CONNECTED -> "Samsung Connected"
                                BridgeCallState.DIALING_TARGET -> "Dialing ${bridgeState.targetNumber}..."
                                BridgeCallState.MERGING -> "Merging Calls..."
                                BridgeCallState.BRIDGED -> "Bridged Live (Samsung Audio)"
                                BridgeCallState.FAILED -> "Bridge Failed"
                                BridgeCallState.IDLE -> ""
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = fg
                        )
                        if (bridgeState.message.isNotBlank()) {
                            Text(bridgeState.message, style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                        }
                    }
                    Button(
                        onClick = onHangupBridge,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Danger, contentColor = Color.White)
                    ) {
                        Text("Hangup", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Expressive Segmented Pill Container
        Surface(
            shape = RoundedCornerShape(50),
            color = GhostColors.SurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(4.dp)) {
                CallsSubTab.entries.forEach { tab ->
                    val selected = subTab == tab
                    Surface(
                        onClick = { subTab = tab },
                        shape = RoundedCornerShape(50),
                        color = if (selected) GhostColors.PrimaryContainer else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) GhostColors.OnPrimaryContainer else GhostColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
        }

        when (subTab) {
            CallsSubTab.DIALPAD -> DialpadView(
                number = dialNumber,
                bridgeEnabled = bridgeEnabled,
                enabled = isConnected,
                onAppend = { dialNumber += it },
                onBackspace = { if (dialNumber.isNotEmpty()) dialNumber = dialNumber.dropLast(1) },
                onClear = { dialNumber = "" },
                onDial = {
                    if (dialNumber.isNotBlank()) onDial(dialNumber)
                }
            )

            CallsSubTab.CONTACTS -> ContactsView(
                query = contactQuery,
                contacts = contacts,
                isConnected = isConnected,
                onQueryChange = { contactQuery = it },
                onRefresh = { onSearchContacts(contactQuery) },
                onCall = onDial
            )

            CallsSubTab.RECENT -> RecentCallsView(
                entries = callLog,
                isConnected = isConnected,
                onRefresh = onLoadCallLog,
                onCall = onDial
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialpadView(
    number: String,
    bridgeEnabled: Boolean,
    enabled: Boolean,
    onAppend: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onDial: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val rows = listOf(
        listOf("1" to "", "2" to "ABC", "3" to "DEF"),
        listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
        listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
        listOf("*" to "", "0" to "+", "#" to "")
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimal clean number display + backspace / paste
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty()
                    val cleaned = clip.filter { it.isDigit() || it in "+*#" }
                    if (cleaned.isNotEmpty()) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAppend(cleaned)
                    }
                }
            ) {
                Icon(
                    Icons.Rounded.ContentPaste,
                    contentDescription = "Paste number",
                    tint = GhostColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = number.ifEmpty { "Enter number" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = if (number.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                color = if (number.isEmpty()) GhostColors.TextSecondary else GhostColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBackspace()
                },
                enabled = number.isNotEmpty(),
                modifier = Modifier.clip(CircleShape)
            ) {
                Icon(
                    Icons.Rounded.Backspace,
                    contentDescription = "Backspace",
                    tint = if (number.isNotEmpty()) GhostColors.TextPrimary else Color.Transparent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Expressive Oval / Capsule Keypad Pills (matches Image 4!)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { (digit, sub) ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = GhostColors.SurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(60.dp)
                                .clip(RoundedCornerShape(50))
                                .combinedClickable(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onAppend(digit)
                                    },
                                    onLongClick = {
                                        if (digit == "0") {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onAppend("+")
                                        }
                                    }
                                )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = digit,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GhostColors.TextPrimary
                                )
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GhostColors.TextSecondary,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Large Pill Call CTA + subtle Clear button
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDial()
                },
                enabled = enabled && number.isNotBlank(),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GhostColors.Primary,
                    contentColor = GhostColors.OnPrimary
                ),
                modifier = Modifier.height(54.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (bridgeEnabled) "Bridge Call" else "Call Redmi",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            if (number.isNotEmpty()) {
                FilledTonalButton(
                    onClick = onClear,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(54.dp)
                ) {
                    Text("Clear")
                }
            }
        }
    }
}

@Composable
private fun ContactsView(
    query: String,
    contacts: List<ContactEntry>,
    isConnected: Boolean,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCall: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search Redmi contacts...") },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, enabled = isConnected) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.Primary)
            }
        }

        if (contacts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (!isConnected) "Connect to Redmi Host to browse contacts" else "No contacts returned",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(contacts, key = { "${it.name}:${it.number}" }) { contact ->
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = GhostColors.SurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(enabled = isConnected) { onCall(contact.number) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(GhostColors.Primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = contact.name.firstOrNull()?.uppercase() ?: "#",
                                    fontWeight = FontWeight.Bold,
                                    color = GhostColors.OnPrimary
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    contact.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GhostColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    contact.number,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GhostColors.TextSecondary
                                )
                            }
                            Surface(
                                onClick = { if (isConnected) onCall(contact.number) },
                                shape = CircleShape,
                                color = GhostColors.Surface,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Call, contentDescription = "Call", tint = GhostColors.Primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentCallsView(
    entries: List<CallLogEntry>,
    isConnected: Boolean,
    onRefresh: () -> Unit,
    onCall: (String) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    if (entries.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (!isConnected) "Connect to Redmi Host to view call log" else "No recent calls found",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                if (isConnected) {
                    FilledTonalButton(onClick = onRefresh, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Load Calls")
                    }
                }
            }
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(entries, key = { "${it.number}:${it.timestampMs}" }) { item ->
                val (icon, tint, typeLabel) = when (item.type) {
                    CallLogType.OUTGOING -> Triple(Icons.Rounded.CallMade, GhostColors.Primary, "Outgoing")
                    CallLogType.MISSED -> Triple(Icons.Rounded.CallMissed, GhostColors.Danger, "Missed")
                    CallLogType.REJECTED -> Triple(Icons.Rounded.CallMissed, GhostColors.Danger, "Rejected")
                    CallLogType.INCOMING -> Triple(Icons.Rounded.CallReceived, GhostColors.Secondary, "Incoming")
                }
                val displayName = item.name.ifBlank { item.number }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = GhostColors.SurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(enabled = isConnected) { onCall(item.number) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(GhostColors.Primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = GhostColors.OnPrimary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = GhostColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                                val ts = if (item.timestampMs > 0L) timeFmt.format(Date(item.timestampMs)) else ""
                                Text(
                                    text = "$typeLabel • $ts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            onClick = { if (isConnected) onCall(item.number) },
                            shape = CircleShape,
                            color = GhostColors.Surface,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call", tint = GhostColors.Primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    callState: CallStatePayload,
    bridgeModeEnabled: Boolean = false,
    onAction: (CallActionType) -> Unit,
    onBridgeAccept: () -> Unit = {},
    onBridgeDecline: () -> Unit = {},
    onDismiss: () -> Unit
) {
    if (callState.state == CallStatus.IDLE) return

    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(callState.state, callState.startedAtMs) {
        while (callState.state == CallStatus.ACTIVE && callState.startedAtMs > 0L) {
            elapsedSec = ((System.currentTimeMillis() - callState.startedAtMs) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }

    val statusColor = when (callState.state) {
        CallStatus.RINGING -> GhostColors.Warning
        CallStatus.ACTIVE -> GhostColors.Secondary
        else -> GhostColors.Primary
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = GhostColors.PrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, tint = statusColor)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = callState.contactName.ifBlank { callState.number.ifBlank { "Unknown Caller" } },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.OnPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (callState.state) {
                        CallStatus.RINGING -> "Incoming Call • ${callState.number}"
                        CallStatus.DIALING -> "Dialing • ${callState.number}"
                        CallStatus.ACTIVE -> {
                            val mm = elapsedSec / 60
                            val ss = elapsedSec % 60
                            "Active Call • %d:%02d".format(mm, ss)
                        }
                        CallStatus.IDLE -> ""
                    }
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = GhostColors.Primary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss call bar",
                        tint = GhostColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (callState.state == CallStatus.RINGING) {
                    if (bridgeModeEnabled) {
                        Button(
                            onClick = onBridgeAccept,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Secondary,
                                contentColor = GhostColors.OnSecondary
                            ),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Text("Answer Here", style = MaterialTheme.typography.labelSmall)
                        }
                        FilledTonalButton(
                            onClick = { onAction(CallActionType.ACCEPT) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Redmi Spkr", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        Button(
                            onClick = { onAction(CallActionType.ACCEPT) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Secondary,
                                contentColor = GhostColors.OnSecondary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Accept")
                        }
                    }
                } else {
                    Button(
                        onClick = { onAction(CallActionType.TOGGLE_MUTE) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (callState.isMuted) GhostColors.Warning else GhostColors.Surface,
                            contentColor = if (callState.isMuted) Color.Black else GhostColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Mute")
                    }
                    Button(
                        onClick = { onAction(CallActionType.TOGGLE_SPEAKER) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (callState.isSpeakerOn) GhostColors.Primary else GhostColors.Surface,
                            contentColor = if (callState.isSpeakerOn) GhostColors.OnPrimary else GhostColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Spkr")
                    }
                }
                Button(
                    onClick = {
                        if (callState.state == CallStatus.RINGING && bridgeModeEnabled) {
                            onBridgeDecline()
                        } else {
                            onAction(CallActionType.REJECT_OR_END)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GhostColors.Danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (callState.state == CallStatus.RINGING) "Decline" else "End", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
