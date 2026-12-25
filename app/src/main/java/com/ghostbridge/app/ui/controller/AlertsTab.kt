package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.data.model.AlertSourceType
import com.ghostbridge.app.data.model.SmsMessageEntry
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AlertsSubTab(val label: String) {
    LIVE("Live Feed"),
    INBOX("SMS Inbox")
}

private enum class AlertFilter(val label: String) {
    ALL("All"),
    OTP("OTP"),
    SMS("SMS"),
    APPS("Apps")
}

@Composable
fun AlertsTab(
    isConnected: Boolean,
    alerts: List<AlertEventPayload>,
    smsInbox: List<SmsMessageEntry>,
    onLoadSmsInbox: (String) -> Unit,
    onCopyOtp: (String) -> Unit,
    onTriggerAction: (notifKey: String, actionIndex: Int) -> Unit,
    onClearAll: () -> Unit
) {
    var subTab by rememberSaveable { mutableStateOf(AlertsSubTab.LIVE) }
    var smsQuery by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(subTab, isConnected) {
        if (subTab == AlertsSubTab.INBOX && isConnected) {
            onLoadSmsInbox(smsQuery)
        }
    }

    LaunchedEffect(smsQuery) {
        if (subTab == AlertsSubTab.INBOX && isConnected) {
            delay(300L)
            onLoadSmsInbox(smsQuery)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlertsSubTab.entries.forEach { tab ->
                FilterChip(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (tab == AlertsSubTab.LIVE) Icons.Rounded.Notifications else Icons.Rounded.Inbox,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(tab.label)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (subTab) {
            AlertsSubTab.LIVE -> LiveAlertsView(
                alerts = alerts,
                onCopyOtp = onCopyOtp,
                onTriggerAction = onTriggerAction,
                onClearAll = onClearAll
            )

            AlertsSubTab.INBOX -> SmsInboxView(
                isConnected = isConnected,
                query = smsQuery,
                messages = smsInbox,
                onQueryChange = { smsQuery = it },
                onRefresh = { onLoadSmsInbox(smsQuery) },
                onCopyOtp = onCopyOtp
            )
        }
    }
}

@Composable
private fun LiveAlertsView(
    alerts: List<AlertEventPayload>,
    onCopyOtp: (String) -> Unit,
    onTriggerAction: (notifKey: String, actionIndex: Int) -> Unit,
    onClearAll: () -> Unit
) {
    var filter by rememberSaveable { mutableStateOf(AlertFilter.ALL) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filtered = remember(alerts, filter) {
        when (filter) {
            AlertFilter.ALL -> alerts
            AlertFilter.OTP -> alerts.filter { !it.otpCode.isNullOrBlank() }
            AlertFilter.SMS -> alerts.filter { it.sourceType == AlertSourceType.SMS }
            AlertFilter.APPS -> alerts.filter { it.sourceType == AlertSourceType.NOTIFICATION }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AlertFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) }
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClearAll, enabled = alerts.isNotEmpty()) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Clear Alerts",
                    tint = GhostColors.TextSecondary
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Incoming SMS, OTP codes, and 1:1 mirrored notifications from your Redmi appear here live (and in Samsung's notification shade).",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { event ->
                    val hasOtp = !event.otpCode.isNullOrBlank()
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                        border = BorderStroke(
                            1.dp,
                            if (hasOtp) GhostColors.Primary.copy(alpha = 0.6f) else GhostColors.Border.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        hasOtp -> Icons.Rounded.VpnKey
                                        event.sourceType == AlertSourceType.SMS -> Icons.Rounded.Sms
                                        else -> Icons.Rounded.Notifications
                                    },
                                    contentDescription = null,
                                    tint = if (hasOtp) GhostColors.Primary else GhostColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = event.appName.ifBlank { event.sourceType.name },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasOtp) GhostColors.Primary else GhostColors.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = timeFmt.format(Date(event.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary
                                )
                            }

                            if (event.title.isNotBlank()) {
                                Text(
                                    text = event.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GhostColors.TextPrimary
                                )
                            }
                            if (event.body.isNotBlank()) {
                                Text(
                                    text = event.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GhostColors.TextSecondary
                                )
                            }

                            if (hasOtp) {
                                val code = event.otpCode.orEmpty()
                                OtpCopyBar(code = code, onCopy = { onCopyOtp(code) })
                            }

                            if (event.notifKey.isNotBlank() && event.actions.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    event.actions.filterNot { it.hasRemoteInput }.take(2).forEach { act ->
                                        OutlinedButton(onClick = { onTriggerAction(event.notifKey, act.index) }) {
                                            Text(act.title, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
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
private fun SmsInboxView(
    isConnected: Boolean,
    query: String,
    messages: List<SmsMessageEntry>,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCopyOtp: (String) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search Redmi SMS inbox...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, enabled = isConnected) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh SMS", tint = GhostColors.Primary)
            }
        }

        if (messages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (!isConnected) {
                        "Connect to Redmi Host to read SMS inbox"
                    } else {
                        "No messages loaded yet. Check READ_SMS permission on Host."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages, key = { it.id }) { sms ->
                    val hasOtp = !sms.otpCode.isNullOrBlank()
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                        border = BorderStroke(
                            1.dp,
                            if (hasOtp) GhostColors.Primary.copy(alpha = 0.55f) else GhostColors.Border.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sms.contactName.ifBlank { sms.address },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GhostColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = (if (sms.isSent) "Sent • " else "") + timeFmt.format(Date(sms.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary
                                )
                            }
                            Text(
                                text = sms.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary
                            )
                            if (hasOtp) {
                                val code = sms.otpCode.orEmpty()
                                OtpCopyBar(code = code, onCopy = { onCopyOtp(code) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OtpCopyBar(code: String, onCopy: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = GhostColors.Primary.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = GhostColors.Primary,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onCopy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GhostColors.Primary,
                    contentColor = GhostColors.OnPrimary
                )
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy OTP")
            }
        }
    }
}
