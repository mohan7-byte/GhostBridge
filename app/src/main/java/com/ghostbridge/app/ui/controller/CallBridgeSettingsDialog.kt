package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ghostbridge.app.data.model.normalizePhoneLast10
import com.ghostbridge.app.ui.theme.GhostColors

@Composable
fun CallBridgeSettingsDialog(
    initialEnabled: Boolean,
    initialHostNumber: String,
    initialControllerNumber: String,
    initialCarrier: String,
    isConnected: Boolean,
    hasAnswerCalls: Boolean,
    hasCallLog: Boolean,
    hasPhoneState: Boolean,
    hasCallScreeningRole: Boolean,
    onRequestPermissions: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onSave: (enabled: Boolean, hostNum: String, controllerNum: String, carrier: String) -> Unit,
    onSetupForwarding: (ussdCode: String) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember { mutableStateOf(initialEnabled) }
    var hostNum by remember { mutableStateOf(initialHostNumber) }
    var ctrlNum by remember { mutableStateOf(initialControllerNumber) }
    var carrier by remember { mutableStateOf(initialCarrier) }

    val cleanCtrl10 = normalizePhoneLast10(ctrlNum)
    val activateCode = if (carrier == "JIO") "*405*$cleanCtrl10" else "**67*$cleanCtrl10#"
    val deactivateCode = if (carrier == "JIO") "*406" else "##67#"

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
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PhoneInTalk, contentDescription = null, tint = GhostColors.Primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Remote Call Audio Bridge",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GhostColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = GhostColors.TextSecondary)
                    }
                }

                HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.6f))
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Audio Bridge", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Use Samsung mic & speaker for Redmi calls (auto-conference + busy-forward). OFF keeps Redmi-only calls.",
                                style = MaterialTheme.typography.bodySmall,
                                color = GhostColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }

                    OutlinedTextField(
                        value = hostNum,
                        onValueChange = { hostNum = it },
                        label = { Text("Host (Redmi) Phone Number") },
                        placeholder = { Text("e.g. 9876543210") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = ctrlNum,
                        onValueChange = { ctrlNum = it },
                        label = { Text("Controller (Samsung) Phone Number") },
                        placeholder = { Text("e.g. 9876501234") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    Text("Samsung Permissions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    BridgePermRow("ANSWER_PHONE_CALLS", hasAnswerCalls)
                    BridgePermRow("READ_CALL_LOG", hasCallLog)
                    BridgePermRow("READ_PHONE_STATE", hasPhoneState)
                    BridgePermRow("Call Screening Role (silent intercept)", hasCallScreeningRole)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasAnswerCalls || !hasCallLog || !hasPhoneState) {
                            OutlinedButton(
                                onClick = onRequestPermissions,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Grant Perms", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (!hasCallScreeningRole) {
                            Button(
                                onClick = onRequestCallScreeningRole,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Enable Screening", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    HorizontalDivider(color = GhostColors.Border.copy(alpha = 0.5f))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CallMade, contentDescription = null, tint = GhostColors.Secondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("1-Tap Busy Call Forwarding (Redmi)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = carrier == "JIO",
                            onClick = { carrier = "JIO" },
                            label = { Text("Jio (*405/*406)") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = carrier == "GSM",
                            onClick = { carrier = "GSM" },
                            label = { Text("Airtel/Vi (**67#)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = if (cleanCtrl10.length >= 6) {
                            "Enable code: $activateCode • Disable: $deactivateCode"
                        } else {
                            "Enter Samsung phone number above first."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = GhostColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSave(enabled, hostNum, ctrlNum, carrier)
                                onSetupForwarding(activateCode)
                            },
                            enabled = isConnected && cleanCtrl10.length >= 6,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GhostColors.Secondary,
                                contentColor = GhostColors.OnSecondary
                            )
                        ) {
                            Text("Enable on Redmi", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onSetupForwarding(deactivateCode) },
                            enabled = isConnected,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Disable", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(enabled, hostNum, ctrlNum, carrier)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Save Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun BridgePermRow(label: String, granted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (granted) GhostColors.Secondary else GhostColors.Warning,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (granted) GhostColors.TextPrimary else GhostColors.TextSecondary
        )
    }
}
