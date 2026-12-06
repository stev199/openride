package com.openride.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.data.Api
import com.openride.app.data.DriverRequest
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.theme.Danger
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Screen 12: Driver mode — online toggle, earnings, NEW REQUEST with Accept/Decline. */
@Composable
fun DriverScreen(vm: AppViewModel, onBack: () -> Unit) {
    var isDriver by remember { mutableStateOf<Boolean?>(null) } // null = unknown
    var requests by remember { mutableStateOf<List<DriverRequest>>(emptyList()) }
    var earnings by remember { mutableStateOf("$0.00") }
    var tripsToday by remember { mutableStateOf(0) }
    var activeRideId by remember { mutableStateOf<Long?>(null) }
    var activeStatus by remember { mutableStateOf<String?>(null) }
    var carModel by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var carColor by remember { mutableStateOf("") }

    // check driver status (also re-check whenever the VM says driver mode just got enabled)
    LaunchedEffect(vm.isDriverMode) {
        try {
            withContext(Dispatchers.IO) { Api.driverMe() }
            isDriver = true
        } catch (e: Exception) {
            isDriver = if (e is com.openride.app.data.ApiException && e.code == 403) false else null
        }
    }

    // poll requests + earnings while online
    LaunchedEffect(vm.driverOnline, isDriver) {
        while (vm.driverOnline && isDriver == true) {
            try {
                val req = withContext(Dispatchers.IO) { Api.driverRequests() }
                requests = req.requests
                val earn = withContext(Dispatchers.IO) { Api.driverEarnings() }
                earnings = "$%.2f".format(earn.today.total)
                tripsToday = earn.today.trips
                // check for assigned active ride
                val active = earn.rides.firstOrNull { it.status !in setOf("completed", "cancelled") }
                if (active != null) activeRideId = active.id
            } catch (_: Exception) { }
            delay(3000)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Driver", fontFamily = Manrope, style = MonoType.title)
        }

        when {
            isDriver == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            isDriver == false -> {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    MonoCard {
                        Text("Start earning with OpenRide", fontFamily = Manrope, style = MonoType.bodyStrong)
                        Spacer(Modifier.height(4.dp))
                        Text("Add your car to accept ride requests.", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(value = carModel, onValueChange = { carModel = it.take(40) }, placeholder = { Text("Car model (Toyota Corolla)", fontFamily = Manrope) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("carModelField"))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = carColor, onValueChange = { carColor = it.take(20) }, placeholder = { Text("Color (White)", fontFamily = Manrope) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("carColorField"))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = plate, onValueChange = { plate = it.take(20) }, placeholder = { Text("Plate (123 456 16)", fontFamily = Manrope) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("plateField"))
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton(
                            "Add car & start",
                            onClick = { vm.enableDriverMode(carModel, carColor.ifBlank { "White" }, plate) },
                            enabled = carModel.isNotBlank() && plate.isNotBlank(),
                            loading = vm.loading,
                        )
                    }
                }
            }
            else -> {
                // Header card
                MonoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (vm.driverOnline) "You're online" else "You're offline",
                                fontFamily = Manrope,
                                style = MonoType.bodyStrong,
                                color = if (vm.driverOnline) MaterialTheme.colorScheme.primary else Muted,
                            )
                            Text(earnings, fontFamily = Manrope, style = MonoType.title, modifier = Modifier.testTag("driverEarnings"))
                            Text("$tripsToday trips today", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                        }
                        Switch(checked = vm.driverOnline, onCheckedChange = { vm.updateDriverOnline(it) }, modifier = Modifier.testTag("onlineSwitch"))
                    }
                }
                Spacer(Modifier.height(12.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Active ride control
                    if (activeRideId != null && activeStatus != "completed") {
                        item {
                            MonoCard(Modifier.animateContentSize()) {
                                var status by remember(activeRideId) { mutableStateOf(activeStatus) }
                                LaunchedEffect(activeRideId) {
                                    while (true) {
                                        try {
                                            val r = withContext(Dispatchers.IO) { Api.ride(activeRideId!!) }.ride
                                            status = r.status
                                            activeStatus = r.status
                                        } catch (_: Exception) { }
                                        delay(3000)
                                    }
                                }
                                Text("Current trip", fontFamily = Manrope, style = MonoType.bodyStrong)
                                Text("Status: ${status ?: "…"}", fontFamily = Manrope, style = MonoType.body, color = Muted)
                                Spacer(Modifier.height(10.dp))
                                PrimaryButton(
                                    when (status) {
                                        "accepted" -> "Start arriving"
                                        "arriving" -> "Mark arrived"
                                        "arrived" -> "Pick up passenger"
                                        "in_progress" -> "Complete trip"
                                        else -> "Update"
                                    },
                                    onClick = {
                                        vm.launch {
                                            val r = Api.driverStatus(activeRideId!!)
                                            status = r.ride.status
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (vm.driverOnline) {
                        items(requests, key = { it.id }) { req ->
                            MonoCard {
                                Text(
                                    "NEW REQUEST",
                                    fontFamily = Manrope,
                                    style = MonoType.caption,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "$${"%.2f".format(req.priceMin)}",
                                        fontFamily = Manrope,
                                        style = MonoType.title,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("${req.riderRating} ★ rider", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("${req.distanceKm} km · ${req.pickupLabel}", fontFamily = Manrope, style = MonoType.body)
                                Text("→ ${req.dropoffLabel}", fontFamily = Manrope, style = MonoType.body)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { vm.launch { Api.driverDecline(req.id) } },
                                        colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = androidx.compose.ui.graphics.Color.White),
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("Decline", fontFamily = Manrope) }
                                    Button(
                                        onClick = { vm.launch { Api.driverAccept(req.id) } },
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text("Accept", fontFamily = Manrope) }
                                }
                            }
                        }
                    }

                    item {
                        if (!vm.driverOnline) {
                            MonoCard {
                                Text("Go online to receive requests", fontFamily = Manrope, style = MonoType.body, color = Muted)
                            }
                        }
                        Spacer(Modifier.height(40.dp))
                    }
                }
            }
        }
    }
}
