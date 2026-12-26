package com.ghostbridge.app.ui.controller

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

private val URL_REGEX = Regex("""((?:https?://|www\.)[^\s<>"{}|\\^`\[\]]+|[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:/[^\s<>"{}|\\^`\[\]]*)?)""")

@Composable
fun AlertsTab(
    isConnected: Boolean,
    alerts: List<AlertEventPayload>,
    smsInbox: List<SmsMessageEntry>,
    onLoadSmsInbox: (String) -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onDialSender: (String) -> Unit,
    onTriggerAction: (notifKey: String, actionIndex: Int, replyText: String?) -> Unit,
    onDismissNotification: (notifKey: String) -> Unit,
    onClearAll: () -> Unit
) {
    var subTab by rememberSaveable { mutableStateOf(AlertsSubTab.LIVE) }
    var smsQuery by rememberSaveable { mutableStateOf("") }
    var selectedSms by remember { mutableStateOf<SmsMessageEntry?>(null) }
    var selectedAlert by remember { mutableStateOf<AlertEventPayload?>(null) }

    val iconCache = remember { mutableStateMapOf<String, Bitmap>() }
    LaunchedEffect(alerts) {
        alerts.forEach { ev ->
            val b64 = ev.iconBase64
            if (!b64.isNullOrBlank() && ev.packageName.isNotBlank() && !iconCache.containsKey(ev.packageName)) {
                runCatching {
                    val bytes = Base64.decode(b64, Base64.NO_WRAP)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                        iconCache[ev.packageName] = it
                    }
                }
            }
        }
    }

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
                            val countSuffix = if (tab == AlertsSubTab.LIVE && alerts.isNotEmpty()) " (${alerts.size})" else ""
                            Text("${tab.label}$countSuffix")
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (subTab) {
            AlertsSubTab.LIVE -> LiveAlertsView(
                isConnected = isConnected,
                alerts = alerts,
                iconCache = iconCache,
                onCopyOtp = onCopyOtp,
                onOpenAlert = { selectedAlert = it },
                onOpenSmsInbox = { subTab = AlertsSubTab.INBOX },
                onTriggerAction = { key, idx -> onTriggerAction(key, idx, null) },
                onDismissNotification = onDismissNotification,
                onClearAll = onClearAll
            )

            AlertsSubTab.INBOX -> SmsInboxView(
                isConnected = isConnected,
                query = smsQuery,
                messages = smsInbox,
                onQueryChange = { smsQuery = it },
                onRefresh = { onLoadSmsInbox(smsQuery) },
                onOpenMessage = { selectedSms = it },
                onCopyOtp = onCopyOtp
            )
        }
    }

    selectedSms?.let { activeSms ->
        val threadMessages = remember(activeSms.address, smsInbox) {
            smsInbox
                .filter { it.address.equals(activeSms.address, ignoreCase = true) }
                .sortedBy { it.timestampMs }
        }
        SmsReaderDialog(
            selected = activeSms,
            thread = threadMessages.ifEmpty { listOf(activeSms) },
            isConnected = isConnected,
            onCopyOtp = onCopyOtp,
            onCopyText = onCopyText,
            onDial = {
                selectedSms = null
                onDialSender(it)
            },
            onDismiss = { selectedSms = null }
        )
    }

    selectedAlert?.let { alert ->
        AlertDetailDialog(
            alert = alert,
            iconBitmap = iconCache[alert.packageName],
            onCopyOtp = onCopyOtp,
            onCopyText = onCopyText,
            onTriggerAction = { idx, reply ->
                onTriggerAction(alert.notifKey, idx, reply)
                if (reply != null) selectedAlert = null
            },
            onDismissRemote = {
                if (alert.notifKey.isNotBlank()) onDismissNotification(alert.notifKey)
                selectedAlert = null
            },
            onDismiss = { selectedAlert = null }
        )
    }
}

@Composable
private fun LiveAlertsView(
    isConnected: Boolean,
    alerts: List<AlertEventPayload>,
    iconCache: Map<String, Bitmap>,
    onCopyOtp: (String) -> Unit,
    onOpenAlert: (AlertEventPayload) -> Unit,
    onOpenSmsInbox: () -> Unit,
    onTriggerAction: (notifKey: String, actionIndex: Int) -> Unit,
    onDismissNotification: (notifKey: String) -> Unit,
    onClearAll: () -> Unit
) {
    var filter by rememberSaveable { mutableStateOf(AlertFilter.ALL) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    val otpCount = remember(alerts) { alerts.count { !it.otpCode.isNullOrBlank() } }
    val smsCount = remember(alerts) { alerts.count { it.sourceType == AlertSourceType.SMS } }
    val appsCount = remember(alerts) { alerts.count { it.sourceType == AlertSourceType.NOTIFICATION } }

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
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            AlertFilter.entries.forEach { f ->
                val count = when (f) {
                    AlertFilter.ALL -> alerts.size
                    AlertFilter.OTP -> otpCount
                    AlertFilter.SMS -> smsCount
                    AlertFilter.APPS -> appsCount
                }
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = {
                        Text(
                            text = if (count > 0) "${f.label} $count" else f.label,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClearAll, enabled = alerts.isNotEmpty(), modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Clear Alerts",
                    tint = if (alerts.isNotEmpty()) GhostColors.Danger else GhostColors.TextSecondary.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                    border = BorderStroke(1.dp, GhostColors.Border.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isConnected) GhostColors.Primary.copy(alpha = 0.14f)
                                    else GhostColors.SurfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (isConnected) GhostColors.Primary else GhostColors.TextSecondary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = if (alerts.isEmpty()) "All Caught Up" else "No ${filter.label} alerts yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary
                        )
                        Text(
                            text = if (isConnected) {
                                "Listening live over Bluetooth for Redmi SMS, OTP codes, and 1:1 app notifications."
                            } else {
                                "Connect to your Redmi Host to receive live notifications & OTP alerts."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = GhostColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        OutlinedButton(onClick = onOpenSmsInbox, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Rounded.Inbox, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open SMS Inbox")
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(filtered, key = { it.id }) { event ->
                    val hasOtp = !event.otpCode.isNullOrBlank()
                    val appBmp = iconCache[event.packageName]?.takeIf { !it.isRecycled }
                    val accent = when {
                        hasOtp -> GhostColors.Primary
                        event.sourceType == AlertSourceType.SMS -> GhostColors.Secondary
                        else -> GhostColors.TextSecondary
                    }

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                        border = BorderStroke(
                            1.dp,
                            if (hasOtp) GhostColors.Primary.copy(alpha = 0.55f) else GhostColors.Border.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenAlert(event) }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (appBmp != null) {
                                    Image(
                                        bitmap = appBmp.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = when {
                                                hasOtp -> Icons.Rounded.VpnKey
                                                event.sourceType == AlertSourceType.SMS -> Icons.Rounded.Sms
                                                else -> Icons.Rounded.Notifications
                                            },
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = listOf(event.appName.ifBlank { event.sourceType.name }, event.subText)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = timeFmt.format(Date(event.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary
                                )
                                if (event.notifKey.isNotBlank()) {
                                    IconButton(
                                        onClick = { onDismissNotification(event.notifKey) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Dismiss on Redmi",
                                            tint = GhostColors.TextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            if (event.title.isNotBlank()) {
                                Text(
                                    text = event.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GhostColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (event.body.isNotBlank()) {
                                Text(
                                    text = event.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GhostColors.TextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (hasOtp) {
                                val code = event.otpCode.orEmpty()
                                OtpCopyBar(code = code, onCopy = { onCopyOtp(code) })
                            }

                            if (event.notifKey.isNotBlank() && event.actions.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    event.actions.take(2).forEach { act ->
                                        OutlinedButton(
                                            onClick = {
                                                if (act.hasRemoteInput) onOpenAlert(event)
                                                else onTriggerAction(event.notifKey, act.index)
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            if (act.hasRemoteInput) {
                                                Icon(Icons.Rounded.Reply, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                            }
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
    onOpenMessage: (SmsMessageEntry) -> Unit,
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
                shape = RoundedCornerShape(14.dp),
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
                    val displayName = sms.contactName.ifBlank { sms.address }
                    val avatarColor = remember(displayName) { pickAvatarColor(displayName) }

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
                        border = BorderStroke(
                            1.dp,
                            if (hasOtp) GhostColors.Primary.copy(alpha = 0.55f) else GhostColors.Border.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenMessage(sms) }
                    ) {
                        Column(
                            modifier = Modifier.padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(avatarColor.copy(alpha = 0.20f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = displayName.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = avatarColor
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = GhostColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = (if (sms.isSent) "Sent • " else "") + timeFmt.format(Date(sms.timestampMs)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GhostColors.TextSecondary
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = sms.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GhostColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = "Open SMS",
                                    tint = GhostColors.TextSecondary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsReaderDialog(
    selected: SmsMessageEntry,
    thread: List<SmsMessageEntry>,
    isConnected: Boolean,
    onCopyOtp: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onDial: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val fullDateFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val senderLabel = selected.contactName.ifBlank { selected.address }
    val avatarColor = remember(senderLabel) { pickAvatarColor(senderLabel) }
    val isDialable = remember(selected.address) {
        selected.address.count { it.isDigit() } >= 6
    }
    val urls = remember(selected.body) {
        URL_REGEX.findAll(selected.body)
            .map { it.value.trimEnd('.', ',', ';', ')') }
            .distinct()
            .take(3)
            .toList()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = GhostColors.Surface,
            border = BorderStroke(1.dp, GhostColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 28.dp)
                .heightIn(max = 620.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(avatarColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = senderLabel.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = avatarColor
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = senderLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(selected.address)
                                if (thread.size > 1) append(" • ${thread.size} messages")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GhostColors.TextSecondary)
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.6f))
                Spacer(Modifier.height(12.dp))

                // Conversation thread / full selectable SMS viewer
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    thread.forEach { msg ->
                        val isFocus = msg.id == selected.id
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = if (msg.isSent) 16.dp else 4.dp,
                                topEnd = if (msg.isSent) 4.dp else 16.dp,
                                bottomStart = 16.dp,
                                bottomEnd = 16.dp
                            ),
                            color = if (msg.isSent) {
                                GhostColors.Primary.copy(alpha = 0.16f)
                            } else if (isFocus) {
                                GhostColors.SurfaceElevated
                            } else {
                                GhostColors.SurfaceVariant
                            },
                            border = if (isFocus) {
                                BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.55f))
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = msg.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = GhostColors.TextPrimary
                                    )
                                }
                                if (!msg.otpCode.isNullOrBlank()) {
                                    val code = msg.otpCode.orEmpty()
                                    OtpCopyBar(code = code, onCopy = { onCopyOtp(code) })
                                }
                                Text(
                                    text = (if (msg.isSent) "Sent • " else "") + fullDateFmt.format(Date(msg.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GhostColors.TextSecondary
                                )
                            }
                        }
                    }

                    if (urls.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            urls.forEach { rawUrl ->
                                val fullUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                                    rawUrl
                                } else {
                                    "https://$rawUrl"
                                }
                                OutlinedButton(
                                    onClick = { runCatching { uriHandler.openUri(fullUrl) } },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(rawUrl.take(28), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopyText("SMS", selected.body) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Text")
                    }
                    if (isDialable) {
                        Button(
                            onClick = { onDial(selected.address) },
                            enabled = isConnected,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Secondary,
                                contentColor = GhostColors.OnSecondary
                            )
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Call")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertDetailDialog(
    alert: AlertEventPayload,
    iconBitmap: Bitmap?,
    onCopyOtp: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onTriggerAction: (actionIndex: Int, replyText: String?) -> Unit,
    onDismissRemote: () -> Unit,
    onDismiss: () -> Unit
) {
    val replyAction = remember(alert.actions) { alert.actions.firstOrNull { it.hasRemoteInput } }
    var replyText by remember { mutableStateOf("") }
    val fullDateFmt = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.getDefault()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = GhostColors.Surface,
            border = BorderStroke(1.dp, GhostColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (iconBitmap != null && !iconBitmap.isRecycled) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = alert.appName.ifBlank { alert.sourceType.name },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.Primary
                        )
                        Text(
                            text = fullDateFmt.format(Date(alert.timestampMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GhostColors.TextSecondary)
                    }
                }

                if (alert.title.isNotBlank()) {
                    Text(
                        text = alert.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary
                    )
                }

                if (alert.body.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GhostColors.SurfaceVariant,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = alert.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GhostColors.TextPrimary,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp)
                            )
                        }
                    }
                }

                if (!alert.otpCode.isNullOrBlank()) {
                    OtpCopyBar(code = alert.otpCode, onCopy = { onCopyOtp(alert.otpCode) })
                }

                if (replyAction != null && alert.notifKey.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = { Text(replyAction.title) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onTriggerAction(replyAction.index, replyText.trim()) },
                            enabled = replyText.isNotBlank(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopyText("Notification", listOf(alert.title, alert.body).filter { it.isNotBlank() }.joinToString("\n")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Copy")
                    }
                    if (alert.notifKey.isNotBlank()) {
                        TextButton(onClick = onDismissRemote) {
                            Text("Dismiss", color = GhostColors.Danger)
                        }
                    }
                }

                val otherActions = alert.actions.filterNot { it.hasRemoteInput }
                if (otherActions.isNotEmpty() && alert.notifKey.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        otherActions.take(2).forEach { act ->
                            OutlinedButton(
                                onClick = { onTriggerAction(act.index, null) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(act.title, style = MaterialTheme.typography.labelSmall)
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
        border = BorderStroke(1.dp, GhostColors.Primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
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
                shape = RoundedCornerShape(10.dp),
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

private fun pickAvatarColor(seed: String): Color {
    val palette = listOf(
        GhostColors.Primary,
        GhostColors.Secondary,
        GhostColors.Warning,
        Color(0xFFA78BFA),
        Color(0xFFFB7185),
        Color(0xFF2DD4BF)
    )
    val idx = (seed.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[idx]
}
