package com.ghostbridge.app.ui.onboarding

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import com.ghostbridge.app.ui.components.GhostBrandLogo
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
                    .size(68.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(GhostColors.PrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                GhostBrandLogo(color = GhostColors.Primary, size = 38.dp)
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = "GhostBridge",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = GhostColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Choose how this phone will operate. You can switch roles anytime from Settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = GhostColors.TextSecondary
            )

            Spacer(Modifier.height(28.dp))

            RoleCard(
                title = "Host Mode (Redmi)",
                subtitle = "Headless Bluetooth server with Shizuku screen-off guard, media, calling, SMS/OTP & mirroring.",
                badge = "Android 10 + Shizuku",
                containerColor = GhostColors.SurfaceVariant,
                accent = GhostColors.Secondary,
                icon = Icons.Rounded.PhonelinkLock,
                onClick = { onSelectRole(DeviceRole.HOST) }
            )

            Spacer(Modifier.height(14.dp))

            RoleCard(
                title = "Controller Mode (Samsung)",
                subtitle = "Your primary companion. Controls calls, music, quick toggles, OTPs, BT Peek & Screen Mirror.",
                badge = "Primary Phone",
                containerColor = GhostColors.PrimaryContainer,
                accent = GhostColors.Primary,
                icon = Icons.Rounded.Smartphone,
                onClick = { onSelectRole(DeviceRole.CONTROLLER) }
            )

            Spacer(Modifier.height(26.dp))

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
    containerColor: Color,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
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
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(GhostColors.Surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = badge.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary
                )
                Spacer(Modifier.height(5.dp))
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
