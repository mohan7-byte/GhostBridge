package com.ghostbridge.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            GhostBridgeTheme {
                GhostBridgeRoot(app = app)
            }
        }
    }
}

@Composable
private fun GhostBridgeRoot(app: GhostBridgeApp) {
    val scope = rememberCoroutineScope()
    val settingsState by app.preferences.settings.collectAsState(initial = null)
    val settings = settingsState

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
    }
}
