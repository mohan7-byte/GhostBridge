package com.ghostbridge.app.ui.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.ui.theme.GhostColors

@Composable
fun CallsPlaceholderTab() {
    MilestonePreviewCard(
        icon = Icons.Rounded.Call,
        milestone = "Milestone 2",
        title = "Remote Dialer & Call Control",
        description = "Contacts search, recent call log sync, dialpad, and live Incoming / Active call overlay (Accept, Reject/End, Mute, Speakerphone) over pure Bluetooth."
    )
}

@Composable
fun AlertsPlaceholderTab() {
    MilestonePreviewCard(
        icon = Icons.Rounded.Notifications,
        milestone = "Milestone 2",
        title = "OTP, SMS & Notification Mirror",
        description = "Real-time incoming SMS and notification feed from your Redmi with automatic 4–8 digit OTP extraction and One-Tap Copy notification actions."
    )
}

@Composable
private fun MilestonePreviewCard(
    icon: ImageVector,
    milestone: String,
    title: String,
    description: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = GhostColors.Surface),
            border = BorderStroke(1.dp, GhostColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(GhostColors.Primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = GhostColors.Primary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = milestone.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = GhostColors.Primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GhostColors.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = GhostColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
