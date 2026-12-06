package com.openride.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.MonoChip
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 6: Activity — trip history with tabs and Rebook / Receipt. */
@Composable
fun ActivityScreen(vm: AppViewModel, onBack: () -> Unit) {
    var tab by remember { mutableStateOf("All") }
    LaunchedEffect(Unit) { vm.refreshHistory() }

    val rides = when (tab) {
        "Completed" -> vm.rideHistory.filter { it.status == "completed" }
        "Cancelled" -> vm.rideHistory.filter { it.status == "cancelled" }
        else -> vm.rideHistory
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Activity", fontFamily = Manrope, style = MonoType.title)
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Completed", "Cancelled").forEach { t ->
                MonoChip(t, selected = tab == t, onClick = { tab = t })
            }
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rides, key = { it.id }) { r ->
                MonoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (r.finalPrice != null) "$${"%.2f".format(r.finalPrice)}" else "$${r.priceMin}–${r.priceMax}",
                                fontFamily = Manrope,
                                style = MonoType.bodyStrong,
                            )
                            Text("${r.pickupLabel} → ${r.dropoffLabel}", fontFamily = Manrope, style = MonoType.body)
                            Text(
                                "${formatDate(r.requestedAt)} · ${r.vehicleClass.replaceFirstChar { it.uppercase() }}",
                                fontFamily = Manrope,
                                style = MonoType.caption,
                                color = Muted,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                r.status.replaceFirstChar { it.uppercase() },
                                fontFamily = Manrope,
                                style = MonoType.caption,
                                color = if (r.status == "completed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = { /* rebook: prefill trip */ vm.showToast("Rebook started") },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) { Text("Rebook", fontFamily = Manrope, style = MonoType.caption) }
                                TextButton(
                                    onClick = { vm.showToast("Receipt: $${"%.2f".format(r.finalPrice ?: r.priceMin)} · ${r.paymentMethod}") },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) { Text("Receipt", fontFamily = Manrope, style = MonoType.caption) }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

internal fun formatDate(ts: Long): String {
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = ts
    val today = java.util.Calendar.getInstance()
    val yesterday = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    return when {
        cal.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) &&
            cal.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR) ->
            "Today, %02d:%02d".format(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
        cal.get(java.util.Calendar.YEAR) == yesterday.get(java.util.Calendar.YEAR) &&
            cal.get(java.util.Calendar.DAY_OF_YEAR) == yesterday.get(java.util.Calendar.DAY_OF_YEAR) ->
            "Yesterday, %02d:%02d".format(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
        // NB: tH/tM must NOT be preceded by the '0' width flag (Formatter throws
        // FormatFlagsConversionMismatchException — crashed the history screen).
        else -> "%1\$tb %1\$td, %1\$tH:%1\$tM".format(cal)
    }
}
