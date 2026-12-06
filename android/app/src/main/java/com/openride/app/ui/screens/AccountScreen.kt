package com.openride.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.SecondaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 8: Account — profile, settings rows, driver mode entry, log out. */
@Composable
fun AccountScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOfflineMaps: () -> Unit,
    onOfflineNetwork: () -> Unit,
    onDriverMode: () -> Unit,
    onLogout: () -> Unit,
) {
    var editName by remember { mutableStateOf(false) }
    var name by remember(vm.user?.name) { mutableStateOf(vm.user?.name ?: "") }
    var language by remember(vm.user?.language) { mutableStateOf(vm.user?.language ?: "English") }
    var notifications by remember { mutableStateOf(true) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Account", fontFamily = Manrope, style = MonoType.title)
        }
        Spacer(Modifier.height(8.dp))

        MonoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        (vm.user?.name?.firstOrNull() ?: "A").toString(),
                        fontFamily = Manrope,
                        style = MonoType.title,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (editName) {
                        OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(vm.user?.name ?: "—", fontFamily = Manrope, style = MonoType.bodyStrong)
                        Text("${vm.user?.rating ?: 5.0} ★ · ${vm.user?.trips ?: 0} trips", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                    }
                }
                TextButton(onClick = {
                    if (editName && name.isNotBlank()) vm.updateProfile(name = name)
                    editName = !editName
                }) { Text(if (editName) "Save" else "Edit", fontFamily = Manrope) }
            }
        }
        Spacer(Modifier.height(16.dp))

        SettingsRow("Language", language) {
            language = if (language == "English") "Français" else "English"
            vm.updateProfile(language = language)
        }
        SettingsRow("Appearance", "Light") { }
        SettingsToggle("Notifications", notifications) { notifications = it }
        SettingsRow("Saved places", "${vm.places.count { it.kind == "saved" }}") { }
        SettingsRow("Emergency contacts", "1") { }
        SettingsRow("Offline maps", "412 MB", onClick = onOfflineMaps)
        SettingsRow("Offline network", if (vm.offlineNetwork) "On" else "Off", onClick = onOfflineNetwork)
        SettingsRow("Privacy and data", "") { }
        SettingsRow("Help and support", "") { }
        SettingsRow(if (vm.isDriverMode) "Driver mode" else "Become a driver", if (vm.isDriverMode) "Active" else "", onClick = onDriverMode)

        Spacer(Modifier.height(20.dp))
        SecondaryButton("Log out", onClick = onLogout, danger = true)
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun SettingsRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 4.dp, vertical = 14.dp),
    ) {
        Text(label, fontFamily = Manrope, style = MonoType.body, modifier = Modifier.weight(1f))
        Text(value, fontFamily = Manrope, style = MonoType.body, color = Muted)
        if (onClick != null) Text("  ›", fontFamily = Manrope, color = Muted)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Text(label, fontFamily = Manrope, style = MonoType.body, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}
