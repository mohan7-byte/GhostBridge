package com.ghostbridge.app.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PhonelinkLock
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.DeviceRole
import com.ghostbridge.app.ui.theme.GhostColors

@Composable
fun RoleSelectionScreen(
    onSelectRole: (DeviceRole) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = GhostColors.Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(GhostColors.Primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BluetoothConnected,
                    contentDescription = null,
                    tint = GhostColors.Primary,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "GhostBridge",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = GhostColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Choose how this phone will be used. You can switch roles anytime from the top bar.",
                style = MaterialTheme.typography.bodyMedium,
                color = GhostColors.TextSecondary
            )

            Spacer(Modifier.height(28.dp))

            RoleCard(
                title = "Host Mode (Redmi)",
                subtitle = "Broken-screen device with Shizuku enabled. Runs headless Bluetooth server, Ghost-Touch Guard, telemetry & media control.",
                badge = "Android 10 + Shizuku",
                accent = GhostColors.Secondary,
                icon = Icons.Rounded.PhonelinkLock,
                onClick = { onSelectRole(DeviceRole.HOST) }
            )

            Spacer(Modifier.height(16.dp))

            RoleCard(
                title = "Controller Mode (Samsung)",
                subtitle = "Your primary phone. Controls music, quick toggles, screen-off guard, battery alerts, and (coming next) calls, OTP & mirroring.",
                badge = "Primary Phone",
                accent = GhostColors.Primary,
                icon = Icons.Rounded.Smartphone,
                onClick = { onSelectRole(DeviceRole.CONTROLLER) }
            )

            Spacer(Modifier.height(24.dp))

            Text(
                text = "Tip: Pair both phones in Android Bluetooth settings once before connecting.",
                style = MaterialTheme.typography.bodySmall,
                color = GhostColors.TextSecondary
            )
        }
    }
}

@Composable
private fun RoleCard(
    title: String,
    subtitle: String,
    badge: String,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.size(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = badge.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = GhostColors.TextSecondary
            )
        }
    }
}
