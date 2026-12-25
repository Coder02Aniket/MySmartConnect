package com.mysmartconnect.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(
    lastBikeMac: String?,
    onForgetBike: () -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Poco F7 / HyperOS reliability checklist",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "1. App Info → ⋮ → Allow restricted settings (required on Android 15 for Notification Access on a sideloaded APK).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "2. Battery → No restrictions, and enable Background autostart so HyperOS keeps the BLE link alive in your pocket.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "3. Keep official TVS Connect force-stopped while using MySmartConnect so both apps do not fight over the single BLE link.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "4. Maps Nav tab → Grant Notification Access, then allow restricted settings if HyperOS asks. Keep battery unrestricted and autostart on so HyperOS keeps the BLE link + turn-by-turn bridge alive while Google Maps is on screen.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open MySmartConnect App Info")
                }
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open Bluetooth Settings")
                }
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open Notification Access (Maps bridge)")
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Saved bike",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = lastBikeMac
                            ?: "No bike saved yet — connect once and it becomes the auto-reconnect target.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (lastBikeMac != null) {
                        OutlinedButton(onClick = onForgetBike) {
                            Text("Forget saved bike")
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Privacy: this app requests no INTERNET permission and stores everything locally on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
