package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
    DIALPAD("Dialpad"),
    CONTACTS("Contacts"),
    RECENT("Recent")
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
    var subTab by rememberSaveable { mutableStateOf(CallsSubTab.DIALPAD) }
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Audio Bridge Pill & Live Conference State Banner
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onOpenBridgeSettings,
                shape = RoundedCornerShape(50),
                color = if (bridgeEnabled) GhostColors.Secondary.copy(alpha = 0.16f) else GhostColors.SurfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (bridgeEnabled) GhostColors.Secondary.copy(alpha = 0.5f) else GhostColors.Border.copy(alpha = 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.PhoneInTalk,
                        contentDescription = null,
                        tint = if (bridgeEnabled) GhostColors.Secondary else GhostColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (bridgeEnabled) "Samsung Audio Bridge ON" else "Direct Redmi Call",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bridgeEnabled) GhostColors.Secondary else GhostColors.TextSecondary
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenBridgeSettings, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Tune, contentDescription = "Bridge Settings", tint = GhostColors.Primary, modifier = Modifier.size(18.dp))
            }
        }

        if (bridgeState.state != BridgeCallState.IDLE) {
            val isError = bridgeState.state == BridgeCallState.FAILED
            val isLive = bridgeState.state == BridgeCallState.BRIDGED
            val bannerColor = when {
                isError -> GhostColors.Danger
                isLive -> GhostColors.Secondary
                else -> GhostColors.Primary
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = bannerColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = bannerColor
                        )
                        if (bridgeState.message.isNotBlank()) {
                            Text(bridgeState.message, style = MaterialTheme.typography.labelSmall, color = GhostColors.TextSecondary)
                        }
                    }
                    Button(
                        onClick = onHangupBridge,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GhostColors.Danger, contentColor = GhostColors.TextPrimary)
                    ) {
                        Text("Hangup", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CallsSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when (tab) {
                                    CallsSubTab.DIALPAD -> Icons.Rounded.Dialpad
                                    CallsSubTab.CONTACTS -> Icons.Rounded.Person
                                    CallsSubTab.RECENT -> Icons.Rounded.History
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(tab.label)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (subTab) {
            CallsSubTab.DIALPAD -> DialpadView(
                number = dialNumber,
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
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = number.ifEmpty { "Enter number" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (number.isEmpty()) GhostColors.TextSecondary else GhostColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
                if (number.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackspace()
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Backspace,
                            contentDescription = "Backspace",
                            tint = GhostColors.TextSecondary
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { (digit, sub) ->
                        Surface(
                            shape = CircleShape,
                            color = GhostColors.Surface,
                            border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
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
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GhostColors.TextPrimary
                                )
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GhostColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty()
                    val cleaned = clip.filter { it.isDigit() || it in "+*#" }
                    if (cleaned.isNotEmpty()) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAppend(cleaned)
                    }
                },
                shape = CircleShape,
                color = GhostColors.SurfaceVariant,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.ContentPaste,
                        contentDescription = "Paste number",
                        tint = GhostColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDial()
                },
                enabled = enabled && number.isNotBlank(),
                modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = GhostColors.Secondary,
                    contentColor = GhostColors.OnSecondary
                )
            ) {
                Icon(Icons.Rounded.Call, contentDescription = "Call on Redmi", modifier = Modifier.size(30.dp))
            }
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClear()
                },
                shape = CircleShape,
                color = GhostColors.SurfaceVariant,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("C", style = MaterialTheme.typography.labelLarge, color = GhostColors.TextSecondary)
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
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, enabled = isConnected) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.Primary)
            }
        }

        if (contacts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (!isConnected) {
                        "Connect to Redmi Host to browse contacts"
                    } else {
                        "No contacts returned (check Contacts permission on Host)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(contacts, key = { "${it.name}:${it.number}" }) { contact ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isConnected) { onCall(contact.number) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(GhostColors.Primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = contact.name.firstOrNull()?.uppercase() ?: "#",
                                    fontWeight = FontWeight.Bold,
                                    color = GhostColors.Primary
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
                            IconButton(onClick = { onCall(contact.number) }, enabled = isConnected) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call", tint = GhostColors.Secondary)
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Recent Calls on Redmi",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = GhostColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, enabled = isConnected) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = GhostColors.Primary)
            }
        }

        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (!isConnected) {
                        "Connect to Redmi Host to view call log"
                    } else {
                        "No recent calls found (check Call Log permission on Host)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { "${it.number}:${it.timestampMs}" }) { item ->
                    val (icon, tint) = when (item.type) {
                        CallLogType.OUTGOING -> Icons.Rounded.CallMade to GhostColors.Primary
                        CallLogType.MISSED,
                        CallLogType.REJECTED -> Icons.Rounded.CallMissed to GhostColors.Danger
                        CallLogType.INCOMING -> Icons.Rounded.CallReceived to GhostColors.Secondary
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = isConnected) { onCall(item.number) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name.ifBlank { item.number },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GhostColors.TextPrimary
                                )
                                val ts = if (item.timestampMs > 0L) timeFmt.format(Date(item.timestampMs)) else ""
                                val dur = if (item.durationSec > 0L) " • ${item.durationSec}s" else ""
                                Text(
                                    text = "${item.number} • $ts$dur",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary
                                )
                            }
                            IconButton(onClick = { onCall(item.number) }, enabled = isConnected) {
                                Icon(Icons.Rounded.Call, contentDescription = "Call", tint = GhostColors.Secondary)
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

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = GhostColors.SurfaceElevated),
        border = BorderStroke(1.5.dp, statusColor.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.18f)),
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
                        color = GhostColors.TextPrimary,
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
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = statusColor)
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Secondary,
                                contentColor = GhostColors.OnSecondary
                            ),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Text("Answer Here", style = MaterialTheme.typography.labelSmall)
                        }
                        Button(
                            onClick = { onAction(CallActionType.ACCEPT) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Surface,
                                contentColor = GhostColors.Primary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Redmi Spkr", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        Button(
                            onClick = { onAction(CallActionType.ACCEPT) },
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (callState.isMuted) GhostColors.Warning else GhostColors.Surface,
                            contentColor = if (callState.isMuted) GhostColors.Background else GhostColors.TextPrimary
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GhostColors.Danger,
                        contentColor = GhostColors.TextPrimary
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
