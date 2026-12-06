package com.openride.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.Banner
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.MonoChip
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.components.SecondaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/**
 * Screen 5 (primary flow): Now/Schedule toggle, ride class cards with prices,
 * payment (Wallet balance / Cash), Promo. Screen 4's driver card is embedded in selected class.
 */
@Composable
fun ChooseRideScreen(vm: AppViewModel, onBack: () -> Unit) {
    var selectedClass by remember { mutableStateOf("economy") }
    var when_ by remember { mutableStateOf("Now") }
    var payment by remember { mutableStateOf("cash") }
    val options = vm.estimateOptions

    LaunchedEffect(Unit) {
        if (options.isEmpty()) {
            Trip.pickup?.let { p -> Trip.dropoff?.let { d -> vm.getEstimate(p.lat, p.lng, d.lat, d.lng) } }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Choose a ride", fontFamily = Manrope, style = MonoType.title)
        }
        Spacer(Modifier.height(4.dp))

        // Now / Schedule
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoChip("Now", selected = when_ == "Now", onClick = { when_ = "Now" })
            MonoChip("Schedule", selected = when_ == "Schedule", onClick = { when_ = "Schedule" })
        }
        Spacer(Modifier.height(12.dp))

        if (options.isEmpty() && vm.loading) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        options.forEach { o ->
            val selected = selectedClass == o.vehicleClass
            MonoCard(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .clickable { selectedClass = o.vehicleClass },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(o.label, fontFamily = Manrope, style = MonoType.bodyStrong, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${o.etaMin} min · ${o.seats} seats" + if (o.vehicleClass == "comfort") " · newer cars" else "",
                            fontFamily = Manrope,
                            style = MonoType.caption,
                            color = Muted,
                        )
                    }
                    Text(
                        "$${o.priceMin}–${o.priceMax}",
                        fontFamily = Manrope,
                        style = MonoType.bodyStrong,
                        modifier = Modifier.testTag("price_${o.vehicleClass}"),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Banner("Estimated price. This is not the final price.")
        Spacer(Modifier.height(16.dp))

        // Payment
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoChip(
                "Wallet · $${"%.2f".format(vm.walletUsd)}",
                selected = payment == "wallet",
                onClick = { payment = "wallet" },
            )
            MonoChip("Cash", selected = payment == "cash", onClick = { payment = "cash" })
            MonoChip("Promo", selected = false, onClick = { /* promo via wallet top-up voucher */ })
        }
        Spacer(Modifier.height(20.dp))

        PrimaryButton(
            text = "Request ${options.firstOrNull { it.vehicleClass == selectedClass }?.label ?: "Economy"}",
            onClick = {
                Trip.pickup?.let { p ->
                    Trip.dropoff?.let { d ->
                        vm.requestRide(selectedClass, p.label, p.lat, p.lng, d.label, d.lat, d.lng, payment)
                    }
                }
            },
            loading = vm.loading,
        )
        vm.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, style = MonoType.caption)
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton("Cancel", onClick = onBack, danger = true)
        Spacer(Modifier.height(40.dp))
    }
}
