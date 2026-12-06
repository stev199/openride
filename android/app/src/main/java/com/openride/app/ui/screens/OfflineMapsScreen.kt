package com.openride.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.Banner
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 9: Offline maps — cached regions, storage usage, download toggles. */
@Composable
fun OfflineMapsScreen(vm: AppViewModel, onBack: () -> Unit) {
    var downloading by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Offline maps", style = MonoType.title, fontFamily = Manrope)
        }
        Spacer(Modifier.height(4.dp))
        Text("Places you visit are saved with their map tiles.", fontFamily = Manrope, style = MonoType.body, color = Muted)
        Spacer(Modifier.height(16.dp))

        MonoCard {
            Text("412 MB used", fontFamily = Manrope, style = MonoType.bodyStrong)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { 412f / 1024f }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("of 1 GB", fontFamily = Manrope, style = MonoType.caption, color = Muted)
        }
        Spacer(Modifier.height(12.dp))

        val regions = listOf(
            Triple("Algiers centre", "Pinned · zoom 10–17", 86),
            Triple("Visited: Grande Poste", "2 km around", 14),
            Triple("Route: Home → Airport", "Corridor", 58),
        )
        regions.forEach { (name, sub, mb) ->
            MonoCard {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, fontFamily = Manrope, style = MonoType.bodyStrong)
                        Text(sub, fontFamily = Manrope, style = MonoType.caption, color = Muted)
                    }
                    if (downloading == name) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        TextButton(onClick = { downloading = name; vm.showToast("$name · $mb MB re-cached") }) {
                            Text("${mb} MB", fontFamily = Manrope, style = MonoType.caption)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(8.dp))
        ToggleRow("Save visited places", vm.saveVisitedPlaces) { vm.updateSaveVisitedPlaces(it) }
        ToggleRow("Download on Wi-Fi only", vm.wifiOnlyDownloads) { vm.updateWifiOnlyDownloads(it) }
        Text(
            "38 places saved · Saves mobile data",
            fontFamily = Manrope,
            style = MonoType.caption,
            color = Muted,
        )
        Spacer(Modifier.height(12.dp))
        Banner("Tiles are cached by the map view automatically as you browse.")
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontFamily = Manrope, style = MonoType.body)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
