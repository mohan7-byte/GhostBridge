package com.ghostbridge.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.data.model.DeviceRole
import com.ghostbridge.app.host.service.HostForegroundService
import com.ghostbridge.app.ui.controller.ControllerScaffold
import com.ghostbridge.app.ui.host.HostDashboardScreen
import com.ghostbridge.app.ui.onboarding.RoleSelectionScreen
import com.ghostbridge.app.ui.theme.GhostBridgeTheme
import com.ghostbridge.app.ui.theme.GhostColors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GhostBridgeApp

        setContent {
            val settings by app.preferences.settings.collectAsState(
                initial = com.ghostbridge.app.data.prefs.UserSettings()
            )
            GhostBridgeTheme(
                paletteId = settings.themePalette,
                darkMode = settings.darkMode
            ) {
                GhostBridgeRoot(app = app)
            }
        }
    }
}

@Composable
private fun GhostBridgeRoot(app: GhostBridgeApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsState by app.preferences.settings.collectAsState(initial = null)
    val settings = settingsState
    var lastCrash by remember { mutableStateOf(app.readLastCrash()) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = GhostColors.Background
    ) {
        if (settings == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GhostColors.Primary)
            }
            return@Surface
        }

        when (settings.role) {
            DeviceRole.UNSET -> RoleSelectionScreen(
                onSelectRole = { role ->
                    scope.launch {
                        app.preferences.setRole(role)
                    }
                }
            )

            DeviceRole.HOST -> HostDashboardScreen(
                onSwitchRole = {
                    HostForegroundService.stop(app.applicationContext)
                    scope.launch {
                        app.preferences.setRole(DeviceRole.UNSET)
                    }
                }
            )

            DeviceRole.CONTROLLER -> ControllerScaffold(
                onSwitchRole = {
                    app.controllerManager.disconnect()
                    scope.launch {
                        app.preferences.setRole(DeviceRole.UNSET)
                    }
                }
            )
        }

        lastCrash?.let { report ->
            AlertDialog(
                onDismissRequest = {
                    app.clearLastCrash()
                    lastCrash = null
                },
                containerColor = GhostColors.Surface,
                title = { Text("Previous Crash Log") },
                text = {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = report,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = GhostColors.Danger
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("GhostBridge Crash", report))
                        Toast.makeText(context, "Crash log copied", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Copy")
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        app.clearLastCrash()
                        lastCrash = null
                    }) {
                        Text("Dismiss")
                    }
                }
            )
        }
    }
}
