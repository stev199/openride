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
import com.openride.app.ui.components.BannerTone
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 10: Offline network — Bluetooth relay mesh to reach drivers without internet. */
@Composable
fun OfflineNetworkScreen(vm: AppViewModel, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Offline network", style = MonoType.title, fontFamily = Manrope)
        }
        Spacer(Modifier.height(4.dp))
        Text("No internet? Reach drivers over Bluetooth.", fontFamily = Manrope, style = MonoType.body, color = Muted)
        Spacer(Modifier.height(16.dp))

        MonoCard {
            Text("2 hops · good link", fontFamily = Manrope, style = MonoType.bodyStrong)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RelayNode("You")
                Text("·····", fontFamily = Manrope, color = Muted, modifier = Modifier.padding(top = 12.dp))
                RelayNode("Relay")
                Text("·····", fontFamily = Manrope, color = Muted, modifier = Modifier.padding(top = 12.dp))
                RelayNode("Driver")
            }
        }
        Spacer(Modifier.height(12.dp))

        Banner("Estimated price $18–22. Not final: the exact price arrives through your driver.", tone = BannerTone.WARNING)
        Spacer(Modifier.height(12.dp))

        ToggleRow("Use offline network", vm.offlineNetwork) { vm.updateOfflineNetwork(it) }
        ToggleRow("Find drivers over Bluetooth", vm.offlineNetwork) { vm.updateOfflineNetwork(it) }
        ToggleRow("Relay for other riders", vm.relayForOthers) { vm.updateRelayForOthers(it) }
        ToggleRow("Download maps on Wi-Fi only", vm.wifiOnlyDownloads) { vm.updateWifiOnlyDownloads(it) }
        Spacer(Modifier.height(12.dp))
        Banner("Bluetooth range is about 10–100 m. Needs other opted-in phones nearby.")
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun RelayNode(label: String) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text("◉", style = MonoType.bodyStrong)
            Text(label, fontFamily = Manrope, style = MonoType.caption)
        }
    }
}
