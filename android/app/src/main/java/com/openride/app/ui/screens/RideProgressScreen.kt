package com.openride.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.components.SecondaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted
import com.openride.app.ui.theme.Success

/** Screen 11: ride in progress — driver arriving, ETA countdown, PIN, chat, SOS, cancel. */
@Composable
fun RideProgressScreen(vm: AppViewModel, onDone: () -> Unit) {
    val ride = vm.activeRide
    var showChat by remember { mutableStateOf(false) }
    var chatText by remember { mutableStateOf("") }

    LaunchedEffect(ride?.status) {
        if (ride?.status == "completed" || ride?.status == "cancelled") {
            kotlinx.coroutines.delay(2500)
            onDone()
        }
    }

    if (ride == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val statusLine = when (ride.status) {
            "requested", "accepted" -> "Driver is on the way"
            "arriving" -> "Driver is arriving"
            "arrived" -> "Driver has arrived — check PIN"
            "in_progress" -> "On the road"
            "completed" -> "Trip completed · $${"%.2f".format(ride.finalPrice ?: 0.0)}"
            "cancelled" -> "Ride cancelled"
            else -> ride.status
        }
        Text(statusLine, fontFamily = Manrope, style = MonoType.title, modifier = Modifier.testTag("rideStatus"))
        Spacer(Modifier.height(4.dp))
        Text(
            "${ride.pickupLabel} → ${ride.dropoffLabel}",
            fontFamily = Manrope,
            style = MonoType.caption,
            color = Muted,
        )
        Spacer(Modifier.height(16.dp))

        // ETA + live updates
        MonoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            if (ride.status in setOf("requested", "accepted", "arriving")) ride.etaMin.toString() else "—",
                            fontFamily = Manrope,
                            style = MonoType.display,
                        )
                        Text(" min", fontFamily = Manrope, style = MonoType.body, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Text("${ride.pickupLabel} · live updates", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Pickup PIN", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                        Text(ride.pickupPin, fontFamily = Manrope, style = MonoType.bodyStrong, modifier = Modifier.testTag("pickupPin"))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // Driver card
        ride.driver?.let { d ->
            MonoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            d.name.first().toString(),
                            fontFamily = Manrope,
                            style = MonoType.title,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${d.name} · ${d.rating} ★", fontFamily = Manrope, style = MonoType.bodyStrong)
                        Text("${d.carColor} ${d.carModel} · ${d.plate}", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                        Text(d.languages, fontFamily = Manrope, style = MonoType.caption, color = Muted)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { showChat = true }, label = { Text("Chat", fontFamily = Manrope) })
                    AssistChip(onClick = { /* call intent in real device */ }, label = { Text("Call", fontFamily = Manrope) })
                    AssistChip(onClick = { /* share trip */ }, label = { Text("Share", fontFamily = Manrope) })
                    AssistChip(onClick = { /* SOS dialog */ }, label = { Text("SOS", fontFamily = Manrope, color = MaterialTheme.colorScheme.error) })
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (showChat) {
            MonoCard {
                Text("Chat with driver", fontFamily = Manrope, style = MonoType.bodyStrong)
                Spacer(Modifier.height(8.dp))
                var msgs by remember { mutableStateOf(listOf<com.openride.app.data.Message>()) }
                LaunchedEffect(Unit) { msgs = com.openride.app.data.Api.messages(ride.id).messages }
                msgs.take(6).forEach { m ->
                    Text(
                        (if (m.sender == "rider") "You: " else "${ride.driver?.name ?: "Driver"}: ") + m.text,
                        fontFamily = Manrope,
                        style = MonoType.body,
                        color = if (m.sender == "rider") Muted else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = chatText,
                        onValueChange = { chatText = it.take(200) },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Message…", fontFamily = Manrope) },
                        singleLine = true,
                    )
                    TextButton(onClick = {
                        if (chatText.isNotBlank()) {
                            vm.launch {
                                val res = com.openride.app.data.Api.sendMessage(ride.id, chatText)
                                msgs = res.messages
                            }
                            chatText = ""
                        }
                    }) { Text("Send", fontFamily = Manrope) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (ride.status in setOf("requested", "accepted", "arriving", "arrived")) {
            SecondaryButton("Cancel ride", onClick = { vm.cancelRide("rider cancelled") }, danger = true)
        } else if (ride.status == "completed") {
            Text(
                "Payment charged to ${ride.paymentMethod.replaceFirstChar { it.uppercase() }}",
                fontFamily = Manrope,
                style = MonoType.caption,
                color = Success,
            )
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Done", onClick = onDone)
        } else if (ride.status == "in_progress") {
            PrimaryButton("Simulate arrival", onClick = { vm.launch { com.openride.app.data.Api.tickRide(ride.id) } })
        }
        Spacer(Modifier.height(40.dp))
    }
}
