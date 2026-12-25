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
import androidx.compose.material.icons.rounded.Notifications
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.ghostbridge.app.ui.theme.GhostColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AlertFilter(val label: String) {
    ALL("All"),
    OTP("OTP"),
    SMS("SMS"),
    APPS("Apps")
}

@Composable
fun AlertsTab(
    alerts: List<AlertEventPayload>,
    onCopyOtp: (String) -> Unit,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
                    text = "Incoming SMS, OTP codes, and notifications from your Redmi will appear here live.",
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
                                            onClick = { onCopyOtp(code) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GhostColors.Primary,
                                                contentColor = GhostColors.OnPrimary
                                            )
                                        ) {
                                            Icon(
                                                Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy OTP")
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
