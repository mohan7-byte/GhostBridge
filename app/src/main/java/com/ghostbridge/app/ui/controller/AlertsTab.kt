package com.ghostbridge.app.ui.controller

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private enum class AlertsPill(val label: String) {
    ALL("All"),
    OTP("OTPs"),
    SMS("SMS"),
    APPS("Apps"),
    INBOX("Inbox")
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
    val haptics = LocalHapticFeedback.current
    var activePill by rememberSaveable { mutableStateOf(AlertsPill.ALL) }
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

    LaunchedEffect(activePill, isConnected) {
        if (activePill == AlertsPill.INBOX && isConnected) {
            onLoadSmsInbox(smsQuery)
        }
    }

    LaunchedEffect(smsQuery) {
        if (activePill == AlertsPill.INBOX && isConnected) {
            delay(300L)
            onLoadSmsInbox(smsQuery)
        }
    }

    // Latest Extracted OTP Hero Banner (matches Image 6!)
    val latestOtp = remember(alerts, smsInbox) {
        alerts.firstOrNull { !it.otpCode.isNullOrBlank() }?.let {
            Triple(it.otpCode.orEmpty(), it.appName.ifBlank { "SMS" }, formatRelativeTime(it.timestampMs))
        } ?: smsInbox.firstOrNull { !it.otpCode.isNullOrBlank() }?.let {
            Triple(it.otpCode.orEmpty(), it.contactName.ifBlank { it.address }, formatRelativeTime(it.timestampMs))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (latestOtp != null) {
            val (code, source, whenText) = latestOtp
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = GhostColors.OtpContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.VpnKey,
                            contentDescription = null,
                            tint = GhostColors.OtpText,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "LATEST EXTRACTED OTP",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.OtpText,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$source • $whenText",
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.OtpText.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatOtpSpaced(code),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = GhostColors.OtpText,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCopyOtp(code)
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.OtpButton,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Code", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Clean Filter Pill Strip + Clear All
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AlertsPill.entries.forEach { pill ->
                    val selected = activePill == pill
                    FilterChip(
                        selected = selected,
                        onClick = { activePill = pill },
                        shape = RoundedCornerShape(50),
                        label = {
                            Text(pill.label, style = MaterialTheme.typography.labelMedium)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GhostColors.PrimaryContainer,
                            selectedLabelColor = GhostColors.OnPrimaryContainer
                        )
                    )
                }
            }
            if (activePill != AlertsPill.INBOX && alerts.isNotEmpty()) {
                IconButton(onClick = onClearAll, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear All",
                        tint = GhostColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        when (activePill) {
            AlertsPill.INBOX -> SmsInboxView(
                isConnected = isConnected,
                query = smsQuery,
                messages = smsInbox,
                onQueryChange = { smsQuery = it },
                onRefresh = { onLoadSmsInbox(smsQuery) },
                onOpenMessage = { selectedSms = it },
                onCopyOtp = onCopyOtp
            )

            else -> LiveAlertsView(
                isConnected = isConnected,
                activePill = activePill,
                alerts = alerts,
                iconCache = iconCache,
                onCopyOtp = onCopyOtp,
                onOpenAlert = { selectedAlert = it },
                onOpenSmsInbox = { activePill = AlertsPill.INBOX },
                onTriggerAction = { key, idx -> onTriggerAction(key, idx, null) },
                onDismissNotification = onDismissNotification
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
    activePill: AlertsPill,
    alerts: List<AlertEventPayload>,
    iconCache: Map<String, Bitmap>,
    onCopyOtp: (String) -> Unit,
    onOpenAlert: (AlertEventPayload) -> Unit,
    onOpenSmsInbox: () -> Unit,
    onTriggerAction: (notifKey: String, actionIndex: Int) -> Unit,
    onDismissNotification: (notifKey: String) -> Unit
) {
    val filtered = remember(alerts, activePill) {
        when (activePill) {
            AlertsPill.OTP -> alerts.filter { !it.otpCode.isNullOrBlank() }
            AlertsPill.SMS -> alerts.filter { it.sourceType == AlertSourceType.SMS }
            AlertsPill.APPS -> alerts.filter { it.sourceType == AlertSourceType.NOTIFICATION }
            else -> alerts
        }
    }

    if (filtered.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = GhostColors.SurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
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
                            .background(GhostColors.PrimaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = GhostColors.Primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = if (alerts.isEmpty()) "All Caught Up" else "No ${activePill.label} alerts yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary
                    )
                    Text(
                        text = if (isConnected) {
                            "Listening live over Bluetooth for Redmi SMS, OTP codes, and mirrored app notifications."
                        } else {
                            "Connect to your Redmi Host to receive live alerts."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = GhostColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    FilledTonalButton(onClick = onOpenSmsInbox, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Rounded.Inbox, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open SMS Inbox")
                    }
                }
            }
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered, key = { it.id }) { event ->
                val hasOtp = !event.otpCode.isNullOrBlank()
                val appBmp = iconCache[event.packageName]?.takeIf { !it.isRecycled }
                val labelColor = if (event.sourceType == AlertSourceType.SMS || hasOtp) {
                    GhostColors.Primary
                } else {
                    GhostColors.Secondary
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = GhostColors.SurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenAlert(event) }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = when {
                                        hasOtp -> Icons.Rounded.VpnKey
                                        event.sourceType == AlertSourceType.SMS -> Icons.Rounded.Sms
                                        else -> Icons.Rounded.Notifications
                                    },
                                    contentDescription = null,
                                    tint = labelColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = event.appName.ifBlank { event.sourceType.name },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatRelativeTime(event.timestampMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = GhostColors.TextSecondary
                            )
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

                        // Compact Tonal Pill Action Row (matches Image 6!)
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hasOtp) {
                                val code = event.otpCode.orEmpty()
                                ActionPillButton(
                                    label = "Copy $code",
                                    highlighted = true,
                                    onClick = { onCopyOtp(code) }
                                )
                            }
                            event.actions.take(if (hasOtp) 1 else 2).forEach { act ->
                                ActionPillButton(
                                    label = act.title,
                                    onClick = {
                                        if (act.hasRemoteInput) onOpenAlert(event)
                                        else onTriggerAction(event.notifKey, act.index)
                                    }
                                )
                            }
                            if (event.notifKey.isNotBlank()) {
                                ActionPillButton(
                                    label = "Dismiss",
                                    onClick = { onDismissNotification(event.notifKey) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionPillButton(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (highlighted) GhostColors.PrimaryContainer else GhostColors.SurfaceElevated
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) GhostColors.OnPrimaryContainer else GhostColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            maxLines = 1
        )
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
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, enabled = isConnected) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh SMS", tint = GhostColors.Primary)
            }
        }

        if (messages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (!isConnected) "Connect to Redmi Host to read SMS inbox" else "No messages loaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(messages, key = { it.id }) { sms ->
                    val hasOtp = !sms.otpCode.isNullOrBlank()
                    val displayName = sms.contactName.ifBlank { sms.address }
                    val avatarColor = remember(displayName) { pickAvatarColor(displayName) }

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = GhostColors.SurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { onOpenMessage(sms) }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(avatarColor.copy(alpha = 0.22f)),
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
                                    tint = GhostColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            if (hasOtp) {
                                val code = sms.otpCode.orEmpty()
                                ActionPillButton(
                                    label = "Copy OTP $code",
                                    highlighted = true,
                                    onClick = { onCopyOtp(code) }
                                )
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
            shape = RoundedCornerShape(28.dp),
            color = GhostColors.Surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 28.dp)
                .heightIn(max = 620.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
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
                HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))
                Spacer(Modifier.height(12.dp))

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
                                topStart = if (msg.isSent) 18.dp else 6.dp,
                                topEnd = if (msg.isSent) 6.dp else 18.dp,
                                bottomStart = 18.dp,
                                bottomEnd = 18.dp
                            ),
                            color = if (msg.isSent || isFocus) GhostColors.PrimaryContainer else GhostColors.SurfaceVariant,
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
                                    ActionPillButton(label = "Copy OTP $code", highlighted = true, onClick = { onCopyOtp(code) })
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
                                    shape = RoundedCornerShape(50)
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
                    FilledTonalButton(
                        onClick = { onCopyText("SMS", selected.body) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50)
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
                            shape = RoundedCornerShape(50)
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
            shape = RoundedCornerShape(28.dp),
            color = GhostColors.Surface,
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
                        shape = RoundedCornerShape(18.dp),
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
                    ActionPillButton(label = "Copy OTP ${alert.otpCode}", highlighted = true, onClick = { onCopyOtp(alert.otpCode) })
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
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onTriggerAction(replyAction.index, replyText.trim()) },
                            enabled = replyText.isNotBlank(),
                            shape = RoundedCornerShape(50)
                        ) {
                            Icon(Icons.Rounded.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onCopyText("Notification", listOf(alert.title, alert.body).filter { it.isNotBlank() }.joinToString("\n")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50)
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
            }
        }
    }
}

private fun formatOtpSpaced(code: String): String {
    return if (code.length == 6) "${code.substring(0, 3)}  ${code.substring(3)}" else code
}

private fun formatRelativeTime(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "now"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(timestampMs))
    }
}

private fun pickAvatarColor(seed: String): Color {
    val palette = listOf(
        Color(0xFF4459BD),
        Color(0xFF006399),
        Color(0xFF246B50),
        Color(0xFFAD5225),
        Color(0xFF7C3AED),
        Color(0xFF0E7490)
    )
    val idx = (seed.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[idx]
}
